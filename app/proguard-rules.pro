# Shizuku / AIDL 通道与反射实际调用类需要保留
-keep class moe.shizuku.server.** { *; }
-keep class rikka.shizuku.** { *; }

# 反射访问的系统 / MIUI 类不在本包内，仅屏蔽警告
-dontwarn android.telephony.**
-dontwarn miui.**

# 发布包移除 logcat 调试输出（应用自身日志走 LogBus；保留 getStackTraceString 供 CrashHandler 使用）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static boolean isLoggable(...);
}
