package br.com.cdb.consultaprodutos

import android.app.Application
import br.com.cdb.consultaprodutos.data.EstoqueRepository
import br.com.cdb.consultaprodutos.data.OfertaRepository
import br.com.cdb.consultaprodutos.data.PrecoRepository
import br.com.cdb.consultaprodutos.data.ProdutoRepository
import br.com.cdb.consultaprodutos.data.SessaoStore
import br.com.cdb.consultaprodutos.data.VarejoApi

/** Monta as dependências do app uma única vez. */
class ConsultaApp : Application() {
    val dependencias: Dependencias by lazy { Dependencias(this) }
}

class Dependencias(app: Application) {
    val sessao = SessaoStore(app)
    val api = VarejoApi(sessao)
    val produtos = ProdutoRepository(api, sessao)
    val estoque = EstoqueRepository(api, sessao, produtos)
    val ofertas = OfertaRepository(api, sessao, produtos)
    val precos = PrecoRepository(api, sessao, produtos)
}
