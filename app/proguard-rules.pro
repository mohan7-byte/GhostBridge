# Keep Shizuku UserService & AIDL stubs
-keep class com.ghostbridge.app.host.shizuku.GhostBridgeUserService { *; }
-keep class com.ghostbridge.app.IGhostBridgeUserService { *; }
-keep class com.ghostbridge.app.IGhostBridgeUserService$Stub { *; }
-keep class com.ghostbridge.app.IGhostBridgeUserService$Stub$Proxy { *; }
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class androidx.media.** { *; }
-keep class android.support.v4.media.** { *; }

# Keep Android entry points
-keep class com.ghostbridge.app.GhostBridgeApp { *; }
-keep class com.ghostbridge.app.MainActivity { *; }
-keep class com.ghostbridge.app.host.service.** { *; }
-keep class com.ghostbridge.app.host.alerts.** { *; }
-keep class com.ghostbridge.app.host.media.GhostBridgeNotificationListener { *; }
-keep class com.ghostbridge.app.host.telecom.GhostBridgeInCallService { *; }
-keep class com.ghostbridge.app.controller.OtpActionReceiver { *; }
-keep class com.ghostbridge.app.controller.MirroredNotifActionReceiver { *; }
-keep class com.ghostbridge.app.controller.MediaNotifActionReceiver { *; }
-keep class com.ghostbridge.app.controller.CallNotifActionReceiver { *; }
-keep class com.ghostbridge.app.controller.BridgeCallScreeningService { *; }

# Keep kotlinx.serialization models & generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ghostbridge.app.data.model.**$$serializer { *; }
-keepclassmembers class com.ghostbridge.app.data.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.ghostbridge.app.data.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.ghostbridge.app.data.model.** { *; }

# Keep generic signatures & avoid harmless warnings
-keepattributes Signature
-keepattributes EnclosingMethod
-dontwarn java.lang.invoke.**
-dontwarn org.slf4j.**
-dontwarn javax.annotation.**
