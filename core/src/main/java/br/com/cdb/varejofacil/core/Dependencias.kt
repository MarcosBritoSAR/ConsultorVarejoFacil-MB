package br.com.cdb.varejofacil.core

import android.app.Application
import br.com.cdb.varejofacil.core.data.EstoqueRepository
import br.com.cdb.varejofacil.core.data.OfertaRepository
import br.com.cdb.varejofacil.core.data.ProdutoRepository
import br.com.cdb.varejofacil.core.data.SessaoStore
import br.com.cdb.varejofacil.core.data.VarejoApi

/**
 * Integração com o Varejo Fácil, montada uma única vez por app
 * (cada app cria a sua no Application). Compartilhada por todos os apps.
 */
class Dependencias(app: Application) {
    val sessao = SessaoStore(app)
    val api = VarejoApi(sessao)
    val produtos = ProdutoRepository(api, sessao)
    val estoque = EstoqueRepository(api, sessao, produtos)
    val ofertas = OfertaRepository(api, sessao, produtos)
}
