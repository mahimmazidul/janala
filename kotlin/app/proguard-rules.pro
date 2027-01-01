# Keep serialization models and Media3/OkHttp reflection-free contracts.
-keepattributes Signature,InnerClasses,EnclosingMethod
-keep class net.janala.app.data.** { *; }
-keep class net.janala.app.domain.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
