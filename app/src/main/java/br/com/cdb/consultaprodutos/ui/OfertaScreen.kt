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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import br.com.cdb.consultaprodutos.data.OfertaRepository
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val formatoData: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Estado do formulário de oferta (sobrevive à rotação e ao seletor de datas). */
class OfertaViewModel(private val dep: Dependencias, private val produtoId: Long) : ViewModel() {
    var produto by mutableStateOf<Carga<OfertaRepository.DadosProduto>>(Carga.Carregando)
    var inicio by mutableStateOf<LocalDate>(LocalDate.now())
    var fim by mutableStateOf<LocalDate>(LocalDate.now().plusDays(6))
    var varejo by mutableStateOf("")
    var atacado by mutableStateOf("")
    var validacao by mutableStateOf<String?>(null)
    var revisao by mutableStateOf<OfertaRepository.Oferta?>(null)
    var enviando by mutableStateOf(false)
    var criado by mutableStateOf<OfertaRepository.EncarteCriado?>(null)
    var erroEnvio by mutableStateOf<Carga.Erro?>(null)

    init {
        carregarProduto()
    }

    fun carregarProduto() {
        produto = Carga.Carregando
        viewModelScope.launch { produto = carregar { dep.ofertas.dadosProduto(produtoId) } }
    }

    /** "12,99", "12.99" e "1.299,90" viram número; com vírgula, o ponto é separador de milhar. */
    private fun preco(texto: String): Double? {
        val t = texto.trim().replace("R$", "").replace(" ", "")
        val normal = if (t.contains(',')) t.replace(".", "").replace(",", ".") else t
        return normal.toDoubleOrNull()
    }

    fun revisar() {
        val p = (produto as? Carga.Pronto)?.dado ?: return
        val v = varejo.takeIf { it.isNotBlank() }?.let { preco(it) ?: -1.0 }
        val a = atacado.takeIf { it.isNotBlank() }?.let { preco(it) ?: -1.0 }
        val oferta = OfertaRepository.Oferta(p, inicio, fim, v, a)
        validacao = dep.ofertas.validar(oferta)
        if (validacao == null) {
            revisao = oferta
            erroEnvio = null
        }
    }

    fun editar() {
        if (enviando || criado != null) return
        revisao = null
        erroEnvio = null
    }

