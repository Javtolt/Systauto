# kotlinx.serialization trae sus propias reglas; OkHttp y ML Kit también.
# Los modelos del núcleo se guardan en JSON con sus nombres: que R8 no los cambie.
-keep,includedescriptorclasses class systauto.nucleo.**$$serializer { *; }
-keepclassmembers class systauto.nucleo.** { *** Companion; }
-keepclasseswithmembers class systauto.nucleo.** { kotlinx.serialization.KSerializer serializer(...); }
