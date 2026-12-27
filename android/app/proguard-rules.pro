# Keep Apache FTPServer & SLF4J classes
-keep class org.apache.ftpserver.** { *; }
-keep class org.apache.mina.** { *; }
-keep class org.slf4j.** { *; }
-dontwarn org.apache.ftpserver.**
-dontwarn org.apache.mina.**
-dontwarn org.slf4j.**

# Keep 7-Zip-JBinding native bridge & callbacks
-keep class net.sf.sevenzipjbinding.** { *; }
-keep interface net.sf.sevenzipjbinding.** { *; }
-dontwarn net.sf.sevenzipjbinding.**

# Keep Shizuku reflection fallback (newProcess + waitForTimeout)
-keep class rikka.shizuku.** { *; }
-keepclassmembers class rikka.shizuku.Shizuku { *** newProcess(...); }
-keep class rikka.shizuku.ShizukuRemoteProcess { *; }
-keep class com.glimpse.files.data.ShizukuFileService { *; }

# Keep PDFBox-Android runtime essentials & silence optional desktop refs
-keep class com.tom_roush.pdfbox.android.** { *; }
-keep class com.tom_roush.pdfbox.pdmodel.font.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.apache.commons.**
-dontwarn org.apache.log4j.**
-dontwarn org.apache.avalon.**
-dontwarn javax.naming.**
-dontwarn javax.management.**
