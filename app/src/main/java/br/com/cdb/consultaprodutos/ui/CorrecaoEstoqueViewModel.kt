package br.com.cdb.consultaprodutos.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.cdb.consultaprodutos.Dependencias
import br.com.cdb.consultaprodutos.data.EstoqueRepository
import br.com.cdb.consultaprodutos.data.LocalEstoque
import br.com.cdb.consultaprodutos.data.ProdutoResumo
import br.com.cdb.consultaprodutos.data.Resolucao
import br.com.cdb.consultaprodutos.data.TipoAjusteEstoque
import kotlinx.coroutines.launch

enum class CampoProduto { VENDIDO, RETIRADO }

/** Estado da tela de correção. Fica vivo ao abrir a câmera e voltar. */
class CorrecaoEstoqueViewModel(private val dep: Dependencias) : ViewModel() {

    class EstadoCampo {
        var codigo by mutableStateOf("")
        var buscando by mutableStateOf(false)
        var produto by mutableStateOf<EstoqueRepository.ProdutoSelecionado?>(null)
        var opcoes by mutableStateOf<List<ProdutoResumo>>(emptyList())
        var erro by mutableStateOf<String?>(null)
    }

    val vendido = EstadoCampo()
    val retirado = EstadoCampo()
    var quantidade by mutableStateOf("1")

    var config by mutableStateOf<EstoqueRepository.Configuracao?>(null)
    var configErro by mutableStateOf<String?>(null)

    var validacao by mutableStateOf<String?>(null)
    var revisao by mutableStateOf<EstoqueRepository.Correcao?>(null)
    var executando by mutableStateOf(false)
    var resultado by mutableStateOf<EstoqueRepository.Resultado?>(null)
    var sessaoExpirada by mutableStateOf(false)

    // Configuração (diálogo)
    var mostrandoConfig by mutableStateOf(false)
    var locais by mutableStateOf<List<LocalEstoque>>(emptyList())
    var tipos by mutableStateOf<List<TipoAjusteEstoque>>(emptyList())
    var carregandoOpcoesConfig by mutableStateOf(false)

    /** Campos travados enquanto há uma correção em revisão ou já enviada. */
    val travado: Boolean get() = revisao != null

    init {
        carregarConfiguracao()
    }

    fun campo(c: CampoProduto) = if (c == CampoProduto.VENDIDO) vendido else retirado

    fun carregarConfiguracao() {
        configErro = null
        viewModelScope.launch {
            when (val r = carregar { dep.estoque.configuracao() }) {
                is Carga.Pronto -> config = r.dado
                is Carga.Erro -> {
                    configErro = r.mensagem
                    if (r.sessaoExpirada) sessaoExpirada = true
                }
                Carga.Carregando -> Unit
            }
        }
    }

    fun buscar(c: CampoProduto, codigo: String, porCodigoDeBarras: Boolean) {
        if (travado) return
        val e = campo(c)
        val limpo = codigo.trim()
        if (limpo.isEmpty()) return
        e.codigo = limpo
        e.erro = null
        e.produto = null
        e.opcoes = emptyList()
        e.buscando = true
        validacao = null
        viewModelScope.launch {
            val r = carregar {
                if (porCodigoDeBarras) dep.produtos.buscarPorCodigoBarras(limpo) else dep.produtos.buscarPorCodigo(limpo)
            }
            when (r) {
                is Carga.Pronto -> when (val res = r.dado) {
                    is Resolucao.Unico -> {
                        selecionar(c, res.produtoId)
                        return@launch
                    }
                    is Resolucao.Varios -> e.opcoes = res.produtos
                    is Resolucao.NaoEncontrado -> e.erro = res.mensagem
                }
                is Carga.Erro -> {
                    e.erro = r.mensagem
                    if (r.sessaoExpirada) sessaoExpirada = true
                }
                Carga.Carregando -> Unit
            }
            e.buscando = false
        }
    }

