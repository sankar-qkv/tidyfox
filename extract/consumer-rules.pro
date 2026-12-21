# PdfBox-Android: optional JPEG 2000 decoder and BouncyCastle (encrypted PDFs)
# are referenced but may be absent or partly unused.
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
# PdfBox loads its font and glyph resources by class-relative paths.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
