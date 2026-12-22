plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serializacion)
}

group = "io.github.javtolt.systauto"
version = "0.1.0"

// Código de bytes de Java 17, el que entiende Android, compile con el JDK que compile.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(libs.serializacion.json)
    api(libs.corrutinas.core)
    api(libs.okhttp)
    implementation(libs.zxing)
    testImplementation(libs.junit)
    testImplementation(libs.corrutinas.test)
}
