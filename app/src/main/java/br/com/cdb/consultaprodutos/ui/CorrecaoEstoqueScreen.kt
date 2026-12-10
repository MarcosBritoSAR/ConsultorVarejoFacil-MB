package br.com.cdb.consultaprodutos.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.EstoqueRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrecaoEstoqueScreen(
    dep: Dependencias,
    codigoLidoVendido: String?,
    codigoLidoRetirado: String?,
    onConsumirCodigoLido: (CampoProduto) -> Unit,
    onLerCodigo: (CampoProduto) -> Unit,
    onHistorico: () -> Unit,
    onVoltar: () -> Unit,
    onEntrar: () -> Unit,
) {
    val vm: CorrecaoEstoqueViewModel = viewModel { CorrecaoEstoqueViewModel(dep) }

    // Código lido pela câmera volta para o campo que pediu a leitura.
    LaunchedEffect(codigoLidoVendido) {
        if (codigoLidoVendido != null) {
            vm.buscar(CampoProduto.VENDIDO, codigoLidoVendido, porCodigoDeBarras = true)
            onConsumirCodigoLido(CampoProduto.VENDIDO)
        }
    }
    LaunchedEffect(codigoLidoRetirado) {
        if (codigoLidoRetirado != null) {
            vm.buscar(CampoProduto.RETIRADO, codigoLidoRetirado, porCodigoDeBarras = true)
            onConsumirCodigoLido(CampoProduto.RETIRADO)
        }
    }

    if (vm.sessaoExpirada) {
        Scaffold { padding ->
            TelaMensagem(
                "Sessão expirada",
                "Entre novamente para continuar.",
                Modifier.padding(padding),
                acaoPrincipal = "Entrar novamente" to onEntrar,
            )
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Correção de estoque") },
                navigationIcon = {
                    IconButton(onClick = onVoltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
                actions = {
                    TextButton(onClick = onHistorico, colors = coresBotaoBarra()) { Text("Histórico") }
                },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Use quando o caixa registrou um produto no lugar de outro. O app lança dois ajustes no Varejo Fácil: " +
                    "devolve ao estoque o produto do cupom e retira o produto que o cliente levou.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            CampoProdutoCard(
                titulo = "1. Produto registrado no cupom",
                efeito = "Volta ao estoque (+)",
                estado = vm.vendido,
                travado = vm.travado,
                onBuscar = { vm.buscar(CampoProduto.VENDIDO, it, porCodigoDeBarras = false) },
                onLer = { onLerCodigo(CampoProduto.VENDIDO) },
                onEscolher = { vm.selecionar(CampoProduto.VENDIDO, it) },
                onLimpar = { vm.limpar(CampoProduto.VENDIDO) },
            )
            CampoProdutoCard(
                titulo = "2. Produto que o cliente levou",
                efeito = "Sai do estoque (−)",
                estado = vm.retirado,
                travado = vm.travado,
                onBuscar = { vm.buscar(CampoProduto.RETIRADO, it, porCodigoDeBarras = false) },
                onLer = { onLerCodigo(CampoProduto.RETIRADO) },
                onEscolher = { vm.selecionar(CampoProduto.RETIRADO, it) },
                onLimpar = { vm.limpar(CampoProduto.RETIRADO) },
            )

            OutlinedTextField(
                value = vm.quantidade,
                onValueChange = { novo -> if (!vm.travado) vm.quantidade = novo.filter { it.isDigit() || it == ',' || it == '.' } },
                label = { Text("Quantidade substituída") },
                singleLine = true,
                enabled = !vm.travado,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )

            ResumoConfiguracao(vm, onAlterar = { vm.abrirConfiguracao() })

            vm.validacao?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            val revisao = vm.revisao
            if (revisao == null) {
                Button(
                    onClick = { vm.revisar() },
                    enabled = vm.vendido.produto != null && vm.retirado.produto != null,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Revisar correção") }
            } else {
                Revisao(revisao, vm)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (vm.mostrandoConfig) DialogoConfiguracao(vm)
}

@Composable
private fun CampoProdutoCard(
    titulo: String,
    efeito: String,
    estado: CorrecaoEstoqueViewModel.EstadoCampo,
    travado: Boolean,
    onBuscar: (String) -> Unit,
    onLer: () -> Unit,
    onEscolher: (Long) -> Unit,
    onLimpar: () -> Unit,
) {
    var texto by remember { mutableStateOf("") }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(efeito, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            val produto = estado.produto
            if (produto != null) {
                Text(produto.descricao, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "Cód. ${produto.id}  ·  Estoque atual: ${Formato.quantidade(produto.saldo)} ${produto.unidade.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!travado) {
                    TextButton(onClick = {
                        texto = ""
                        onLimpar()
                    }) { Text("Trocar produto") }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = texto,
                        onValueChange = { novo -> texto = novo.filter { !it.isWhitespace() } },
                        placeholder = { Text("Código ou código de barras") },
                        singleLine = true,
                        enabled = !travado && !estado.buscando,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { if (texto.isNotBlank()) onBuscar(texto) }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { onBuscar(texto) }, enabled = texto.isNotBlank() && !estado.buscando) { Text("Buscar") }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = onLer, enabled = !travado && !estado.buscando, modifier = Modifier.fillMaxWidth()) {
                    Text("Ler código de barras")
                }
                if (estado.buscando) {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
                estado.erro?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (estado.opcoes.isNotEmpty()) {
                    Text("Este código está em mais de um produto. Escolha:", style = MaterialTheme.typography.bodySmall)
                    estado.opcoes.forEach { op ->
                        Text(
                            "${op.id} · ${op.descricao}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEscolher(op.id) }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumoConfiguracao(vm: CorrecaoEstoqueViewModel, onAlterar: () -> Unit) {
    val cfg = vm.config
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                vm.configErro != null -> "Configuração: ${vm.configErro}"
                cfg == null -> "Carregando configuração…"
                else -> "Local: ${cfg.localNome ?: cfg.localId}  ·  Funcionário: " +
                    (cfg.funcionarioId?.let { "$it ${cfg.funcionarioNome.orEmpty()}".trim() } ?: "não definido")
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (cfg != null && cfg.funcionarioId == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onAlterar, enabled = !vm.travado) { Text("Ajustes") }
    }
}

@Composable
private fun Revisao(c: EstoqueRepository.Correcao, vm: CorrecaoEstoqueViewModel) {
    val q = c.quantidade
    val resultado = vm.resultado
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Confira antes de confirmar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LinhaAjuste(
                sinal = "+${Formato.quantidade(q)}",
                titulo = "ENTRADA · ${c.config.tipoEntradaNome ?: "tipo ${c.config.tipoEntradaId}"}",
                produto = "${c.vendido.id} · ${c.vendido.descricao}",
                estoque = c.vendido.saldo?.let { "Estoque: ${Formato.quantidade(it)} → ${Formato.quantidade(it + q)}" },
            )
            LinhaAjuste(
                sinal = "−${Formato.quantidade(q)}",
                titulo = "SAÍDA · ${c.config.tipoSaidaNome ?: "tipo ${c.config.tipoSaidaId}"}",
                produto = "${c.retirado.id} · ${c.retirado.descricao}",
                estoque = c.retirado.saldo?.let { "Estoque: ${Formato.quantidade(it)} → ${Formato.quantidade(it - q)}" },
            )
            HorizontalDivider()
            Text(
                "Loja ${c.config.lojaId} · Local ${c.config.localNome ?: c.config.localId} · " +
                    "Funcionário ${c.config.funcionarioId} ${c.config.funcionarioNome.orEmpty()} · Usuário ${c.usuario}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "A API do Varejo Fácil não tem estorno de ajuste: para desfazer, faça a correção inversa.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )

            when {
                vm.executando -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Text("Gravando no Varejo Fácil…")
                }
                resultado == null -> {
                    Button(onClick = { vm.confirmar() }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Confirmar correção")
                    }
                    OutlinedButton(onClick = { vm.editar() }, modifier = Modifier.fillMaxWidth()) { Text("Voltar e editar") }
                }
                else -> ResultadoCorrecao(resultado, vm)
            }
        }
    }
}

@Composable
private fun LinhaAjuste(sinal: String, titulo: String, produto: String, estoque: String?) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            sinal,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(72.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.labelMedium)
            Text(produto, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            estoque?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ResultadoCorrecao(r: EstoqueRepository.Resultado, vm: CorrecaoEstoqueViewModel) {
    fun descreve(nome: String, e: EstoqueRepository.Etapa): String = when (e) {
        is EstoqueRepository.Etapa.Gravada ->
            "$nome: gravada" + (e.ajusteId?.let { " (ajuste nº $it)" } ?: "") + if (e.jaExistia) " — já estava gravada" else ""
        is EstoqueRepository.Etapa.Falhou -> "$nome: NÃO gravada — ${e.mensagem}"
    }
    val cor = if (r.completa) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.error
    Text(
        when {
            r.completa -> "Correção gravada no Varejo Fácil."
            r.nadaGravado -> "Nada foi gravado."
            else -> "Correção INCOMPLETA: falta concluir."
        },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = cor,
    )
    Text(descreve("Entrada", r.entrada), style = MaterialTheme.typography.bodySmall)
    Text(descreve("Saída", r.saida), style = MaterialTheme.typography.bodySmall)
    val incerta = listOf(r.entrada, r.saida).any { it is EstoqueRepository.Etapa.Falhou && it.incerta }
    if (incerta) {
        Text(
            "Pode ter gravado mesmo sem resposta. Tentar de novo é seguro: o app confere antes e não lança em dobro.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (r.completa) {
        Button(onClick = { vm.novaCorrecao() }, modifier = Modifier.fillMaxWidth()) { Text("Nova correção") }
    } else {
        Button(onClick = { vm.confirmar() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (r.nadaGravado) "Tentar novamente" else "Concluir correção")
        }
        if (r.nadaGravado) {
            OutlinedButton(onClick = { vm.editar() }, modifier = Modifier.fillMaxWidth()) { Text("Voltar e editar") }
        }
    }
}

@Composable
private fun DialogoConfiguracao(vm: CorrecaoEstoqueViewModel) {
    val atual = vm.config
    var localId by remember { mutableLongStateOf(atual?.localId ?: 1L) }
    var entradaId by remember { mutableLongStateOf(atual?.tipoEntradaId ?: 1L) }
    var saidaId by remember { mutableLongStateOf(atual?.tipoSaidaId ?: 2L) }
    var funcionario by remember { mutableStateOf(atual?.funcionarioId?.toString().orEmpty()) }

    AlertDialog(
        onDismissRequest = { vm.mostrandoConfig = false },
        title = { Text("Ajustes da correção") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (vm.carregandoOpcoesConfig) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
                OutlinedTextField(
                    value = funcionario,
                    onValueChange = { novo -> funcionario = novo.filter { it.isDigit() } },
                    label = { Text("Código do funcionário responsável") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Local de estoque", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                vm.locais.forEach { l -> Opcao("${l.id} · ${l.descricao.orEmpty()}", localId == l.id) { localId = l.id } }
                Text("Tipo de ajuste da ENTRADA (+)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                vm.tipos.forEach { t -> Opcao("${t.id} · ${t.descricao.orEmpty()}", entradaId == t.id) { entradaId = t.id } }
                Text("Tipo de ajuste da SAÍDA (−)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                vm.tipos.forEach { t -> Opcao("${t.id} · ${t.descricao.orEmpty()}", saidaId == t.id) { saidaId = t.id } }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.salvarConfiguracao(localId, entradaId, saidaId, funcionario.toLongOrNull())
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = { vm.mostrandoConfig = false }) { Text("Cancelar") } },
    )
}

@Composable
private fun Opcao(texto: String, selecionada: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        RadioButton(selected = selecionada, onClick = onClick)
        Text(texto, style = MaterialTheme.typography.bodyMedium)
    }
}
