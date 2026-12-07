# FileWise ProGuard / R8 规则

# 保留崩溃堆栈可读性（仅影响 mapping.txt，不增加 APK 体积）
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 保护 DataStore 持久化按枚举名（.name / .valueOf）序列化的模型枚举，防止未来重构被 R8 重命名破坏存量数据
-keepclassmembers,allowoptimization enum com.lianglliu.filewise.core.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# release 构建剥离 verbose 和 debug 级别的日志（保留 i/w/e）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
