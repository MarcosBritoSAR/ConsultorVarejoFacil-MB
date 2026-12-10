package br.com.cdb.consultaprodutos.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.Resolucao

/** Tipo de busca por código vindo da navegação. */
object TipoCodigo {
    const val DIGITADO = "codigo"
    const val BARRAS = "barras"
}

/**
 * Localiza o produto pelo código (digitado ou lido pela câmera).
 * Um único produto: abre a ficha direto, sem lista intermediária.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolverScreen(
    dep: Dependencias,
    tipo: String,
    valor: String,
    onProdutoUnico: (Long) -> Unit,
    onProduto: (Long) -> Unit,
    onLerNovamente: () -> Unit,
    onVoltar: () -> Unit,
    onEntrar: () -> Unit,
) {
    var tentativa by rememberSaveable { mutableIntStateOf(0) }
    val estado by produceState<Carga<Resolucao>>(Carga.Carregando, tipo, valor, tentativa) {
        value = Carga.Carregando
        value = carregar {
            if (tipo == TipoCodigo.BARRAS) dep.produtos.buscarPorCodigoBarras(valor) else dep.produtos.buscarPorCodigo(valor)
        }
    }
    val abrirUnico by rememberUpdatedState(onProdutoUnico)
    val atualEstado = estado
    if (atualEstado is Carga.Pronto && atualEstado.dado is Resolucao.Unico) {
        val id = (atualEstado.dado as Resolucao.Unico).produtoId
        LaunchedEffect(id) { abrirUnico(id) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text(if (tipo == TipoCodigo.BARRAS) "Código de barras $valor" else "Código $valor") },
                navigationIcon = {
                    IconButton(onClick = onVoltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
            )
        },
    ) { padding ->
        val modificador = Modifier.padding(padding)
        when (val atual = estado) {
            Carga.Carregando -> TelaCarregando("Localizando o produto…", modificador)
            is Carga.Erro -> TelaErro(atual, onTentarNovamente = { tentativa++ }, onEntrar = onEntrar, modifier = modificador)
            is Carga.Pronto -> when (val r = atual.dado) {
                is Resolucao.Unico -> TelaCarregando("Abrindo o produto…", modificador)
                is Resolucao.Varios -> ListaProdutos(
                    r.produtos,
                    "Este código está em ${r.produtos.size} produtos. Escolha um:",
                    onProduto,
                    modificador,
                )
                is Resolucao.NaoEncontrado -> TelaMensagem(
                    "Produto não encontrado",
                    r.mensagem,
                    modificador,
                    acaoPrincipal = if (tipo == TipoCodigo.BARRAS) ("Ler outro código" to onLerNovamente) else ("Voltar" to onVoltar),
                    acaoSecundaria = if (tipo == TipoCodigo.BARRAS) ("Voltar ao início" to onVoltar) else null,
                )
            }
        }
    }
}
