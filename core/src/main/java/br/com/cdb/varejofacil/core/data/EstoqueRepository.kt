package br.com.cdb.varejofacil.core.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * Correção de estoque por substituição na venda, gravada de verdade no Varejo Fácil.
 *
 * Cada correção vira DOIS ajustes em POST /v1/estoque/ajustes:
 *  - ENTRADA do produto registrado no cupom (volta ao estoque);
 *  - SAÍDA do produto que o cliente levou.
 *
 * Duplicidade: cada ajuste tem um idExterno único ("APPSUB-...-E" / "-S"). Antes de
 * gravar, o app confere se ele já existe; uma nova tentativa nunca lança duas vezes.
 * Histórico: os próprios ajustes no Varejo Fácil (idExterno com prefixo APPSUB-).
 */
class EstoqueRepository(
    private val api: VarejoApi,
    private val sessao: SessaoStore,
    private val produtos: ProdutoRepository,
) {

    data class ProdutoSelecionado(
        val id: Long,
        val descricao: String,
        val unidade: String?,
        val saldo: Double?,
    )

    data class Configuracao(
        val lojaId: Long,
        val localId: Long,
        val localNome: String?,
        val tipoEntradaId: Long,
        val tipoEntradaNome: String?,
        val tipoSaidaId: Long,
        val tipoSaidaNome: String?,
        val funcionarioId: Long?,
        val funcionarioNome: String?,
    )

    /** Correção preparada. O idBase nasce uma vez e é reaproveitado nas novas tentativas. */
    data class Correcao(
        val idBase: String,
        val vendido: ProdutoSelecionado,
        val retirado: ProdutoSelecionado,
        val quantidade: Double,
        val config: Configuracao,
        val usuario: String,
    )

    sealed interface Etapa {
        data class Gravada(val ajusteId: Long?, val jaExistia: Boolean) : Etapa
        data class Falhou(val mensagem: String, val incerta: Boolean) : Etapa
    }

    data class Resultado(val entrada: Etapa, val saida: Etapa) {
        val completa: Boolean get() = entrada is Etapa.Gravada && saida is Etapa.Gravada
        val nadaGravado: Boolean get() = entrada !is Etapa.Gravada && saida !is Etapa.Gravada
    }

    data class ItemHistorico(
        val idBase: String,
        val data: String?,
        val vendido: String,
        val retirado: String,
        val quantidade: Double?,
        val completa: Boolean,
        val observacao: String?,
    )

    private val cacheNomes = ConcurrentHashMap<Long, String>()

    // ------------------------------------------------------------ configuração

    suspend fun locais(): List<LocalEstoque> =
        lista("/v1/estoque/locais", mapOf("start" to "0", "count" to "100"), "locais de estoque", LocalEstoque.serializer())

    suspend fun tiposAjuste(): List<TipoAjusteEstoque> =
        lista("/v1/estoque/tipos-ajuste", mapOf("start" to "0", "count" to "200"), "tipos de ajuste", TipoAjusteEstoque.serializer())

    suspend fun funcionario(id: Long): Funcionario? =
        try {
            api.json.decodeFromString(Funcionario.serializer(), api.get("/v1/pessoa/funcionarios/$id", operacao = "funcionário"))
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            null
        }

    /** Configuração atual, com os nomes vindos do Varejo Fácil (para o usuário conferir). */
    suspend fun configuracao(): Configuracao {
        val locais = runCatching { locais() }.getOrDefault(emptyList())
        val tipos = runCatching { tiposAjuste() }.getOrDefault(emptyList())
        val funcionarioId = sessao.funcionarioId
        return Configuracao(
            lojaId = sessao.lojaId,
            localId = sessao.localEstoqueId,
            localNome = locais.firstOrNull { it.id == sessao.localEstoqueId }?.descricao,
            tipoEntradaId = sessao.tipoAjusteEntradaId,
            tipoEntradaNome = tipos.firstOrNull { it.id == sessao.tipoAjusteEntradaId }?.descricao,
            tipoSaidaId = sessao.tipoAjusteSaidaId,
            tipoSaidaNome = tipos.firstOrNull { it.id == sessao.tipoAjusteSaidaId }?.descricao,
            funcionarioId = funcionarioId,
            funcionarioNome = funcionarioId?.let { funcionario(it)?.nome },
        )
    }

    fun salvarConfiguracao(localId: Long, tipoEntradaId: Long, tipoSaidaId: Long, funcionarioId: Long?) {
        sessao.localEstoqueId = localId
        sessao.tipoAjusteEntradaId = tipoEntradaId
        sessao.tipoAjusteSaidaId = tipoSaidaId
        sessao.funcionarioId = funcionarioId
    }

    // ------------------------------------------------------------- correção

    suspend fun carregarProduto(produtoId: Long): ProdutoSelecionado {
        val p = produtos.produtoBasico(produtoId)
        val descricao = p.descricao ?: p.descricaoReduzida ?: "Produto $produtoId"
        cacheNomes[p.id] = descricao
        return ProdutoSelecionado(p.id, descricao, p.unidadeDeVenda, produtos.saldoTotal(p.id))
    }

    fun novoIdBase(): String {
        val quando = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyMMddHHmmss"))
        val sufixo = (1..4).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
        return "$PREFIXO$quando-$sufixo"
    }

    suspend fun executar(c: Correcao): Resultado {
        val entrada = gravar(c, ENTRADA)
        // Só faz a saída depois que a entrada estiver gravada: ou as duas, ou nenhuma
        // (se a saída falhar, a nova tentativa completa só o que falta).
        val saida = if (entrada is Etapa.Gravada) {
            gravar(c, SAIDA)
        } else {
            Etapa.Falhou("Não enviada, porque a entrada não foi gravada.", incerta = false)
        }
        return Resultado(entrada, saida)
    }

    private suspend fun gravar(c: Correcao, operacao: String): Etapa {
        val idExterno = c.idBase + if (operacao == ENTRADA) "-E" else "-S"
        try {
            buscarPorIdExterno(idExterno)?.let { return Etapa.Gravada(it.id, jaExistia = true) }
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            return Etapa.Falhou("Não foi possível conferir se o ajuste já existia: ${e.message}", incerta = false)
        }

        val produtoId = if (operacao == ENTRADA) c.vendido.id else c.retirado.id
        val ajuste = AjusteEstoque(
            lojaId = c.config.lojaId,
            localId = c.config.localId,
            dataDaMovimentacao = LocalDate.now().toString(),
            observacao = observacao(c),
            funcionarioId = c.config.funcionarioId,
            tipoDeOperacao = operacao,
            tipoDeAjusteId = if (operacao == ENTRADA) c.config.tipoEntradaId else c.config.tipoSaidaId,
            idExterno = idExterno,
            itens = listOf(ItemAjusteEstoque(produtoId = produtoId, quantidade = c.quantidade)),
        )
        return try {
            val corpo = api.post(
                "/v1/estoque/ajustes",
                api.json.encodeToString(AjusteEstoque.serializer(), ajuste),
                "o ajuste de estoque",
            )
            val idCriado = runCatching { api.json.decodeFromString(AjusteEstoque.serializer(), corpo).id }.getOrNull()
            // Confirma no Varejo Fácil antes de dizer que gravou.
            val confirmado = runCatching { buscarPorIdExterno(idExterno) }.getOrNull()
            when {
                confirmado != null -> Etapa.Gravada(confirmado.id ?: idCriado, jaExistia = false)
                idCriado != null -> Etapa.Gravada(idCriado, jaExistia = false)
                else -> Etapa.Falhou(
                    "O Varejo Fácil aceitou o envio, mas o ajuste não foi encontrado depois. Confira no sistema antes de tentar de novo.",
                    incerta = true,
                )
            }
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            if (e.semResposta) {
                val conferido = runCatching { buscarPorIdExterno(idExterno) }.getOrNull()
                if (conferido != null) return Etapa.Gravada(conferido.id, jaExistia = false)
                return Etapa.Falhou(e.message ?: "Sem resposta do Varejo Fácil.", incerta = true)
            }
            Etapa.Falhou(e.message ?: "O Varejo Fácil recusou o ajuste.", incerta = false)
        }
    }

    private fun observacao(c: Correcao): String {
        val q = if (c.quantidade % 1.0 == 0.0) c.quantidade.toLong().toString() else c.quantidade.toString()
        return ("SUBSTITUICAO NA VENDA (app Consulta Produtos) - registrado no cupom: ${c.vendido.id} ${c.vendido.descricao}" +
            " / retirado: ${c.retirado.id} ${c.retirado.descricao} - qtd $q - usuario: ${c.usuario}").take(255)
    }

    private suspend fun buscarPorIdExterno(idExterno: String): AjusteEstoque? =
        lista(
            "/v1/estoque/ajustes",
            mapOf("q" to "idExterno==\"$idExterno\"", "start" to "0", "count" to "1"),
            "conferência do ajuste",
            AjusteEstoque.serializer(),
        ).firstOrNull { it.idExterno == idExterno }

    // ------------------------------------------------------------- histórico

    suspend fun historico(): List<ItemHistorico> {
        val ajustes = (try {
            lista(
                "/v1/estoque/ajustes",
                mapOf("q" to "idExterno==\"$PREFIXO*\"", "sort" to "-id", "start" to "0", "count" to "100"),
                "histórico de correções",
                AjusteEstoque.serializer(),
            )
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            // Se a API não aceitar o curinga, busca os últimos ajustes e filtra aqui.
            lista(
                "/v1/estoque/ajustes",
                mapOf("sort" to "-id", "start" to "0", "count" to "300"),
                "histórico de correções",
                AjusteEstoque.serializer(),
            )
        }).filter { it.idExterno?.startsWith(PREFIXO) == true }

        return ajustes
            .groupBy { it.idExterno!!.dropLast(2) }
            .map { (base, partes) ->
                val entrada = partes.firstOrNull { it.idExterno!!.endsWith("-E") }
                val saida = partes.firstOrNull { it.idExterno!!.endsWith("-S") }
                ItemHistorico(
                    idBase = base,
                    data = (entrada ?: saida)?.dataDaMovimentacao,
                    vendido = nomeProduto(entrada?.itens?.firstOrNull()?.produtoId),
                    retirado = nomeProduto(saida?.itens?.firstOrNull()?.produtoId),
                    quantidade = (entrada ?: saida)?.itens?.firstOrNull()?.quantidade,
                    completa = entrada != null && saida != null,
                    observacao = (entrada ?: saida)?.observacao,
                )
            }
            .sortedByDescending { it.idBase }
    }

    private suspend fun nomeProduto(id: Long?): String {
        if (id == null) return "—"
        cacheNomes[id]?.let { return "$id · $it" }
        val nome = runCatching { produtos.produtoBasico(id).descricao }.getOrNull() ?: return id.toString()
        cacheNomes[id] = nome
        return "$id · $nome"
    }

    // ------------------------------------------------------------------ apoio

    private suspend fun <T> lista(
        caminho: String,
        parametros: Map<String, String>,
        operacao: String,
        item: KSerializer<T>,
    ): List<T> {
        val texto = api.get(caminho, parametros, operacao)
        if (texto.isBlank()) return emptyList()
        return try {
            val array = when (val raiz = api.json.parseToJsonElement(texto)) {
                is JsonArray -> raiz
                is JsonObject -> raiz["items"] as? JsonArray ?: return emptyList()
                else -> return emptyList()
            }
            api.json.decodeFromJsonElement(ListSerializer(item), array)
        } catch (e: Exception) {
            throw ApiException("Resposta inesperada da API em $operacao.")
        }
    }

    companion object {
        const val PREFIXO = "APPSUB-"
        private const val ENTRADA = "ENTRADA"
        private const val SAIDA = "SAIDA"
    }
}
