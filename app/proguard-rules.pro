# Shizuku.newProcess is called by reflection (see ShizukuShell).
-keepclassmembers class rikka.shizuku.Shizuku { *** newProcess(...); }

# RaHash's native methods are bound by name from rahash.c (Java_<package>_RaHash_<method>).
-keep class com.brumeh.pocketbolts.achievements.RaHash { native <methods>; }
