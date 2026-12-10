package br.com.cdb.consultaprodutos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InicioScreen(
    usuario: String?,
    lojaId: Long,
    onPesquisarDescricao: (String) -> Unit,
    onPesquisarCodigo: (String) -> Unit,
    onLerCodigoBarras: () -> Unit,
    onCorrecaoEstoque: () -> Unit,
    onSair: () -> Unit,
) {
    var descricao by rememberSaveable { mutableStateOf("") }
    var codigo by rememberSaveable { mutableStateOf("") }

    fun pesquisarDescricao() {
        if (descricao.trim().length >= 2) onPesquisarDescricao(descricao.trim())
    }
    fun pesquisarCodigo() {
        if (codigo.isNotBlank()) onPesquisarCodigo(codigo.trim())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Consulta de Produtos") },
                actions = { TextButton(onClick = onSair, colors = coresBotaoBarra()) { Text("Sair") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1) Leitura de código de barras: a forma mais rápida, em destaque.
            Button(
                onClick = onLerCodigoBarras,
                colors = coresBotaoDestaque(),
                modifier = Modifier.fillMaxWidth().height(72.dp),
            ) {
                Text("Ler código de barras", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }

            // 2) Pesquisa por descrição.
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Pesquisar por descrição", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = descricao,
                        onValueChange = { descricao = it },
                        placeholder = { Text("Ex.: arroz tio") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Search,
                        ),
                        keyboardActions = KeyboardActions(onSearch = { pesquisarDescricao() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = { pesquisarDescricao() },
                        enabled = descricao.trim().length >= 2,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Pesquisar") }
                }
            }

            // 3) Pesquisa por código (interno ou de barras digitado).
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Pesquisar por código", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Código interno ou código de barras digitado",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = codigo,
                        onValueChange = { novo -> codigo = novo.filter { !it.isWhitespace() } },
                        placeholder = { Text("Ex.: 1234") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { pesquisarCodigo() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = { pesquisarCodigo() },
                        enabled = codigo.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Abrir produto") }
                }
            }

            // 4) Operações que alteram o Varejo Fácil.
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Operações", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onCorrecaoEstoque, modifier = Modifier.fillMaxWidth()) {
                        Text("Correção de estoque (substituição na venda)")
                    }
                }
            }

            Spacer(Modifier.width(1.dp))
            Text(
                "Loja $lojaId" + (usuario?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
