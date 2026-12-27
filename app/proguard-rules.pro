# Shizuku / AIDL 通道与反射实际调用类需要保留
-keep class moe.shizuku.server.** { *; }
-keep class rikka.shizuku.** { *; }

# 反射访问的系统 / MIUI 类不在本包内，仅屏蔽警告
-dontwarn android.telephony.**
-dontwarn miui.**