    fun selecionar(c: CampoProduto, produtoId: Long) {
        if (travado) return
        val e = campo(c)
        e.buscando = true
        e.erro = null
        viewModelScope.launch {
            when (val r = carregar { dep.estoque.carregarProduto(produtoId) }) {
                is Carga.Pronto -> {
                    e.produto = r.dado
                    e.opcoes = emptyList()
                }
                is Carga.Erro -> {
                    e.erro = r.mensagem
                    if (r.sessaoExpirada) sessaoExpirada = true
                }
                Carga.Carregando -> Unit
            }
            e.buscando = false
        }
    }

    fun limpar(c: CampoProduto) {
        if (travado) return
        val e = campo(c)
        e.codigo = ""
        e.produto = null
        e.opcoes = emptyList()
        e.erro = null
        validacao = null
    }

    fun quantidadeNumero(): Double? = quantidade.trim().replace(",", ".").toDoubleOrNull()

    /** Valida e monta a correção para o usuário conferir. Nada é gravado aqui. */
    fun revisar() {
        val pv = vendido.produto
        val pr = retirado.produto
        val q = quantidadeNumero()
        val cfg = config
        validacao = when {
            pv == null -> "Informe o produto registrado no cupom."
            pr == null -> "Informe o produto que o cliente levou."
            pv.id == pr.id -> "Os dois campos têm o mesmo produto. Escolha produtos diferentes."
            q == null || q <= 0.0 -> "Informe uma quantidade maior que zero."
            q > 9999 -> "Quantidade muito alta. Confira o valor."
            cfg == null -> "A configuração do ajuste ainda não carregou. Tente de novo."
            cfg.funcionarioId == null -> "Defina o funcionário responsável em \"Ajustes\" antes de continuar."
            else -> null
        }
        if (validacao != null) return
        revisao = EstoqueRepository.Correcao(
            idBase = dep.estoque.novoIdBase(),
            vendido = pv!!,
            retirado = pr!!,
            quantidade = q!!,
            config = cfg!!,
            usuario = dep.sessao.usuario ?: "?",
        )
        resultado = null
    }

    /** Volta para edição; só permitido se nada foi gravado. */
    fun editar() {
        val r = resultado
        if (executando) return
        if (r != null && !r.nadaGravado) return
        revisao = null
        resultado = null
    }

    /** Grava (ou completa) a correção. Repetir é seguro: o idExterno impede duplicidade. */
    fun confirmar() {
        val c = revisao ?: return
        if (executando) return
        executando = true
        viewModelScope.launch {
            when (val r = carregar { dep.estoque.executar(c) }) {
                is Carga.Pronto -> resultado = r.dado
                is Carga.Erro -> {
                    resultado = EstoqueRepository.Resultado(
                        EstoqueRepository.Etapa.Falhou(r.mensagem, incerta = false),
                        EstoqueRepository.Etapa.Falhou("Não enviada.", incerta = false),
                    )
                    if (r.sessaoExpirada) sessaoExpirada = true
                }
                Carga.Carregando -> Unit
            }
            executando = false
        }
    }

    fun novaCorrecao() {
        if (executando) return
        revisao = null
        resultado = null
        validacao = null
        quantidade = "1"
        listOf(vendido, retirado).forEach {
            it.codigo = ""
            it.produto = null
            it.opcoes = emptyList()
            it.erro = null
        }
    }

    // ----------------------------------------------------------- configuração

    fun abrirConfiguracao() {
        mostrandoConfig = true
        carregandoOpcoesConfig = true
        viewModelScope.launch {
            val l = carregar { dep.estoque.locais() }
            val t = carregar { dep.estoque.tiposAjuste() }
            if (l is Carga.Pronto) locais = l.dado
            if (t is Carga.Pronto) tipos = t.dado
            carregandoOpcoesConfig = false
        }
    }

    fun salvarConfiguracao(localId: Long, tipoEntradaId: Long, tipoSaidaId: Long, funcionarioId: Long?) {
        dep.estoque.salvarConfiguracao(localId, tipoEntradaId, tipoSaidaId, funcionarioId)
        mostrandoConfig = false
        config = null
        carregarConfiguracao()
    }
}
