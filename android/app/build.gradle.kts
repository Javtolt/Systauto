plugins {
    alias(libs.plugins.android.app)
    alias(libs.plugins.kotlin.compose)
}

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

    buildTypes {
        release {
            // Sin firmar: la firma .github/workflows/tienda-android.yml en un trabajo aparte, para que ni Gradle ni las
            // dependencias lleguen a ver la clave.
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
