# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.tmmedia.watermark.**$$serializer { *; }
-keepclassmembers class com.tmmedia.watermark.** { *** Companion; }
-keepclasseswithmembers class com.tmmedia.watermark.** { kotlinx.serialization.KSerializer serializer(...); }
