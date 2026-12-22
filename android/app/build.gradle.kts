plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.compose)
}

// Firma de la versión de Google Play: la clave de subida nunca está en el repositorio, llega por variables de entorno
// (.github/workflows/tienda-android.yml). Sin ellas, la versión de publicación compila igual, pero sin firmar.
val claveSubida: String? = System.getenv("SYSTAUTO_CLAVE_SUBIDA")

android {
    namespace = "io.github.javtolt.systauto"
    compileSdk = 37

    defaultConfig {
        // Identificador en Google Play: no se puede cambiar después de publicar (ver docs/decisiones.md).
        applicationId = "io.github.javtolt.systauto"
        minSdk = 26
        targetSdk = 37
        // Google Play no admite repetir número: la CI pone el suyo, que siempre sube.
        versionCode = System.getenv("SYSTAUTO_NUMERO_VERSION")?.toInt() ?: 1
        versionName = "0.1.0"
        // Solo para las capturas de las tiendas (androidTest/Capturas.kt), no hay más pruebas en el móvil.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (claveSubida != null) {
            create("subida") {
                storeFile = file(claveSubida)
                storeType = "PKCS12"
                storePassword = System.getenv("SYSTAUTO_CLAVE_SUBIDA_CONTRASENA")
                keyAlias = "subida"
                keyPassword = System.getenv("SYSTAUTO_CLAVE_SUBIDA_CONTRASENA")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("subida")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("io.github.javtolt.systauto:nucleo:0.1.0")
    implementation(libs.corrutinas.android)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.iconos)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.mlkit.texto)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext.junit)
    debugImplementation(libs.compose.ui.test.manifest)
}
