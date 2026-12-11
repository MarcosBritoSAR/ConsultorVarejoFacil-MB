package br.com.cdb.consultaprodutos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.PrecoRepository
import kotlinx.coroutines.launch

/** Estado da alteração de preço (um envio por vez; nada é gravado antes de confirmar). */
class AlterarPrecoViewModel(private val dep: Dependencias, private val produtoId: Long) : ViewModel() {
    var atual by mutableStateOf<Carga<PrecoRepository.PrecoAtual>>(Carga.Carregando)
    var novoTexto by mutableStateOf("")
    var validacao by mutableStateOf<String?>(null)
    var emConfirmacao by mutableStateOf<Double?>(null)
    var enviando by mutableStateOf(false)
    var concluido by mutableStateOf<PrecoRepository.Alteracao?>(null)
    var erroEnvio by mutableStateOf<Carga.Erro?>(null)

    init {
        recarregar()
    }

    fun recarregar() {
        atual = Carga.Carregando
        viewModelScope.launch { atual = carregar { dep.precos.precoAtual(produtoId) } }
    }

    /** "4,99", "4.99" e "1.299,90" viram número; com vírgula, o ponto é separador de milhar. */
    private fun numero(texto: String): Double? {
        val t = texto.trim().replace("R$", "").replace(" ", "")
        if (t.isEmpty()) return null
        val normal = if (t.contains(',')) t.replace(".", "").replace(",", ".") else t
        return normal.toDoubleOrNull()
    }

    fun revisar() {
        val a = (atual as? Carga.Pronto)?.dado ?: return
        val novo = numero(novoTexto)
        validacao = if (novoTexto.isNotBlank() && novo == null) "Valor inválido." else dep.precos.validar(a, novo)
        if (validacao == null) {
            emConfirmacao = novo
            erroEnvio = null
        }
    }

    /** Cancela a confirmação: volta para a edição sem alterar nada. */
    fun cancelar() {
        if (enviando) return
        emConfirmacao = null
        erroEnvio = null
    }

    fun confirmar() {
        val a = (atual as? Carga.Pronto)?.dado ?: return
        val novo = emConfirmacao ?: return
        if (enviando || concluido != null) return
        enviando = true
        erroEnvio = null
        viewModelScope.launch {
            when (val r = carregar { dep.precos.alterar(a, novo) }) {
                is Carga.Pronto -> concluido = r.dado
                is Carga.Erro -> erroEnvio = r
                Carga.Carregando -> Unit
            }
            enviando = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlterarPrecoScreen(
    dep: Dependencias,
    produtoId: Long,
    onVoltar: () -> Unit,
    onConcluido: () -> Unit,
    onEntrar: () -> Unit,
) {
    val vm: AlterarPrecoViewModel = viewModel(key = "preco-$produtoId") { AlterarPrecoViewModel(dep, produtoId) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Alterar preço") },
                navigationIcon = {
                    IconButton(onClick = { if (vm.concluido != null) onConcluido() else onVoltar() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
            )
        },
    ) { padding ->
        val modificador = Modifier.padding(padding)
        when (val estado = vm.atual) {
            Carga.Carregando -> TelaCarregando("Lendo o preço no Varejo Fácil…", modificador)
            is Carga.Erro -> TelaErro(estado, onTentarNovamente = { vm.recarregar() }, onEntrar = onEntrar, modifier = modificador)
            is Carga.Pronto -> Conteudo(dep, vm, estado.dado, onConcluido, onEntrar, modificador)
        }
    }
}

@Composable
private fun Conteudo(
    dep: Dependencias,
    vm: AlterarPrecoViewModel,
    a: PrecoRepository.PrecoAtual,
    onConcluido: () -> Unit,
    onEntrar: () -> Unit,
    modifier: Modifier,
) {
    val confirmando = vm.emConfirmacao
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(a.descricao, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Cód. ${a.produtoId}  ·  Loja ${dep.sessao.lojaId}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Card(colors = CardDefaults.cardColors(containerColor = Azul, contentColor = Branco)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Preço de venda atual", style = MaterialTheme.typography.labelLarge)
                Text(Formato.moeda(a.precoVenda), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Último reajuste: ${Formato.data(a.dataUltimoReajuste)}" +
                        (a.custoReposicao?.let { "  ·  Custo de reposição ${Formato.moeda(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        val concluido = vm.concluido
        if (concluido != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Preço alterado no Varejo Fácil", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${Formato.moeda(concluido.anterior)} → ${Formato.moeda(concluido.novo)}", style = MaterialTheme.typography.titleLarge)
                    Text("Conferido no sistema após a gravação.", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "A carga para os caixas e balanças não foi enviada (faça pelo processo de costume).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(onClick = onConcluido, modifier = Modifier.fillMaxWidth()) { Text("Voltar à ficha") }
                }
            }
        } else if (confirmando == null) {
            OutlinedTextField(
                value = vm.novoTexto,
                onValueChange = { novo ->
                    vm.novoTexto = novo.filter { it.isDigit() || it == ',' || it == '.' }
                    vm.validacao = null
                },
                label = { Text("Novo preço de venda") },
                prefix = { Text("R$ ") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            vm.validacao?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Button(onClick = { vm.revisar() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Revisar alteração") }
        } else {
            // Confirmação explícita antes de gravar.
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Confirme a alteração", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${Formato.moeda(a.precoVenda)} → ${Formato.moeda(confirmando)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val variacao = (confirmando - a.precoVenda) / a.precoVenda * 100
                    if (a.precoVenda > 0) {
                        Text(
                            (if (variacao > 0) "Aumento de " else "Redução de ") + Formato.quantidade(kotlin.math.abs(Math.round(variacao * 10) / 10.0)) + "%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    a.custoReposicao?.takeIf { it > 0 }?.let { custo ->
                        if (confirmando < custo) {
                            Text(
                                "Atenção: o novo preço fica ABAIXO do custo de reposição (${Formato.moeda(custo)}).",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    HorizontalDivider()
                    Text(
                        "Altera o preço de varejo (preço 1) deste produto na loja ${dep.sessao.lojaId}. " +
                            "Ofertas e preço de atacado não mudam.",
                        style = MaterialTheme.typography.bodySmall,
                    )

                    vm.erroEnvio?.let { erro ->
                        Text("Não alterado: ${erro.mensagem}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        if (erro.sessaoExpirada) TextButton(onClick = onEntrar) { Text("Entrar novamente") }
                    }

                    if (vm.enviando) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("Gravando e conferindo no Varejo Fácil…")
                        }
                    } else {
                        Button(onClick = { vm.confirmar() }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                            Text(if (vm.erroEnvio == null) "Confirmar alteração" else "Tentar novamente", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = { vm.cancelar() }, modifier = Modifier.fillMaxWidth()) { Text("Cancelar") }
                    }
                }
            }
        }

        // Histórico das alterações feitas neste aparelho (a API não guarda histórico de preço).
        val historico = dep.precos.historicoNoAparelho(a.produtoId)
        if (historico.isNotEmpty()) {
            Text("Alterações feitas por este aparelho", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            historico.take(10).forEach { h ->
                Text(
                    "${Formato.data(h.dataHora)} ${h.dataHora.substringAfter('T').take(5)}  ·  " +
                        "${Formato.moeda(h.anterior)} → ${Formato.moeda(h.novo)}  ·  ${h.usuario}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
