# Reglas propias de netgrip-mobile para R8.
#
# kotlinx.serialization (>= 1.5), Ktor, OkHttp, Compose y zxing publican sus
# reglas de consumo dentro del AAR/JAR, asi que aqui solo va lo que el
# proyecto necesita por su cuenta.

# Serializers generados para las clases @Serializable del propio paquete. Las
# reglas de la libreria ya los conservan; esto es un cinturon por si algun DTO
# se resuelve por reflexion (serializer<T>() con tipos genericos).
-keepclassmembers @kotlinx.serialization.Serializable class dev.gnacho.netgrip.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class dev.gnacho.netgrip.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Ktor y OkHttp referencian clases opcionales que no estan en Android.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
