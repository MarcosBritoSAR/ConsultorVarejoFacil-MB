package br.com.cdb.consultaprodutos.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate

/**
 * Oferta criada no módulo de ENCARTES do Varejo Fácil (POST /v1/venda/promocao/encartes).
 * - Nome do encarte = descrição exata do produto.
 * - Varejo -> valorOfertaPreco1; atacado -> valorOfertaPreco2.
 * - Atacado só se o produto já tiver preço 2 e quantidade mínima no cadastro
 *   (o encarte não tem campo de quantidade mínima).
 * - Criado já ATIVO. Não envia carga.
 * - Antes de criar, procura um encarte igual (mesmo nome, período e produto) para não duplicar.
 */
class OfertaRepository(
    private val api: VarejoApi,
    private val sessao: SessaoStore,
    private val produtos: ProdutoRepository,
) {

    data class DadosProduto(
        val id: Long,
        val descricao: String,
        val precoVarejo: Double?,
        val precoAtacado: Double?,
        val quantidadeMinimaAtacado: Double?,
    ) {
        /** Regra da loja: oferta de atacado só se o produto já é vendido no atacado. */
        val aceitaAtacado: Boolean
            get() = (precoAtacado ?: 0.0) > 0 && (quantidadeMinimaAtacado ?: 0.0) > 0
    }

    data class Oferta(
        val produto: DadosProduto,
        val inicio: LocalDate,
        val fim: LocalDate,
        val varejo: Double?,
        val atacado: Double?,
    )

    data class EncarteCriado(
        val id: Long?,
        val descricao: String,
        val inicio: LocalDate,
        val fim: LocalDate,
        val jaExistia: Boolean,
    )

    suspend fun dadosProduto(produtoId: Long): DadosProduto {
        val p = produtos.produtoBasico(produtoId)
        val preco = produtos.precoDaLoja(produtoId)
        return DadosProduto(
            id = p.id,
            descricao = (p.descricao ?: p.descricaoReduzida ?: "").trim(),
            precoVarejo = preco?.precoVenda1,
            precoAtacado = preco?.precoVenda2,
            quantidadeMinimaAtacado = preco?.quantidadeMinimaPreco2,
        )
    }

    /** Valida os campos; devolve a mensagem do problema ou null se estiver tudo certo. */
    fun validar(o: Oferta, hoje: LocalDate = LocalDate.now()): String? = when {
        o.produto.descricao.isBlank() -> "O produto está sem descrição; o encarte precisa do nome do produto."
        o.inicio.isBefore(hoje) -> "A data inicial não pode ser anterior a hoje."
        o.fim.isBefore(o.inicio) -> "A data final não pode ser anterior à data inicial."
        o.varejo == null && o.atacado == null -> "Informe o preço de varejo, o de atacado ou os dois."
        o.varejo != null && o.varejo <= 0 -> "O preço de varejo precisa ser maior que zero."
        o.atacado != null && o.atacado <= 0 -> "O preço de atacado precisa ser maior que zero."
        o.atacado != null && !o.produto.aceitaAtacado ->
            "Este produto não tem atacado cadastrado (preço 2 e quantidade mínima). Cadastre no Varejo Fácil antes."
        else -> null
    }

    suspend fun criar(o: Oferta): EncarteCriado {
        validar(o)?.let { throw ApiException(it) }

        procurar(o)?.let { return EncarteCriado(it.id, o.produto.descricao, o.inicio, o.fim, jaExistia = true) }

        val loja = sessao.lojaId
        val encarte = Encarte(
            descricao = o.produto.descricao,
            periodoInicial = o.inicio.toString(),
            periodoFinal = o.fim.toString(),
            atualizaPreco1 = o.varejo != null,
            atualizaPreco2 = o.atacado != null,
            atualizaPreco3 = false,
            status = "ATIVO",
            lojaId = loja,
            lojasIds = listOf(loja),
            produtos = listOf(
                ProdutoEncarte(
                    produtoId = o.produto.id,
                    valorOfertaPreco1 = o.varejo,
                    valorOfertaPreco2 = o.atacado,
                ),
            ),
        )

        val corpo = try {
            api.post("/v1/venda/promocao/encartes", api.json.encodeToString(Encarte.serializer(), encarte), "criar o encarte")
        } catch (e: ApiException) {
            if (e.semResposta) {
                // Pode ter gravado: confere antes de dizer qualquer coisa.
                procurar(o)?.let { return EncarteCriado(it.id, o.produto.descricao, o.inicio, o.fim, jaExistia = false) }
            }
            throw e
        }

        val idResposta = runCatching {
            (api.json.parseToJsonElement(corpo) as? JsonObject)?.get("id")?.jsonPrimitive?.longOrNull
        }.getOrNull()
        val confirmado = runCatching { procurar(o) }.getOrNull()
        return when {
            confirmado != null -> EncarteCriado(confirmado.id ?: idResposta, o.produto.descricao, o.inicio, o.fim, jaExistia = false)
            idResposta != null -> EncarteCriado(idResposta, o.produto.descricao, o.inicio, o.fim, jaExistia = false)
            else -> throw ApiException(
                "O Varejo Fácil respondeu, mas o encarte não foi encontrado depois. Confira no sistema antes de tentar de novo.",
            )
        }
    }

    /** Procura um encarte com o mesmo nome, período e produto. */
    private suspend fun procurar(o: Oferta): Encarte? {
        val desc = o.produto.descricao
        val candidatos: List<Encarte> = try {
            if (desc.contains('"')) throw ApiException("descrição com aspas", 400)
            listaEncartes(mapOf("q" to "descricao==\"$desc\"", "start" to "0", "count" to "50"))
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            todosEncartes()
        }
        return candidatos.firstOrNull { e ->
            e.descricao?.trim().equals(desc, ignoreCase = true) &&
                e.periodoInicial?.startsWith(o.inicio.toString()) == true &&
                e.periodoFinal?.startsWith(o.fim.toString()) == true &&
                (e.produtos == null || e.produtos.isEmpty() || e.produtos.any { it.produtoId == o.produto.id })
        }
    }

    /** Sem filtro (se a API recusar o filtro por descrição): percorre as páginas. */
    private suspend fun todosEncartes(): List<Encarte> {
        val todos = mutableListOf<Encarte>()
        var inicio = 0
        repeat(20) {
            val pagina = listaEncartes(mapOf("start" to "$inicio", "count" to "100"))
            todos += pagina
            if (pagina.size < 100) return todos
            inicio += 100
        }
        return todos
    }

    private suspend fun listaEncartes(parametros: Map<String, String>): List<Encarte> {
        val texto = api.get("/v1/venda/promocao/encartes", parametros, "consulta de encartes")
        if (texto.isBlank()) return emptyList()
        return try {
            val array = when (val raiz = api.json.parseToJsonElement(texto)) {
                is JsonArray -> raiz
                is JsonObject -> raiz["items"] as? JsonArray ?: return emptyList()
                else -> return emptyList()
            }
            api.json.decodeFromJsonElement(ListSerializer(Encarte.serializer()), array)
        } catch (e: Exception) {
            throw ApiException("Resposta inesperada da API na consulta de encartes.")
        }
    }
}
