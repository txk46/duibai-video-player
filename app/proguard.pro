-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
-dontobfuscate
-keepclasseswithmembernames class * { native <methods>; }
# 解码包：原生代码按名字找 Java 类和方法
-keep class io.github.anilbeesetti.nextlib.** { *; }
-dontwarn io.github.anilbeesetti.**
