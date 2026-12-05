# Tesseract and Leptonica are reached from native code by class, field and method name
# (GetFieldID, GetMethodID, FindClass), so R8 must neither rename nor remove any of them.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-keep class cz.adaptech.tesseract4android.** { *; }

# Stack traces in Play Console stay readable with the mapping file R8 writes.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
