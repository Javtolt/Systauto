// Los complementos se declaran aquí sin aplicarlos, para que se carguen una sola vez.
plugins {
    alias(libs.plugins.android.app) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
