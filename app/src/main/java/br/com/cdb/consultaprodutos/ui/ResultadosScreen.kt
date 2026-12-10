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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.ProdutoRepository
import br.com.cdb.consultaprodutos.data.ProdutoResumo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResultadosScreen(
    dep: Dependencias,
    termo: String,
    onProduto: (Long) -> Unit,
    onVoltar: () -> Unit,
    onEntrar: () -> Unit,
) {
    var tentativa by rememberSaveable { mutableIntStateOf(0) }
    val estado by produceState<Carga<List<ProdutoResumo>>>(Carga.Carregando, termo, tentativa) {
        value = Carga.Carregando
        value = carregar { dep.produtos.pesquisarDescricao(termo) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = coresBarraTopo(),
                title = { Text("“$termo”", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onVoltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar") }
                },
            )
        },
    ) { padding ->
        val modificador = Modifier.padding(padding)
        when (val atual = estado) {
            Carga.Carregando -> TelaCarregando("Pesquisando produtos…", modificador)
            is Carga.Erro -> TelaErro(atual, onTentarNovamente = { tentativa++ }, onEntrar = onEntrar, modifier = modificador)
            is Carga.Pronto -> {
                val lista = atual.dado
                if (lista.isEmpty()) {
                    TelaMensagem(
                        "Nenhum produto encontrado",
                        "Não há produtos com “$termo” na descrição. Tente outra palavra ou só parte dela.",
                        modificador,
                        acaoPrincipal = "Nova pesquisa" to onVoltar,
                    )
                } else {
                    val cabecalho = if (lista.size >= ProdutoRepository.LIMITE_PESQUISA) {
                        "Mostrando os ${lista.size} primeiros. Refine a pesquisa para achar mais rápido."
                    } else {
                        "${lista.size} produto(s) encontrado(s)"
                    }
                    ListaProdutos(lista, cabecalho, onProduto, modificador)
                }
            }
        }
    }
}
