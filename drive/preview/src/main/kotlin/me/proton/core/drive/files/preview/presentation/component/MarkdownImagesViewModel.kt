/*
 * Copyright (c) 2026 Proton AG.
 * This file is part of Proton Core.
 *
 * Proton Core is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Core is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Core.  If not, see <https://www.gnu.org/licenses/>.
 */

package me.proton.core.drive.files.preview.presentation.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.log.LogTag
import me.proton.core.drive.base.domain.log.logId
import me.proton.core.drive.base.domain.provider.ConfigurationProvider
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImageDecodeRequest
import me.proton.core.drive.files.preview.presentation.component.event.MarkdownImagesViewEvent
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImageState
import me.proton.core.drive.files.preview.presentation.component.state.MarkdownImagesViewState
import me.proton.core.drive.link.domain.entity.FileId
import me.proton.core.drive.remote.image.domain.entity.RemoteImageError
import me.proton.core.drive.remote.image.domain.usecase.GetCachedRemoteImage
import me.proton.core.drive.remote.image.domain.usecase.GetLoadRemoteImagesAutomaticallyFlow
import me.proton.core.drive.remote.image.domain.usecase.GetRemoteImage
import me.proton.core.drive.remote.image.domain.usecase.GetRemoteImageFromSource
import me.proton.core.drive.remote.image.domain.usecase.RemoveCachedRemoteImage
import me.proton.core.drive.remote.image.domain.usecase.SetLoadRemoteImagesAutomatically
import me.proton.core.util.kotlin.CoreLogger
import me.proton.core.util.kotlin.DispatcherProvider
import java.util.Base64
import javax.inject.Inject
import kotlin.time.Duration

/**
 * The images of one Markdown page of the preview (one instance per page).
 *
 * - Nothing happens before [onShown]. Then embedded images are read without any request, remote
 *   images are looked up in the user's cache, and the others are downloaded through the image proxy
 *   when automatic loading is on or the user asked ([load], [loadAll]); at most
 *   [ConfigurationProvider.maxConcurrentMarkdownImageLoads] downloads run at once.
 * - Each local copy's header is read (as many at once as decodes); an image over
 *   [ConfigurationProvider.maxMarkdownImageSourcePixels] is too large to show and never decoded.
 * - Images are decoded only while an occurrence on screen asks for it ([requestDecode] until
 *   [release]), at most [ConfigurationProvider.maxConcurrentMarkdownImageLoads] at once (separately
 *   from downloads), and the decoded images stay within [ConfigurationProvider.maxMarkdownImageMemory]:
 *   the decoded image is reserved before its decode starts, images no longer requested are dropped
 *   first (least recently shown first), and requests that do not fit wait until there is room.
 * - Images loaded through the proxy or from their source are kept in the user's cache, so showing
 *   the file again shows them without any request.
 * - [onHidden] cancels everything still running, drops the decoded images and forgets the user's load
 *   requests; requests of occurrences still composed are kept, so showing the page again decodes
 *   them again.
 *
 * Logs name only the file's log id, image counts, the route and the error type, never a URL.
 */
