package br.com.cdb.novoapp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import br.com.cdb.varejofacil.core.Dependencias
import br.com.cdb.varejofacil.core.ui.LoginScreen

private object Rotas {
    const val LOGIN = "login"
    const val INICIO = "inicio"
}

@Composable
fun Navegacao(dep: Dependencias) {
    val nav = rememberNavController()
    val inicial = remember { if (dep.sessao.temSessao) Rotas.INICIO else Rotas.LOGIN }

    NavHost(navController = nav, startDestination = inicial) {
        composable(Rotas.LOGIN) {
            LoginScreen(dep, titulo = "Novo App Varejo", onEntrou = {
                nav.navigate(Rotas.INICIO) { popUpTo(nav.graph.id) { inclusive = true } }
            })
        }
        composable(Rotas.INICIO) {
            InicioScreen(
                usuario = dep.sessao.usuario,
                lojaId = dep.sessao.lojaId,
                onSair = {
                    dep.sessao.sair()
                    nav.navigate(Rotas.LOGIN) { popUpTo(nav.graph.id) { inclusive = true } }
                },
            )
        }
    }
}
