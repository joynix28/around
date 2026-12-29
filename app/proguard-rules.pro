# Les rapports d'erreur restent lisibles.
-keepattributes SourceFile,LineNumberTable,*Annotation*,InnerClasses,Signature
-renamesourcefileattribute SourceFile
# Le code natif de la carte appelle ces classes par leur nom.
-keep class org.maplibre.android.** { *; }
-keep class org.maplibre.geojson.** { *; }
-dontwarn org.maplibre.**
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# Sérialisation
-keepclassmembers class io.github.joynix28.idfmium.** { *** Companion; }
-keepclasseswithmembers class io.github.joynix28.idfmium.** { kotlinx.serialization.KSerializer serializer(...); }
