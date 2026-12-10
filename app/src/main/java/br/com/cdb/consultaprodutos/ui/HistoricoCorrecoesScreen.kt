package br.com.cdb.consultaprodutos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.EstoqueRepository

/** Histórico das correções feitas pelo app (lido dos ajustes no Varejo Fácil). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoricoCorrecoesScreen(dep: Dependencias, onVoltar: () -> Unit, onEntrar: () -> Unit) {
    var tentativa by rememberSaveable { mutableIntStateOf(0) }
    val estado by produceState<Carga<List<EstoqueRepository.ItemHistorico>>>(Carga.Carregando, tentativa) {
        value = Carga.Carregando
        value = carregar { dep.estoque.historico() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Histórico de correções") },
                navigationIcon = {
                    IconButton(onClick = onVoltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
                actions = {
                    IconButton(onClick = { tentativa++ }) { Icon(Icons.Default.Refresh, contentDescription = "Atualizar") }
                },
            )
        },
    ) { padding ->
        val modificador = Modifier.padding(padding)
        when (val atual = estado) {
            Carga.Carregando -> TelaCarregando("Buscando correções no Varejo Fácil…", modificador)
            is Carga.Erro -> TelaErro(atual, onTentarNovamente = { tentativa++ }, onEntrar = onEntrar, modifier = modificador)
            is Carga.Pronto -> if (atual.dado.isEmpty()) {
                TelaMensagem("Nenhuma correção ainda", "As correções feitas pelo app aparecem aqui.", modificador)
            } else {
                LazyColumn(modificador.fillMaxSize()) {
                    items(atual.dado, key = { it.idBase }) { item ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${Formato.data(item.data)}  ·  qtd ${Formato.quantidade(item.quantidade)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                if (!item.completa) {
                                    Text(
                                        "INCOMPLETA",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiary,
                                        modifier = Modifier
                                            .background(Amarelo, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text("+ No cupom: ${item.vendido}", style = MaterialTheme.typography.bodyMedium)
                            Text("− Levado: ${item.retirado}", style = MaterialTheme.typography.bodyMedium)
                            item.observacao?.substringAfter("usuario: ", "")?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    "Usuário: $it  ·  ${item.idBase}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
