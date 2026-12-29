# androidTest APK of the minified build type. Compile-only annotations and optional dependencies of test libraries (hilt-android-testing, okhttp-tls).
-dontwarn com.google.auto.value.AutoValue
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn org.junit.jupiter.api.**
-dontwarn org.slf4j.**
# Espresso's accessibility checks are built against an older protobuf-lite than the app's.
-dontwarn com.google.protobuf.GeneratedMessageLite$MergeFromVisitor
-dontwarn com.google.protobuf.GeneratedMessageLite$Visitor
