# FileWise ProGuard/R8 规则
#
# 基线策略：不做任何 keep，让 R8 尽可能裁剪。
# 只有在实测发现运行时崩溃时才逐条加回。

# 保留崩溃堆栈可读性（不影响体积，只影响 mapping 文件）
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# release 构建剥离 verbose 和 debug 级别的日志（保留 i/w/e）
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
