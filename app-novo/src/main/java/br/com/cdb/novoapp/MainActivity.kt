package br.com.cdb.novoapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import br.com.cdb.novoapp.ui.Navegacao
import br.com.cdb.varejofacil.core.ui.TemaVarejo

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val dependencias = (application as NovoApp).dependencias
        setContent {
            TemaVarejo {
                Navegacao(dependencias)
            }
        }
    }
}
