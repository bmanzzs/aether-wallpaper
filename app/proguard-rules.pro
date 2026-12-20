# Keep Android entry points reachable by the launcher, WallpaperService host, and PackageInstaller
-keep class com.aether.livewall.service.AetherWallpaperService { *; }
-keep class com.aether.livewall.MainActivity { *; }
-keep class com.aether.livewall.update.AetherApp { *; }
-keep class com.aether.livewall.update.UpdateCheckJob { *; }
-keep class com.aether.livewall.update.UpdateService { *; }
-keep class com.aether.livewall.update.UpdateReceiver { *; }
-keepattributes *Annotation*,Signature
