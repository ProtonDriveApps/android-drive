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

package me.proton.core.drive.trash.data.repository

import me.proton.core.domain.arch.DataResult
import me.proton.core.domain.entity.UserId
import me.proton.core.drive.base.domain.entity.SaveAction
import me.proton.core.drive.link.domain.entity.Link
import me.proton.core.drive.base.domain.extension.toResult
import me.proton.core.drive.base.domain.util.coRunCatchingException
import me.proton.core.drive.link.domain.entity.LinkId
import me.proton.core.drive.link.domain.repository.LinkRepository
import me.proton.core.drive.link.domain.usecase.InsertOrUpdateLinks
import me.proton.core.drive.link.domain.usecase.SortLinksByParents
import me.proton.core.drive.linktrash.data.db.LinkTrashDatabase
import me.proton.core.drive.linktrash.domain.entity.TrashState
import me.proton.core.drive.share.domain.entity.ShareId
import me.proton.core.drive.share.domain.usecase.GetShare
import me.proton.core.drive.volume.data.api.VolumeApiDataSource
import me.proton.core.drive.linktrash.domain.repository.LinkTrashRepository
import me.proton.core.drive.trash.domain.repository.DriveTrashRepository
import me.proton.core.drive.volume.domain.entity.VolumeId
import javax.inject.Inject

class DriveTrashRepositoryImpl @Inject constructor(
    private val sdk: DriveTrashRepositorySdk,
    private val linkTrashRepository: LinkTrashRepository,
    private val volumeApi: VolumeApiDataSource,
    private val linkRepository: LinkRepository,
    private val db: LinkTrashDatabase,
    private val insertOrUpdateLinks: InsertOrUpdateLinks,
    private val sortLinksByParents: SortLinksByParents,
    private val getShare: GetShare,
) : DriveTrashRepository {

    override suspend fun sendToTrash(
        userId: UserId,
        volumeId: VolumeId,
        links: List<LinkId>,
    ): Map<LinkId, DataResult<Unit>> = sdk.sendToTrash(userId, volumeId, links)

    override suspend fun restoreFromTrash(
        userId: UserId,
        volumeId: VolumeId,
        links: List<LinkId>,
    ): Map<LinkId, DataResult<Unit>> = sdk.restoreFromTrash(userId, volumeId, links)

    override suspend fun emptyTrash(userId: UserId, volumeId: VolumeId) {
        sdk.emptyTrash(userId, volumeId)
        linkTrashRepository.markTrashedLinkAsDeleted(userId, volumeId)
    }

    override suspend fun deleteItemsFromTrash(
        userId: UserId,
        volumeId: VolumeId,
        links: List<LinkId>,
    ): Map<LinkId, DataResult<Unit>> = sdk.deleteItemsFromTrash(userId, volumeId, links)

    /** The only trash operation the SDK does not cover yet. */
    override suspend fun fetchTrashContent(
        userId: UserId,
        volumeId: VolumeId,
        pageIndex: Int,
        pageSize: Int,
    ): Result<Pair<List<Link>, SaveAction>> = coRunCatchingException {
        val allParents = mutableSetOf<Link>()
        val allLinks = mutableSetOf<Link>()
        val fetchedLinks = mutableSetOf<Link>()
        volumeApi
            .getShareTrashes(userId, volumeId.id, pageIndex, pageSize)
            .forEach { shareTrash ->
                val cachedLinks = linkRepository.getCachedLinks(userId, shareTrash.shareId, shareTrash.linkIds.toSet())
                allLinks.addAll(cachedLinks)
                val notCachedLinkIds = shareTrash.linkIds.toSet() - cachedLinks.map { link -> link.id.id }.toSet()
                if (notCachedLinkIds.isNotEmpty()) {
                    val shareId = getShare(ShareId(userId, shareTrash.shareId)).toResult().getOrThrow().id
                    val (parents, links) = linkRepository.fetchLinks(shareId, notCachedLinkIds).getOrThrow()
                    allParents.addAll(parents)
                    allLinks.addAll(links)
                    fetchedLinks.addAll(links)
                }
            }
        Pair(
            allLinks.toList(),
            SaveAction {
                db.inTransaction {
                    insertOrUpdateLinks(sortLinksByParents((fetchedLinks + allParents).toSet().toList()))
                    // A cached link of the page can be deleted for good while the page is fetched;
                    // fetched links and their parents were just stored. Mark only present links.
                    val presentKeys = cachedKeys(userId, allLinks.map { link -> link.id })
                    linkTrashRepository.insertOrUpdateTrashState(
                        volumeId = volumeId,
                        linkIds = allLinks.map { link -> link.id }.filter { linkId -> linkId.key in presentKeys },
                        trashState = TrashState.TRASHED,
                    )
                }
            },
        )
    }

    private suspend fun cachedKeys(userId: UserId, linkIds: List<LinkId>): Set<Pair<ShareId, String>> =
        linkIds
            .groupBy { linkId -> linkId.shareId }
            .flatMap { (shareId, ids) ->
                linkRepository.getCachedLinks(userId, shareId.id, ids.map { linkId -> linkId.id }.toSet())
            }
            .map { link -> link.id.key }
            .toSet()

    private val LinkId.key: Pair<ShareId, String> get() = shareId to id
}
