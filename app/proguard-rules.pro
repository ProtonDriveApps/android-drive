# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in /home/mihha/Android/Sdk/tools/proguard/proguard-android.txt
# You can edit the include path and order by changing the proguardFiles
# directive in build.gradle.kts.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Add any project specific keep options here:

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Line numbers let Sentry deobfuscate stack traces; source file names stay hidden.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-keep class me.proton.core.paymentiap.presentation.ui.BillingIAPFragment { <init>(); }

# TODO Remove once the Drive SDK's consumer rules keep these callbacks, which its native code calls by name.
-keepclassmembers class me.proton.drive.sdk.internal.ProtonDriveSdkNativeClient { *** on*(...); }
# TODO Remove once the SDK's consumer rules keep the fields that hold its native clients alive.
-keepclassmembers,allowobfuscation class me.proton.drive.sdk.** { !static <fields>; }
# Event ids are built from the class's simple name and stored in the notification tables' primary keys.
-keepnames class me.proton.core.drive.announce.event.domain.entity.Event$*
# Its unique work name is built from its simple name and stored by WorkManager.
-keepnames class me.proton.core.drive.feature.flag.data.manager.FeatureFlagWorkManagerImpl
# TODO Remove once Core stops building these unique work names from simple class names.
-keepnames class me.proton.core.label.data.repository.LabelRepositoryImpl
-keepnames class me.proton.core.push.data.repository.PushRepositoryImpl
-keepnames class me.proton.core.usersettings.domain.entity.UserSettingsProperty$*
# Logs and Sentry messages name errors, view models and these classes by their simple class name.
-keepnames class me.proton.** extends java.lang.Throwable
-keepnames class me.proton.** extends androidx.lifecycle.ViewModel
-keepnames class me.proton.core.drive.crypto.domain.usecase.DecryptLinkName
-keepnames class me.proton.core.drive.crypto.domain.usecase.DecryptLinkXAttr
-keepnames class me.proton.core.drive.drivelink.download.domain.usecase.GetFile$State$**
-keepnames class me.proton.android.drive.ui.options.Option$*
-keepnames class me.proton.** implements me.proton.core.drive.files.presentation.entry.FileOptionEntry
-keepnames class me.proton.** implements me.proton.core.drive.link.domain.entity.NodeContext
# TODO Remove once the account Sentry hub gets the R8 mapping: without it, Core frames keep only their names, not their lines.
-keep,allowshrinking class !me.proton.core.drive.**,me.proton.core.** { *; }
# TODO Move the message queue off Java serialization; until then its computed serialVersionUID needs every name below.
-keep class me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage { *; }
-keepnames class me.proton.core.drive.messagequeue.domain.entity.BroadcastMessage$Type
-keepnames class me.proton.core.drive.messagequeue.domain.entity.UserAwareSerializable
-keepnames class kotlin.jvm.internal.DefaultConstructorMarker
