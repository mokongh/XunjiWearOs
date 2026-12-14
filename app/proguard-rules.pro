# Baseline profile 采样（benchmark 变体走 R8）：AndroidJUnitRunner 会反射/直接引用 androidx.tracing
-keep class androidx.tracing.** { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.xunji.wear.data.remote.**$$serializer { *; }
-keepclassmembers class com.xunji.wear.data.remote.** {
    *** Companion;
}
-keepclasseswithmembers class com.xunji.wear.data.remote.** {
    kotlinx.serialization.KSerializer serializer(...);
}
