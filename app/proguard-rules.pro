# Reglas de R8 propias de la app.
#
# Room, Compose y Navigation traen sus propias reglas (consumer rules).

# PdfBox-Android carga fuentes, mapas de caracteres y filtros por nombre y reflexión.
# Se conserva completo para que la exportación a PDF funcione igual en release que en debug.
-keep class com.tom_roush.pdfbox.** { *; }
-keep class com.tom_roush.fontbox.** { *; }
-keep class com.tom_roush.harmony.** { *; }

# Dependencias opcionales de PdfBox (imágenes JPEG 2000 y cifrado) que la app no incluye.
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