@HiltViewModel
@Suppress("LongParameterList", "TooManyFunctions")
class MarkdownImagesViewModel @Inject constructor(
    private val getCachedRemoteImage: GetCachedRemoteImage,
    private val getRemoteImage: GetRemoteImage,
    private val getRemoteImageFromSource: GetRemoteImageFromSource,
    private val removeCachedRemoteImage: RemoveCachedRemoteImage,
    private val getLoadRemoteImagesAutomaticallyFlow: GetLoadRemoteImagesAutomaticallyFlow,
    private val setLoadRemoteImagesAutomatically: SetLoadRemoteImagesAutomatically,
    private val decoder: MarkdownImageDecoder,
    private val configurationProvider: ConfigurationProvider,
    private val dispatcherProvider: DispatcherProvider,
) : ViewModel() {

    private val states = mutableStateMapOf<String, MarkdownImageState>()
    private val bitmaps = mutableStateMapOf<String, ImageBitmap>()
    private var loadAutomatically by mutableStateOf<Boolean?>(null)
    private val downloads = Semaphore(configurationProvider.maxConcurrentMarkdownImageLoads)
    private val decodes = Semaphore(configurationProvider.maxConcurrentMarkdownImageLoads)

    /**
     * Header reads, as many at once as decodes: the platform builds its whole decoder to read a header,
     * and for some formats (WebP) that copies the whole file into memory.
     */
    private val headerReads = Semaphore(configurationProvider.maxConcurrentMarkdownImageLoads)

    /** Decode requests by source, in the order they were first made; they outlive [onHidden]. */
    private val requests = LinkedHashMap<String, MutableSet<MarkdownImageDecodeRequest>>()

    /**
     * The largest box requested for each requested source, kept as requests come rather than
     * computed from all of them, so a request costs the same however many occurrences an image has.
     * It only grows while the source is requested: a smaller box then still shows the larger decode.
     */
    private val boxes = HashMap<String, Box>()
    private var session: Session? = null
    private var releaseCount = 0L

    /**
     * Requested sources that may need a decode, in request order: the pump looks only at these, so
     * each request costs about the same however many images are shown.
     */
    private val pending = LinkedHashSet<String>()

    /** Requested sources whose decode did not fit in the budget: looked at again when room frees. */
    private val waiting = LinkedHashSet<String>()
    private var isPumping = false
    private var pumpAgain = false

    /**
     * Memory reserved by decodes still running, across showings: a blocking decode goes on after
     * [onHidden] until it returns, so its reservation is kept until then.
     */
    private var reservedBytes = 0L

    /** The error type for logs: never its message, which may name the image's host. */
    private val Throwable.logName: String get() = when (this) {
        is RemoteImageError.TooLarge -> "TooLarge"
        is RemoteImageError.NoConnection -> "NoConnection"
        is RemoteImageError.Http -> "Http($code)"
        is RemoteImageError.Proxy -> "Proxy($reason)"
        is RemoteImageError.Source -> "Source($reason)"
        else -> javaClass.simpleName
    }

    val viewState: MarkdownImagesViewState = object : MarkdownImagesViewState {
        override val maxImageDimension: Int get() = configurationProvider.maxMarkdownImageDimension
        override val textAreaSettleDuration: Duration get() = configurationProvider.markdownImageAreaSettleDuration
        override val releaseDelay: Duration get() = configurationProvider.markdownImageReleaseDelay
        override val isBannerShown: Boolean
            get() = loadAutomatically == false && states.values.any { state -> state == MarkdownImageState.NotLoaded }

        override fun state(source: String): MarkdownImageState = states[source] ?: MarkdownImageState.Loading
        override fun bitmap(source: String): ImageBitmap? = bitmaps[source]
    }

    fun viewEvent(userId: UserId, fileId: FileId): MarkdownImagesViewEvent = object : MarkdownImagesViewEvent {
        override val onShown = { images: List<MarkdownImage> -> onShown(userId, fileId, images) }
        override val onHidden = { onHidden() }
        override val onRequestDecode = { request: MarkdownImageDecodeRequest -> requestDecode(request) }
        override val onRelease = { request: MarkdownImageDecodeRequest -> release(request) }
        override val onLoad = { source: String -> load(source) }
        override val onLoadAll = { loadAll() }
        override val onLoadFromSource = { source: String -> loadFromSource(source) }
        override val onLoadAutomaticallyChange = { value: Boolean -> setLoadAutomatically(value) }
    }

    fun onShown(userId: UserId, fileId: FileId, images: List<MarkdownImage>) {
        val loadable = images.filter { image -> image.kind != MarkdownImage.Kind.Unsupported }.associateBy { it.source }
        session?.let { current ->
            if (current.userId == userId && current.fileId == fileId && current.images == loadable) return
            onHidden()
        }
        if (loadable.isEmpty()) return
        val newSession = Session(
            userId = userId,
            fileId = fileId,
            images = loadable,
            scope = viewModelScope.childScope(),
        )
        session = newSession
        val remote = loadable.values.filter { image -> image.kind == MarkdownImage.Kind.Remote }
        val embedded = loadable.values.filter { image -> image.kind == MarkdownImage.Kind.Embedded }
        CoreLogger.i(
            LOG_TAG,
            "Markdown file ${newSession.logId} shown with ${remote.size} remote and ${embedded.size} embedded images",
        )
        loadable.keys.forEach { source -> states[source] = MarkdownImageState.Loading }
        pending += requests.keys
        embedded.forEach { image -> newSession.scope.launch { readEmbedded(newSession, image.source) } }
        if (remote.isNotEmpty()) {
            newSession.scope.launch {
                getLoadRemoteImagesAutomaticallyFlow(userId)
                    .catch { emit(false) }
                    .collect { value ->
                        loadAutomatically = value
                        startAllowedLoads(newSession)
                    }
            }
            remote.forEach { image -> newSession.scope.launch { lookUpCache(newSession, image.source) } }
        }
    }

    fun onHidden() {
        val current = session ?: return
        session = null
        current.scope.cancel()
        states.clear()
        bitmaps.clear()
        loadAutomatically = null
        waiting.clear()
    }

    fun requestDecode(request: MarkdownImageDecodeRequest) {
        val source = request.source
        if (!requests.getOrPut(source) { LinkedHashSet() }.add(request)) return
        val box = boxes[source]
        val isLarger = box == null || request.widthPx > box.widthPx || request.heightPx > box.heightPx
        if (isLarger) {
            boxes[source] = Box(
                widthPx = maxOf(request.widthPx, box?.widthPx ?: 0),
                heightPx = maxOf(request.heightPx, box?.heightPx ?: 0),
            )
        }
        val current = session
        current?.releasedAt?.remove(source)
        // An image already decoded for a box at least as large needs nothing more.
        if (isLarger || current == null || source !in current.decoded) pending += source
        pumpDecodes()
    }

    fun release(request: MarkdownImageDecodeRequest) {
        val holders = requests[request.source] ?: return
        if (!holders.remove(request) || holders.isNotEmpty()) return
        requests.remove(request.source)
        boxes.remove(request.source)
        session?.let { current ->
            if (request.source in current.decoded) {
                current.releasedAt[request.source] = ++releaseCount
                // The image may now be dropped for a waiting one.
                onRoomChanged()
            }
        }
        // Later, not now: an occurrence whose box changes size releases its request and makes a new
        // one at once, and its image must not be dropped in between.
        viewModelScope.launch(dispatcherProvider.Main) { pumpDecodes() }
    }

    fun load(source: String) {
        val current = session ?: return
        if (source !in current.missed) return
        current.loadRequested += source
        startAllowedLoad(current, source)
    }

    fun loadAll() {
        val current = session ?: return
        current.loadAll = true
        startAllowedLoads(current)
    }

    fun loadFromSource(source: String) {
        val current = session ?: return
        if (states[source] != MarkdownImageState.ProxyFailed) return
        states[source] = MarkdownImageState.Loading
        current.scope.launch {
            downloads.withPermit { getRemoteImageFromSource(current.userId, source) }
                .onSuccess { file -> useCopy(current, source, MarkdownImageData.LocalFile(file), Origin.DOWNLOADED) }
                .onFailure { error ->
                    logFailure(current, Route.SOURCE, error)
                    states[source] = if (error is RemoteImageError.TooLarge) {
                        MarkdownImageState.TooLarge
                    } else {
                        MarkdownImageState.Failed
                    }
                }
        }
    }

    fun setLoadAutomatically(value: Boolean) {
        val current = session ?: return
        viewModelScope.launch {
            setLoadRemoteImagesAutomatically(current.userId, value).onFailure { error ->
                CoreLogger.w(
                    LOG_TAG,
                    "Saving the remote image setting for Markdown file ${current.logId} failed with " +
                        error::class.java.simpleName,
                )
            }
        }
    }

    override fun onCleared() {
        session?.scope?.cancel()
        session = null
        super.onCleared()
    }

    private suspend fun readEmbedded(session: Session, source: String) {
        val bytes = withContext(dispatcherProvider.Comp) {
            embeddedImagePayload(source)?.let { payload ->
                try {
                    Base64.getDecoder().decode(payload)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
        if (bytes == null || bytes.isEmpty()) {
            states[source] = MarkdownImageState.Invalid
        } else {
            useCopy(session, source, MarkdownImageData.Embedded(bytes), Origin.EMBEDDED)
        }
    }

    private suspend fun lookUpCache(session: Session, source: String) {
        val cached = getCachedRemoteImage(session.userId, source).getOrNull()
        if (cached != null) {
            useCopy(session, source, MarkdownImageData.LocalFile(cached), Origin.CACHE)
        } else {
            session.missed += source
            startAllowedLoad(session, source)
        }
    }

    private fun mayLoad(session: Session, source: String): Boolean =
        loadAutomatically == true || session.loadAll || source in session.loadRequested

    /** Starts the proxy loads that are allowed now; the others become [MarkdownImageState.NotLoaded]. */
    private fun startAllowedLoads(session: Session) {
        session.missed.toList().forEach { source -> startAllowedLoad(session, source) }
    }

    private fun startAllowedLoad(session: Session, source: String) {
        when {
            source !in session.missed -> Unit
            mayLoad(session, source) -> {
                session.missed -= source
                startProxyLoad(session, source)
            }
            // Until the setting is known, an image that may still load keeps loading.
            loadAutomatically != null && states[source] != MarkdownImageState.NotLoaded ->
                states[source] = MarkdownImageState.NotLoaded
        }
    }

    private fun startProxyLoad(session: Session, source: String, removeCachedFirst: Boolean = false) {
        states[source] = MarkdownImageState.Loading
        session.scope.launch {
            if (removeCachedFirst) removeCachedRemoteImage(session.userId, source)
            downloads.withPermit { getRemoteImage(session.userId, source) }
                .onSuccess { file -> useCopy(session, source, MarkdownImageData.LocalFile(file), Origin.DOWNLOADED) }
                .onFailure { error ->
                    logFailure(session, Route.PROXY, error)
                    states[source] = if (error is RemoteImageError.TooLarge) {
                        MarkdownImageState.TooLarge
                    } else {
                        MarkdownImageState.ProxyFailed
                    }
                }
        }
    }

    /**
     * Reads the header of a local copy (off the main thread) and makes the image ready, or too large
     * to show when it is over the source size limit, before any box is laid out for it.
     */
    private suspend fun useCopy(session: Session, source: String, data: MarkdownImageData, origin: Origin) {
        when (val result = headerReads.withPermit { decoder.readHeader(data) }) {
            is MarkdownImageHeaderResult.Read -> {
                val header = result.header
                if (header.isOverSourceLimit(configurationProvider.maxMarkdownImageSourcePixels)) {
                    CoreLogger.i(LOG_TAG, "An image of Markdown file ${session.logId} is over the source size limit")
                    states[source] = MarkdownImageState.TooLarge
                } else {
                    session.copies[source] = Copy(data, origin, header)
                    states[source] = MarkdownImageState.Ready(header.width, header.height)
                    if (source in requests) pending += source
                    pumpDecodes()
                }
            }
            MarkdownImageHeaderResult.Missing -> onCopyFailed(session, source, origin, isMissing = true)
            MarkdownImageHeaderResult.Invalid -> onCopyFailed(session, source, origin, isMissing = false)
        }
    }

    /**
     * A local copy that is gone or does not decode. A copy that was in the cache before this showing,
     * or a downloaded one that is gone since, is removed and, if the image may load, requested from
     * the proxy once more, otherwise not loaded; a copy just downloaded (through the proxy or from
     * the source) that does not decode is removed and invalid, so each image is requested at most
     * once per showing besides that retry, and never from its source without the user's tap.
     */
    private fun onCopyFailed(session: Session, source: String, origin: Origin, isMissing: Boolean) {
        session.copies.remove(source)
        drop(session, source)
        onRoomChanged()
        when (origin) {
            Origin.EMBEDDED -> states[source] = MarkdownImageState.Invalid
            Origin.CACHE -> onCachedCopyFailed(session, source)
            Origin.DOWNLOADED -> if (isMissing) {
                onCachedCopyFailed(session, source)
            } else {
                CoreLogger.i(LOG_TAG, "A downloaded image of Markdown file ${session.logId} does not decode")
                session.scope.launch { removeCachedRemoteImage(session.userId, source) }
                states[source] = MarkdownImageState.Invalid
            }
        }
    }

    /**
     * A decode that ran out of memory: the image is too large to show. Its copy is kept (it is a valid
     * image) but no longer decoded while the file is shown.
     */
    private fun onTooLargeToDecode(session: Session, source: String) {
        CoreLogger.i(LOG_TAG, "An image of Markdown file ${session.logId} ran out of memory while decoding")
        session.copies.remove(source)
        drop(session, source)
        onRoomChanged()
        states[source] = MarkdownImageState.TooLarge
    }

    private fun onCachedCopyFailed(session: Session, source: String) {
        CoreLogger.i(LOG_TAG, "A cached image of Markdown file ${session.logId} does not decode, removing it")
        if (mayLoad(session, source)) {
            startProxyLoad(session, source, removeCachedFirst = true)
        } else {
            session.scope.launch { removeCachedRemoteImage(session.userId, source) }
            session.missed += source
            states[source] = MarkdownImageState.NotLoaded
        }
    }

    /**
     * Starts the decodes requested by occurrences on screen that fit in the memory budget, in request
     * order. A decode that does not fit now waits, without holding back the smaller ones after it,
     * and is looked at again when room frees up. An image whose smallest decode cannot fit in the
     * whole budget is failed rather than kept waiting.
     */
    private fun pumpDecodes() {
        val current = session ?: return
        if (isPumping) {
            pumpAgain = true
            return
        }
        isPumping = true
        try {
            do {
                pumpAgain = false
                // Started after the loop: a decode may complete, and pump again, at once.
                startDecodes(current, pendingDecodes(current))
            } while (pumpAgain && session === current)
        } finally {
            isPumping = false
        }
    }

    private fun pendingDecodes(current: Session): List<Triple<String, Copy, MarkdownImageDecodePlan>> {
        val budget = configurationProvider.maxMarkdownImageMemory.value
        val toStart = mutableListOf<Triple<String, Copy, MarkdownImageDecodePlan>>()
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val source = iterator.next()
            val box = boxes[source]
            val copy = current.copies[source]
            iterator.remove()
            // Not requested, not ready or decoding: added again when that changes.
            if (box == null || copy == null || source in current.decoding) continue
            val plan = decoder.plan(
                header = copy.header,
                widthPx = box.widthPx,
                heightPx = box.heightPx,
                budgetBytes = budget,
            )
            val decoded = current.decoded[source]
            when {
                plan == null -> {
                    waiting -= source
                    CoreLogger.i(
                        LOG_TAG,
                        "An image of Markdown file ${current.logId} is over the source size limit or the memory budget",
                    )
                    states[source] = MarkdownImageState.TooLarge
                }
                decoded != null && decoded.width >= plan.width -> waiting -= source
                !makeRoom(current, plan.reservedBytes, keep = source) -> waiting += source
                else -> {
                    waiting -= source
                    reservedBytes += plan.reservedBytes
                    current.decoding += source
                    toStart += Triple(source, copy, plan)
                }
            }
        }
        return toStart
    }

    private fun startDecodes(current: Session, decodes: List<Triple<String, Copy, MarkdownImageDecodePlan>>) {
        decodes.forEach { (source, copy, plan) -> current.scope.launch { decode(current, source, copy, plan) } }
    }

    private suspend fun decode(session: Session, source: String, copy: Copy, plan: MarkdownImageDecodePlan) {
        // No permit is held while waiting for room: the room was reserved before. The reservation
        // stays until the decode returns, also when the showing ends meanwhile.
        val result = try {
            decodes.withPermit { decoder.decode(copy.data, plan) }
        } finally {
            reservedBytes -= plan.reservedBytes
            onRoomChanged()
            // A decode outliving its showing frees room for the requests of the next one.
            if (this.session !== session) viewModelScope.launch(dispatcherProvider.Main) { pumpDecodes() }
        }
        session.decoding -= source
        when (result) {
            is MarkdownImageDecodeResult.Decoded -> {
                drop(session, source)
                session.decoded[source] = Decoded(bitmap = result.bitmap, bytes = result.byteCount, width = plan.width)
                if (requests[source].isNullOrEmpty()) session.releasedAt[source] = ++releaseCount
                session.usedBytes += result.byteCount
                bitmaps[source] = result.bitmap
                // The actual size may exceed the estimate: make room again if needed.
                makeRoom(session, 0, keep = source)
            }
            // Handled after the permit is returned, so a proxy retry never holds a decode permit.
            MarkdownImageDecodeResult.Missing -> onCopyFailed(session, source, copy.origin, isMissing = true)
            MarkdownImageDecodeResult.Invalid -> onCopyFailed(session, source, copy.origin, isMissing = false)
            MarkdownImageDecodeResult.TooLarge -> onTooLargeToDecode(session, source)
        }
        // A larger box may have been requested meanwhile.
        if (source in requests) pending += source
        pumpDecodes()
    }

    /** Drops released images, least recently shown first, until [bytes] more fit in the budget. */
    private fun makeRoom(session: Session, bytes: Long, keep: String): Boolean {
        val budget = configurationProvider.maxMarkdownImageMemory.value
        while (session.usedBytes + reservedBytes + bytes > budget) {
            val victim = session.releasedAt.entries
                .filter { (source, _) -> source != keep }
                .minByOrNull { (_, releasedAt) -> releasedAt }
                ?: return false
            drop(session, victim.key)
        }
        return true
    }

    /** Forgets a decoded image; it is not recycled, as a frame may still draw it. */
    private fun drop(session: Session, source: String) {
        session.decoded.remove(source)?.let { decoded -> session.usedBytes -= decoded.bytes }
        session.releasedAt.remove(source)
        bitmaps.remove(source)
    }

    /**
     * Room may have freed up: the waiting decodes are looked at again by the next pump. Not called
     * for images dropped to make room, as that room is taken at once.
     */
    private fun onRoomChanged() {
        if (waiting.isEmpty()) return
        pending += waiting
        waiting.clear()
    }

    private fun logFailure(session: Session, route: Route, error: Throwable) {
        CoreLogger.w(LOG_TAG, "A remote image of Markdown file ${session.logId} failed, route $route, ${error.logName}")
    }

    private fun CoroutineScope.childScope(): CoroutineScope =
        CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))

    @Suppress("UseDataClass") // Mutable bookkeeping of one showing, compared by identity.
    private class Session(
        val userId: UserId,
        val fileId: FileId,
        val images: Map<String, MarkdownImage>,
        val scope: CoroutineScope,
    ) {
        val logId: String = fileId.id.logId()
        val copies = mutableMapOf<String, Copy>()
        val decoded = mutableMapOf<String, Decoded>()

        /** Decoded images no occurrence requests any more, with when they were released. */
        val releasedAt = mutableMapOf<String, Long>()
        val decoding = mutableSetOf<String>()
        var usedBytes = 0L

        /** Remote images not in the cache, not loading. */
        val missed = mutableSetOf<String>()
        val loadRequested = mutableSetOf<String>()
        var loadAll = false
    }

    private data class Copy(val data: MarkdownImageData, val origin: Origin, val header: MarkdownImageHeader)

    private data class Box(val widthPx: Int, val heightPx: Int)

    private data class Decoded(val bitmap: ImageBitmap, val bytes: Long, val width: Int)

    /** Where a local copy comes from: a payload, the cache before this showing, or a download now. */
    private enum class Origin { EMBEDDED, CACHE, DOWNLOADED }

    private enum class Route { PROXY, SOURCE }

    private companion object {
        const val LOG_TAG = "${LogTag.DEFAULT}.markdown.images"
    }
}
