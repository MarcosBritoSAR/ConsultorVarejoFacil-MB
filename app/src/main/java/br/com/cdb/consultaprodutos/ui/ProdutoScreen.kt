package br.com.cdb.consultaprodutos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.Compra
import br.com.cdb.consultaprodutos.data.EstoqueInfo
import br.com.cdb.consultaprodutos.data.FichaProduto
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProdutoScreen(
    dep: Dependencias,
    produtoId: Long,
    onVoltar: () -> Unit,
    onEntrar: () -> Unit,
    onAdicionarOferta: () -> Unit,
    onAlterarPreco: () -> Unit,
    /** true quando outra tela (ex.: alteração de preço) pediu para recarregar a ficha. */
    recarregar: Boolean = false,
    onRecarregado: () -> Unit = {},
) {
    var tentativa by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(recarregar) {
        if (recarregar) {
            tentativa++
            onRecarregado()
        }
    }
    val estado by produceState<Carga<FichaProduto>>(Carga.Carregando, produtoId, tentativa) {
        value = Carga.Carregando
        value = carregar { dep.produtos.ficha(produtoId) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("Ficha do produto") },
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
            Carga.Carregando -> TelaCarregando("Carregando informações do produto…", modificador)
            is Carga.Erro -> TelaErro(atual, onTentarNovamente = { tentativa++ }, onEntrar = onEntrar, modifier = modificador)
            is Carga.Pronto -> Ficha(dep, atual.dado, onEntrar, onAdicionarOferta, onAlterarPreco, modificador)
        }
    }
}

/** Histórico de compras carregado em páginas, separado da ficha (que abre antes). */
private class EstadoCompras {
    var compras by mutableStateOf<List<Compra>>(emptyList())
    var proximo by mutableStateOf<Int?>(0)
    var carregando by mutableStateOf(false)
    var erro by mutableStateOf<Carga.Erro?>(null)
    var carregouPrimeira by mutableStateOf(false)
}

