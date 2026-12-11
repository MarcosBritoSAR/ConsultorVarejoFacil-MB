package br.com.cdb.novoapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.cdb.varejofacil.core.ui.coresBarraTopo
import br.com.cdb.varejofacil.core.ui.coresBotaoBarra

/** Tela inicial provisória: o login no Varejo Fácil já funciona pelo núcleo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InicioScreen(usuario: String?, lojaId: Long, onSair: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Novo App Varejo") },
                actions = { TextButton(onClick = onSair, colors = coresBotaoBarra()) { Text("Sair") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Em construção", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Login e integração com o Varejo Fácil já funcionam (núcleo compartilhado). " +
                            "As telas deste app entram aqui.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(
                "Loja $lojaId" + (usuario?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