    /** Um envio por vez: o botão fica travado até a resposta. */
    fun criar() {
        val o = revisao ?: return
        if (enviando || criado != null) return
        enviando = true
        erroEnvio = null
        viewModelScope.launch {
            when (val r = carregar { dep.ofertas.criar(o) }) {
                is Carga.Pronto -> criado = r.dado
                is Carga.Erro -> erroEnvio = r
                Carga.Carregando -> Unit
            }
            enviando = false
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfertaScreen(dep: Dependencias, produtoId: Long, onVoltar: () -> Unit, onEntrar: () -> Unit) {
    val vm: OfertaViewModel = viewModel(key = "oferta-$produtoId") { OfertaViewModel(dep, produtoId) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Adicionar oferta") },
                navigationIcon = {
                    IconButton(onClick = onVoltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
            )
        },
    ) { padding ->
        val modificador = Modifier.padding(padding)
        when (val estado = vm.produto) {
            Carga.Carregando -> TelaCarregando("Carregando o produto…", modificador)
            is Carga.Erro -> TelaErro(estado, onTentarNovamente = { vm.carregarProduto() }, onEntrar = onEntrar, modifier = modificador)
            is Carga.Pronto -> Formulario(vm, estado.dado, onVoltar, onEntrar, modificador)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Formulario(
    vm: OfertaViewModel,
    p: OfertaRepository.DadosProduto,
    onVoltar: () -> Unit,
    onEntrar: () -> Unit,
    modifier: Modifier,
) {
    var escolhendoData by remember { mutableStateOf<String?>(null) } // "inicio" | "fim"
    val travado = vm.revisao != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(p.descricao, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Cód. ${p.id}  ·  Varejo atual ${Formato.moeda(p.precoVarejo)}" +
                if (p.aceitaAtacado) "  ·  Atacado ${Formato.moeda(p.precoAtacado)} a partir de ${Formato.quantidade(p.quantidadeMinimaAtacado)}" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { escolhendoData = "inicio" }, enabled = !travado, modifier = Modifier.weight(1f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Data inicial", style = MaterialTheme.typography.labelSmall)
                    Text(vm.inicio.format(formatoData), fontWeight = FontWeight.SemiBold)
                }
            }
            OutlinedButton(onClick = { escolhendoData = "fim" }, enabled = !travado, modifier = Modifier.weight(1f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Data final", style = MaterialTheme.typography.labelSmall)
                    Text(vm.fim.format(formatoData), fontWeight = FontWeight.SemiBold)
                }
            }
        }

        OutlinedTextField(
            value = vm.varejo,
            onValueChange = { novo -> if (!travado) vm.varejo = novo.filter { it.isDigit() || it == ',' || it == '.' } },
            label = { Text("Preço de varejo na oferta (opcional)") },
            prefix = { Text("R$ ") },
            singleLine = true,
            enabled = !travado,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )

        if (p.aceitaAtacado) {
            OutlinedTextField(
                value = vm.atacado,
                onValueChange = { novo -> if (!travado) vm.atacado = novo.filter { it.isDigit() || it == ',' || it == '.' } },
                label = { Text("Preço de atacado na oferta (opcional)") },
                prefix = { Text("R$ ") },
                supportingText = {
                    Text("Vale a partir de ${Formato.quantidade(p.quantidadeMinimaAtacado)} unidades (quantidade do cadastro).")
                },
                singleLine = true,
                enabled = !travado,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                "Oferta de atacado indisponível: este produto não tem preço de atacado e quantidade mínima cadastrados no Varejo Fácil.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        vm.validacao?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }

        val revisao = vm.revisao
        if (revisao == null) {
            Button(onClick = { vm.revisar() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Revisar oferta") }
        } else {
            RevisaoOferta(revisao, vm, onVoltar, onEntrar)
        }
        Spacer(Modifier.height(24.dp))
    }

    escolhendoData?.let { qual ->
        val inicial = if (qual == "inicio") vm.inicio else vm.fim
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = inicial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { escolhendoData = null },
            confirmButton = {
                TextButton(onClick = {
                    estado.selectedDateMillis?.let { ms ->
                        val data = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        if (qual == "inicio") {
                            vm.inicio = data
                            if (vm.fim.isBefore(data)) vm.fim = data
                        } else {
                            vm.fim = data
                        }
                        vm.validacao = null
                    }
                    escolhendoData = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { escolhendoData = null }) { Text("Cancelar") } },
        ) {
            DatePicker(state = estado)
        }
    }
}

@Composable
private fun RevisaoOferta(o: OfertaRepository.Oferta, vm: OfertaViewModel, onVoltar: () -> Unit, onEntrar: () -> Unit) {
    val criado = vm.criado
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (criado != null) {
                Text(
                    if (criado.jaExistia) "Este encarte já existia no Varejo Fácil" else "Oferta criada no Varejo Fácil",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text("Encarte: ${criado.descricao}" + (criado.id?.let { " (nº $it)" } ?: ""), fontWeight = FontWeight.SemiBold)
                Text("Válido de ${criado.inicio.format(formatoData)} a ${criado.fim.format(formatoData)} · status Ativo")
                Text(
                    "A carga para os caixas e balanças não foi enviada (faça pelo processo de costume).",
                    style = MaterialTheme.typography.bodySmall,
                )
                Button(onClick = onVoltar, modifier = Modifier.fillMaxWidth()) { Text("Voltar à ficha") }
                return@Column
            }

            Text("Confira antes de criar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Encarte: ${o.produto.descricao}", fontWeight = FontWeight.SemiBold)
            Text("Período: ${o.inicio.format(formatoData)} a ${o.fim.format(formatoData)} · criado já Ativo")
            HorizontalDivider()
            o.varejo?.let { v ->
                Text("Varejo: ${Formato.moeda(v)}  (atual ${Formato.moeda(o.produto.precoVarejo)})")
                if (o.produto.precoVarejo != null && v >= o.produto.precoVarejo) {
                    Text("Atenção: o preço da oferta não é menor que o preço atual.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            o.atacado?.let { a ->
                Text("Atacado: ${Formato.moeda(a)} a partir de ${Formato.quantidade(o.produto.quantidadeMinimaAtacado)}  (atual ${Formato.moeda(o.produto.precoAtacado)})")
                if (o.varejo != null && a >= o.varejo) {
                    Text("Atenção: o atacado não é menor que o varejo da oferta.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text("A carga não é enviada automaticamente.", style = MaterialTheme.typography.bodySmall)

            vm.erroEnvio?.let { erro ->
                Text(erro.mensagem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                if (erro.sessaoExpirada) {
                    TextButton(onClick = onEntrar) { Text("Entrar novamente") }
                }
            }

            if (vm.enviando) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Criando o encarte…")
                }
            } else {
                Button(onClick = { vm.criar() }, colors = coresBotaoDestaque(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (vm.erroEnvio == null) "Criar oferta" else "Tentar novamente", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { vm.editar() }, modifier = Modifier.fillMaxWidth()) { Text("Voltar e editar") }
            }
        }
    }
}
