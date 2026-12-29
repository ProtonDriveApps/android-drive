# Minified build type only, on top of the rules TestKeepRules.kt generates: library members the test APK's -applymapping still calls by their original names. A minified test failing with NoSuchMethodError or NoClassDefFoundError needs a keep here.
-keep class kotlin.coroutines.ContinuationInterceptor$DefaultImpls {
    void releaseInterceptedContinuation(kotlin.coroutines.ContinuationInterceptor, kotlin.coroutines.Continuation);
}
-keep class kotlin.coroutines.jvm.internal.DebugProbesKt {
    void probeCoroutineSuspended(kotlin.coroutines.Continuation);
}
-keep class kotlinx.coroutines.BuildersKt {
    java.lang.Object runBlockingK$default(kotlin.coroutines.CoroutineContext, kotlin.jvm.functions.Function2, int, java.lang.Object);
}
-keep class kotlinx.coroutines.Job {
    kotlinx.coroutines.DisposableHandle invokeOnCompletion$default(kotlinx.coroutines.Job, boolean, boolean, kotlin.jvm.functions.Function1, int, java.lang.Object);
}
-keep class kotlinx.serialization.encoding.CompositeEncoder {
    boolean shouldEncodeElementDefault(kotlinx.serialization.descriptors.SerialDescriptor, int);
}
