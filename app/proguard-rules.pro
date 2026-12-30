# Shizuku instancia este servicio por reflexión dentro del proceso "shell".
-keep class com.rendimax.app.shizuku.ShellService { *; }
-keep class com.rendimax.app.IShellService { *; }
-keep class com.rendimax.app.IShellService$Stub { *; }
-keep class com.rendimax.app.IShellService$Stub$Proxy { *; }
-keep class rikka.shizuku.** { *; }

-keep class com.rendimax.app.shizuku.** { *; }
-dontwarn android.view.InputChannel
-dontwarn android.view.InputMonitor
-dontwarn android.view.InputEventReceiver
-dontwarn android.hardware.input.InputManagerGlobal
