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
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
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
}
