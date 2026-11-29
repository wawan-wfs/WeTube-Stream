-keep class com.wfsproject.wetubestream.core.NativeBridge { *; }
-keepclassmembers class com.wfsproject.wetubestream.core.NativeBridge {
    <methods>;
}
-keep class com.wfsproject.wetubestream.core.** { *; }
-keep class com.wfsproject.wetubestream.downloads.** { *; }
-keep class com.wfsproject.wetubestream.remote.** { *; }
-keep class com.wfsproject.wetubestream.widget.WeTubeWidgetProvider { *; }

# kotlinx.serialization rules for R8
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.wfsproject.wetubestream.**$$serializer { *; }
-keepclassmembers class com.wfsproject.wetubestream.** {
    *** Companion;
}
-keepclasseswithmembers class com.wfsproject.wetubestream.** {
    kotlinx.serialization.KSerializer serializer(...);
}
