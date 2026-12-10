package br.com.cdb.consultaprodutos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import br.com.cdb.consultaprodutos.ui.Navegacao
import br.com.cdb.consultaprodutos.ui.TemaConsulta

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Barras superiores azuis: ícones da barra de status em branco.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val dependencias = (application as ConsultaApp).dependencias
        setContent {
            TemaConsulta {
                Navegacao(dependencias)
            }
        }
    }
}