@Composable
private fun Ficha(
    dep: Dependencias,
    ficha: FichaProduto,
    onEntrar: () -> Unit,
    onAdicionarOferta: () -> Unit,
    onAlterarPreco: () -> Unit,
    modifier: Modifier,
) {
    val p = ficha.produto
    val lojaId = dep.sessao.lojaId
    val historico = remember(p.id) { EstadoCompras() }
    val escopo = rememberCoroutineScope()

    fun carregarCompras() {
        val inicio = historico.proximo ?: return
        if (historico.carregando) return
        historico.carregando = true
        historico.erro = null
        escopo.launch {
            when (val r = carregar { dep.produtos.compras(p.id, inicio) }) {
                is Carga.Pronto -> {
                    historico.compras = historico.compras + r.dado.compras
                    historico.proximo = r.dado.proximoInicio
                }
                is Carga.Erro -> historico.erro = r
                Carga.Carregando -> Unit
            }
            historico.carregouPrimeira = true
            historico.carregando = false
        }
    }
    LaunchedEffect(p.id) { carregarCompras() }

    val ultima = historico.compras.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cabeçalho
        Text(p.descricao ?: "(sem descrição)", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Cód. ${p.codigoInterno?.takeIf { it.isNotBlank() } ?: p.id}  ·  Loja $lojaId",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Destaques: preço de venda e estoque lado a lado
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            Destaque(
                titulo = "Preço de venda",
                valor = Formato.moeda(ficha.preco?.precoVenda1),
                rodape = ficha.precoErro ?: "Reajuste: ${Formato.data(ficha.preco?.dataUltimoReajustePreco1)}",
                fundo = Azul,
                texto = Branco,
                modifier = Modifier.weight(1f),
            )
            CartaoEstoque(ficha.estoque, ficha.estoqueErro, p.unidadeDeVenda, Modifier.weight(1f))
        }

        // Estoque por local: só aparece quando há saldo fora do Estoque Geral.
        ficha.estoque?.takeIf { !it.somenteNoGeral }?.let { EstoquePorLocal(it, p.unidadeDeVenda) }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = onAlterarPreco,
                enabled = ficha.preco != null,
                modifier = Modifier.weight(1f).height(48.dp),
            ) { Text("Alterar preço", fontWeight = FontWeight.Bold) }
            Button(
                onClick = onAdicionarOferta,
                colors = coresBotaoDestaque(),
                modifier = Modifier.weight(1f).height(48.dp),
            ) { Text("Adicionar oferta", fontWeight = FontWeight.Bold) }
        }

        // 4.1 Informações gerais
        Secao("Informações gerais") {
            Linha("Descrição", p.descricao ?: "—")
            Linha("Código", p.codigoInterno?.takeIf { it.isNotBlank() } ?: p.id.toString())
            Linha(
                "Código auxiliar",
                ficha.codigosAuxiliares.mapNotNull { it.id }.joinToString("\n").ifBlank { "—" },
            )
            Linha("Seção", ficha.secao ?: p.secaoId?.toString() ?: "—")
            Linha("Grupo", ficha.grupo ?: p.grupoId?.toString() ?: "—")
            Linha("Subgrupo", ficha.subgrupo ?: p.subgrupoId?.toString() ?: "—")
            Linha("Unidade de venda", p.unidadeDeVenda ?: "—")
        }

        // 4.2 Informações comerciais
        Secao("Informações comerciais") {
            Linha("Preço de venda (varejo)", Formato.moeda(ficha.preco?.precoVenda1))
            ficha.preco?.precoOferta1?.takeIf { it > 0 }?.let { Linha("Em oferta", Formato.moeda(it)) }
            val atacado = ficha.preco?.precoVenda2
            val minimo = ficha.preco?.quantidadeMinimaPreco2
            if (atacado != null && atacado > 0 && minimo != null && minimo > 0 && atacado < (ficha.preco?.precoVenda1 ?: Double.MAX_VALUE)) {
                Linha("Atacado (a partir de ${Formato.quantidade(minimo)})", Formato.moeda(atacado))
            }
            Linha(
                "Último preço de compra",
                when {
                    ultima?.custoUnitario != null ->
                        "${Formato.moeda(ultima.custoUnitario)} / ${ultima.unidade ?: "un"}\n${Formato.data(ultima.dataEntrada)}"
                    !historico.carregouPrimeira -> "Carregando…"
                    else -> "Sem compras registradas"
                },
            )
            Linha("Custo de reposição", Formato.moeda(ficha.custo?.custoReposicao))
            Linha("Custo médio", Formato.moeda(ficha.custo?.custoMedio))
        }

        // 4.4 Histórico de compras e fornecedores
        Secao("Histórico de compras") {
            historico.compras.forEachIndexed { i, compra ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                ItemCompra(
                    compra = compra,
                    anterior = historico.compras.getOrNull(i + 1),
                    maisRecente = i == 0,
                )
            }

            val erro = historico.erro
            when {
                historico.carregando -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
                erro != null -> {
                    Text(erro.mensagem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    if (erro.sessaoExpirada) {
                        TextButton(onClick = onEntrar) { Text("Entrar novamente") }
                    } else {
                        TextButton(onClick = { carregarCompras() }) { Text("Tentar novamente") }
                    }
                }
                historico.carregouPrimeira && historico.compras.isEmpty() && historico.proximo == null -> Text(
                    "Nenhuma compra registrada para este produto nesta loja.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                historico.proximo != null && historico.carregouPrimeira -> {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { carregarCompras() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ver compras anteriores")
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ItemCompra(compra: Compra, anterior: Compra?, maisRecente: Boolean) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        if (maisRecente) {
            Text(
                "ÚLTIMA COMPRA",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Amarelo, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Spacer(Modifier.height(4.dp))
        }
        Text(compra.fornecedor, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "NF ${compra.numeroNota ?: "—"}${compra.serie?.let { "-$it" } ?: ""}  ·  Entrada ${Formato.data(compra.dataEntrada)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val unidade = compra.unidade ?: "un"
            val quantidade = if (compra.itensPorEmbalagem != null && compra.itensPorEmbalagem > 1) {
                "${Formato.quantidade(compra.embalagens)} emb. × ${Formato.quantidade(compra.itensPorEmbalagem)} = " +
                    "${Formato.quantidade(compra.quantidadeTotal)} $unidade"
            } else {
                "${Formato.quantidade(compra.quantidadeTotal)} $unidade"
            }
            Text(quantidade, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(Formato.moeda(compra.valorPago), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val detalhes = buildString {
                append("${Formato.moeda(compra.custoUnitario)} por ${compra.unidade ?: "un"}")
                if (compra.valorEmbalagem != null && (compra.itensPorEmbalagem ?: 1.0) > 1) {
                    append("  ·  ${Formato.moeda(compra.valorEmbalagem)} a emb.")
                }
            }
            Text(
                detalhes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Variacao(compra.custoUnitario, anterior?.custoUnitario)
        }
    }
}

/** Evolução do custo unitário em relação à compra anterior. */
@Composable
private fun Variacao(atual: Double?, anterior: Double?) {
    if (atual == null || anterior == null || anterior <= 0) return
    val pct = (atual - anterior) / anterior * 100
    val (texto, cor) = when {
        abs(pct) < 0.05 -> "= igual" to MaterialTheme.colorScheme.onSurfaceVariant
        pct > 0 -> "▲ ${Formato.quantidade(pct.arredondar())}%" to MaterialTheme.colorScheme.error
        else -> "▼ ${Formato.quantidade(abs(pct).arredondar())}%" to MaterialTheme.colorScheme.primary
    }
    Text(texto, color = cor, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
}

private fun Double.arredondar(): Double = Math.round(this * 10) / 10.0

/** Saldo real de cada local de estoque do Varejo Fácil (só os que têm quantidade). */
@Composable
private fun EstoquePorLocal(estoque: EstoqueInfo, unidade: String?) {
    val un = unidade?.let { " $it" } ?: ""
    Secao("Estoque por local") {
        estoque.porLocal.forEach { local ->
            Linha(
                local.nome + if (local.terceiros) " (terceiros)" else "",
                Formato.quantidade(local.saldo) + un,
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("Total", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(Formato.quantidade(estoque.saldo) + un, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        }
        val terceiros = estoque.porLocal.filter { it.terceiros }.sumOf { it.saldo }
        if (terceiros != 0.0) {
            Text(
                "O total inclui ${Formato.quantidade(terceiros)}$un em locais de terceiros.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CartaoEstoque(estoque: EstoqueInfo?, erro: String?, unidade: String?, modifier: Modifier) {
    val cores = MaterialTheme.colorScheme
    if (estoque == null) {
        Destaque("Estoque atual", "—", erro ?: "Sem informação", cores.surfaceVariant, cores.onSurfaceVariant, modifier)
        return
    }
    val abaixoDoMinimo = estoque.minimo != null && estoque.minimo > 0 && estoque.saldo < estoque.minimo
    val (fundo, texto) = when {
        estoque.saldo <= 0 -> cores.errorContainer to cores.onErrorContainer
        abaixoDoMinimo -> cores.tertiaryContainer to cores.onTertiaryContainer
        else -> cores.secondaryContainer to cores.onSecondaryContainer
    }
    val rodape = buildString {
        when {
            estoque.saldo <= 0 -> append("Sem estoque")
            abaixoDoMinimo -> append("Abaixo do mínimo")
            estoque.atualizadoEm != null -> append("Atualizado: ${Formato.data(estoque.atualizadoEm)}")
            else -> append("Saldo da loja")
        }
        if (estoque.minimo != null && estoque.minimo > 0) append("\nMín. ${Formato.quantidade(estoque.minimo)}")
        if (estoque.maximo != null && estoque.maximo > 0) append(" · Máx. ${Formato.quantidade(estoque.maximo)}")
    }
    Destaque(
        titulo = "Estoque atual",
        valor = Formato.quantidade(estoque.saldo) + (unidade?.let { " $it" } ?: ""),
        rodape = rodape,
        fundo = fundo,
        texto = texto,
        modifier = modifier,
    )
}

@Composable
private fun Destaque(titulo: String, valor: String, rodape: String, fundo: Color, texto: Color, modifier: Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = fundo, contentColor = texto)) {
        Column(Modifier.padding(14.dp)) {
            Text(titulo, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(valor, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(rodape, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Secao(titulo: String, conteudo: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            conteudo()
        }
    }
}

@Composable
private fun Linha(rotulo: String, valor: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(
            rotulo,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            valor,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.3f),
        )
    }
}
