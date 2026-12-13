# Keep JNA & UniFFI classes for release builds
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class uniffi.openboard_core.** { *; }
