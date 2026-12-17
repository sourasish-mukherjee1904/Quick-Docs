# Room Database, Bundled SQLite JNI & Entities
-keep class * extends androidx.room.RoomDatabase
-keep class com.quickdocs.app.data.local.** { *; }
-keep class androidx.sqlite.** { *; }
-dontwarn androidx.room.paging.**

# ONNX Runtime JNI & all-MiniLM-L6-v2
-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**

# WorkManager CoroutineWorker
-keep class com.quickdocs.app.data.work.DocumentIndexingWorker { *; }

# PDFBox Android & Jsoup
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.tom_roush.pdfbox.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn org.bouncycastle.**
-dontwarn org.apache.commons.**

-keep class org.jsoup.** { *; }
-dontwarn org.jsoup.**

# ML Kit optional warnings
-dontwarn com.google.mlkit.**
-dontwarn com.google.android.gms.**
