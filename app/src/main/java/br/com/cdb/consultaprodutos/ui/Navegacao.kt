package br.com.cdb.consultaprodutos.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import br.com.cdb.consultaprodutos.Dependencias

private object Rotas {
    const val LOGIN = "login"
    const val INICIO = "inicio"
    const val LEITOR = "leitor"
    const val RESULTADOS = "resultados/{termo}"
    const val RESOLVER = "resolver/{tipo}/{valor}"
    const val PRODUTO = "produto/{id}"
    const val CORRECAO = "correcao"
    const val OFERTA = "oferta/{id}"
    const val PRECO = "preco/{id}"
    const val RECARREGAR_FICHA = "recarregar_ficha"
    const val HISTORICO_CORRECOES = "correcao/historico"
    const val LEITOR_RETORNO = "leitor-retorno/{campo}"

    fun resultados(termo: String) = "resultados/${Uri.encode(termo)}"
    fun resolver(tipo: String, valor: String) = "resolver/$tipo/${Uri.encode(valor)}"
    fun produto(id: Long) = "produto/$id"
    fun oferta(id: Long) = "oferta/$id"
    fun preco(id: Long) = "preco/$id"
    fun leitorRetorno(campo: CampoProduto) = "leitor-retorno/${campo.name}"
    fun chaveLido(campo: String) = "lido_$campo"
}

@Composable
fun Navegacao(dep: Dependencias) {
    val nav = rememberNavController()
    val inicial = remember { if (dep.sessao.temSessao) Rotas.INICIO else Rotas.LOGIN }

    fun irParaLogin(nav: NavHostController) {
        nav.navigate(Rotas.LOGIN) { popUpTo(nav.graph.id) { inclusive = true } }
    }
    val entrarNovamente: () -> Unit = { irParaLogin(nav) }
    val voltar: () -> Unit = { nav.popBackStack() }

    NavHost(navController = nav, startDestination = inicial) {

        composable(Rotas.LOGIN) {
            LoginScreen(dep, onEntrou = {
                nav.navigate(Rotas.INICIO) { popUpTo(nav.graph.id) { inclusive = true } }
            })
        }

        composable(Rotas.INICIO) {
            InicioScreen(
                usuario = dep.sessao.usuario,
                lojaId = dep.sessao.lojaId,
                onPesquisarDescricao = { nav.navigate(Rotas.resultados(it)) },
                onPesquisarCodigo = { nav.navigate(Rotas.resolver(TipoCodigo.DIGITADO, it)) },
                onLerCodigoBarras = { nav.navigate(Rotas.LEITOR) },
                onCorrecaoEstoque = { nav.navigate(Rotas.CORRECAO) },
                onSair = {
                    dep.sessao.sair()
                    irParaLogin(nav)
                },
            )
        }

        composable(Rotas.LEITOR) {
            ScannerScreen(
                onCodigo = { codigo ->
                    // Troca o leitor pela busca: "voltar" da ficha leva ao início.
                    nav.popBackStack()
                    nav.navigate(Rotas.resolver(TipoCodigo.BARRAS, codigo))
                },
                onVoltar = voltar,
            )
        }

        composable(
            Rotas.RESULTADOS,
            arguments = listOf(navArgument("termo") { type = NavType.StringType }),
        ) { entrada ->
            ResultadosScreen(
                dep = dep,
                termo = entrada.arguments?.getString("termo").orEmpty(),
                onProduto = { nav.navigate(Rotas.produto(it)) },
                onVoltar = voltar,
                onEntrar = entrarNovamente,
            )
        }

        composable(
            Rotas.RESOLVER,
            arguments = listOf(
                navArgument("tipo") { type = NavType.StringType },
                navArgument("valor") { type = NavType.StringType },
            ),
        ) { entrada ->
            ResolverScreen(
                dep = dep,
                tipo = entrada.arguments?.getString("tipo").orEmpty(),
                valor = entrada.arguments?.getString("valor").orEmpty(),
                onProdutoUnico = { id ->
                    // Código com um único produto: abre a ficha no lugar da tela de busca.
                    nav.popBackStack()
                    nav.navigate(Rotas.produto(id))
                },
                onProduto = { nav.navigate(Rotas.produto(it)) },
                onLerNovamente = {
                    nav.popBackStack()
                    nav.navigate(Rotas.LEITOR)
                },
                onVoltar = voltar,
                onEntrar = entrarNovamente,
            )
        }

        composable(Rotas.CORRECAO) { entrada ->
            val handle = entrada.savedStateHandle
            val lidoVendido by handle.getStateFlow<String?>(Rotas.chaveLido(CampoProduto.VENDIDO.name), null).collectAsState()
            val lidoRetirado by handle.getStateFlow<String?>(Rotas.chaveLido(CampoProduto.RETIRADO.name), null).collectAsState()
            CorrecaoEstoqueScreen(
                dep = dep,
                codigoLidoVendido = lidoVendido,
                codigoLidoRetirado = lidoRetirado,
                onConsumirCodigoLido = { campo -> handle.set<String?>(Rotas.chaveLido(campo.name), null) },
                onLerCodigo = { campo -> nav.navigate(Rotas.leitorRetorno(campo)) },
                onHistorico = { nav.navigate(Rotas.HISTORICO_CORRECOES) },
                onVoltar = voltar,
                onEntrar = entrarNovamente,
            )
        }

        composable(Rotas.HISTORICO_CORRECOES) {
            HistoricoCorrecoesScreen(dep, onVoltar = voltar, onEntrar = entrarNovamente)
        }

        // Leitor que devolve o código para a tela que pediu (não abre a ficha).
        composable(
            Rotas.LEITOR_RETORNO,
            arguments = listOf(navArgument("campo") { type = NavType.StringType }),
        ) { entrada ->
            val campo = entrada.arguments?.getString("campo").orEmpty()
            ScannerScreen(
                onCodigo = { codigo ->
                    nav.previousBackStackEntry?.savedStateHandle?.set(Rotas.chaveLido(campo), codigo)
                    nav.popBackStack()
                },
                onVoltar = voltar,
            )
        }

        composable(
            Rotas.PRODUTO,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entrada ->
            val id = entrada.arguments?.getLong("id") ?: 0L
            val handle = entrada.savedStateHandle
            val recarregar by handle.getStateFlow(Rotas.RECARREGAR_FICHA, false).collectAsState()
            ProdutoScreen(
                dep = dep,
                produtoId = id,
                onVoltar = voltar,
                onEntrar = entrarNovamente,
                onAdicionarOferta = { nav.navigate(Rotas.oferta(id)) },
                onAlterarPreco = { nav.navigate(Rotas.preco(id)) },
                recarregar = recarregar,
                onRecarregado = { handle[Rotas.RECARREGAR_FICHA] = false },
            )
        }

        composable(
            Rotas.PRECO,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entrada ->
            AlterarPrecoScreen(
                dep = dep,
                produtoId = entrada.arguments?.getLong("id") ?: 0L,
                onVoltar = voltar,
                onConcluido = {
                    // Preço mudou: a ficha recarrega ao voltar.
                    nav.previousBackStackEntry?.savedStateHandle?.set(Rotas.RECARREGAR_FICHA, true)
                    nav.popBackStack()
                },
                onEntrar = entrarNovamente,
            )
        }

        composable(
            Rotas.OFERTA,
            arguments = listOf(navArgument("id") { type = NavType.LongType }),
        ) { entrada ->
            OfertaScreen(
                dep = dep,
                produtoId = entrada.arguments?.getLong("id") ?: 0L,
                onVoltar = voltar,
                onEntrar = entrarNovamente,
            )
        }
    }
}
