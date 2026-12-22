package io.github.javtolt.systauto

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.javtolt.systauto.ui.Raiz
import io.github.javtolt.systauto.ui.TemaSystauto

class PrincipalActivity : ComponentActivity() {
    private val contenedor get() = (application as SystautoApp).contenedor

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TemaSystauto {
                Raiz(contenedor)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        contenedor.sincronizar()
    }
}
