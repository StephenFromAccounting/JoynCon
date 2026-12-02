# Shizuku instantiates UInputBridgeService by reflection (no-arg constructor) - never strip it.
-keep class com.eastonseidel.joyncon.shizuku.** { *; }
-keep class dev.eastonseidel.joyncon.shizuku.** { *; }
# Root mode entry point is started by app_process via its static main().
-keep class com.eastonseidel.joyncon.root.** { *; }
-keep class rikka.shizuku.** { *; }
