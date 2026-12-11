package br.com.cdb.consultaprodutos.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.round

/**
 * Alteração do preço de venda (varejo) no Varejo Fácil: PUT /v1/produto/precos/{id}.
 *
 * O PUT substitui o registro de preço INTEIRO. Por isso o app:
 *  1. lê o registro completo atual (GET /v1/produto/precos/{id});
 *  2. confere se o preço ainda é o que o usuário viu (se mudou no meio, para);
 *  3. devolve TODOS os campos como vieram, trocando só precoVenda1, a data do
 *     último reajuste e, se der para identificar a fórmula usada, a margem;
 *  4. lê de novo e só diz "alterado" se o Varejo Fácil mostrar o preço novo.
 *
 * A API não tem histórico de preços: o app guarda as alterações feitas neste aparelho.
 */
class PrecoRepository(
    private val api: VarejoApi,
    private val sessao: SessaoStore,
    private val produtos: ProdutoRepository,
) {

    data class PrecoAtual(
        val precoId: Long,
        val produtoId: Long,
        val descricao: String,
        val precoVenda: Double,
        val custoReposicao: Double?,
        val dataUltimoReajuste: String?,
    )

    data class Alteracao(
        val produtoId: Long,
        val descricao: String,
        val anterior: Double,
        val novo: Double,
        val dataHora: String,
        val usuario: String,
        val margemAtualizada: Boolean,
    )

    @Serializable
    data class RegistroHistorico(
        val produtoId: Long,
        val descricao: String,
        val anterior: Double,
        val novo: Double,
        val dataHora: String,
        val usuario: String,
    )

    /** Preço atual do produto na loja (com o ID do registro de preço). */
    suspend fun precoAtual(produtoId: Long): PrecoAtual {
        val produto = produtos.produtoBasico(produtoId)
        val registro = registroDaLoja(produtoId)
            ?: throw ApiException("Este produto não tem preço cadastrado na loja ${sessao.lojaId}.")
        val precoId = registro.long("id") ?: throw ApiException("O registro de preço veio sem identificador.")
        return PrecoAtual(
            precoId = precoId,
            produtoId = produtoId,
            descricao = produto.descricao ?: produto.descricaoReduzida ?: "Produto $produtoId",
            precoVenda = registro.double("precoVenda1") ?: 0.0,
            custoReposicao = produtos.custoReposicao(produtoId),
            dataUltimoReajuste = registro.texto("dataUltimoReajustePreco1"),
        )
    }

    /** Regras do novo preço; devolve a mensagem do problema ou null. */
    fun validar(atual: PrecoAtual, novo: Double?): String? = when {
        novo == null -> "Informe o novo preço."
        novo <= 0.0 -> "O preço precisa ser maior que zero."
        novo > 99_999.99 -> "Preço muito alto. Confira o valor."
        abs(novo - arredonda(novo)) > 0.0000001 -> "Use no máximo duas casas decimais."
        abs(novo - atual.precoVenda) < 0.005 -> "O novo preço é igual ao atual."
        else -> null
    }

    suspend fun alterar(atual: PrecoAtual, novoInformado: Double): Alteracao {
        val novo = arredonda(novoInformado)
        validar(atual, novo)?.let { throw ApiException(it) }

        // 1-2) Registro completo e conferência de que ninguém mudou o preço.
        val caminho = "/v1/produto/precos/${atual.precoId}"
        val registro = lerRegistro(caminho)
        val precoNoSistema = registro.double("precoVenda1")
            ?: throw ApiException("O registro de preço veio sem o preço de venda.")
        if (abs(precoNoSistema - atual.precoVenda) >= 0.005) {
            throw ApiException(
                "O preço mudou no Varejo Fácil enquanto você editava: agora é R$ %.2f. Nada foi alterado. Abra de novo e confira.".format(precoNoSistema),
            )
        }

        // 3) Mesmo registro, só com o preço (e dados derivados) trocados.
        val novaMargem = margemRecalculada(registro, novo)
        val corpo = JsonObject(
            registro.toMutableMap().apply {
                put("precoVenda1", JsonPrimitive(novo))
                put("dataUltimoReajustePreco1", JsonPrimitive(LocalDate.now().toString()))
                if (novaMargem != null) put("margemPreco1", JsonPrimitive(novaMargem))
            },
        )

        try {
            api.put(caminho, corpo.toString(), "alterar o preço")
        } catch (e: ApiException) {
            if (!e.semResposta) throw e
            // Sem resposta: confere antes de dizer qualquer coisa.
            val conferido = runCatching { lerRegistro(caminho).double("precoVenda1") }.getOrNull()
            if (conferido == null || abs(conferido - novo) >= 0.005) throw e
        }

        // 4) Confirma no Varejo Fácil.
        val confirmado = lerRegistro(caminho).double("precoVenda1")
        if (confirmado == null || abs(confirmado - novo) >= 0.005) {
            throw ApiException(
                "O Varejo Fácil respondeu, mas o preço continua R$ %.2f. A alteração NÃO foi feita.".format(confirmado ?: precoNoSistema),
            )
        }

        val alteracao = Alteracao(
            produtoId = atual.produtoId,
            descricao = atual.descricao,
            anterior = precoNoSistema,
            novo = novo,
            dataHora = LocalDateTime.now().withNano(0).toString(),
            usuario = sessao.usuario ?: "?",
            margemAtualizada = novaMargem != null,
        )
        registrarNoAparelho(alteracao)
        return alteracao
    }

    /** Alterações feitas por este aparelho (mais recentes primeiro). */
    fun historicoNoAparelho(produtoId: Long? = null): List<RegistroHistorico> =
        lerHistorico().filter { produtoId == null || it.produtoId == produtoId }.sortedByDescending { it.dataHora }

    // ------------------------------------------------------------------ apoio

    /**
     * A margem gravada no Varejo Fácil é derivada do preço e do custo. Para não deixá-la
     * desatualizada, descobre qual fórmula reproduz a margem atual (markup ou margem
     * sobre a venda, com o custo que o próprio registro usa) e aplica a mesma ao preço novo.
     * Se nenhuma bater, a margem não é mexida (o Varejo Fácil recalcula ou fica como está).
     */
    private fun margemRecalculada(registro: JsonObject, novo: Double): Double? {
        val margem = registro.double("margemPreco1") ?: return null
        val preco = registro.double("precoVenda1") ?: return null
        val custos = listOf("custoProduto", "precoMedioDeReposicao", "precoFiscalDeReposicao")
            .mapNotNull { registro.double(it) }
            .filter { it > 0 }
        for (custo in custos) {
            val markup = (preco / custo - 1) * 100
            if (abs(markup - margem) < 0.05) return arredonda((novo / custo - 1) * 100)
            val sobreVenda = (preco - custo) / preco * 100
            if (abs(sobreVenda - margem) < 0.05) return arredonda((novo - custo) / novo * 100)
        }
        return null
    }

    private suspend fun registroDaLoja(produtoId: Long): JsonObject? {
        val texto = api.get("/v1/produto/produtos/$produtoId/precos", operacao = "preço do produto")
        val raiz = runCatching { api.json.parseToJsonElement(texto) }.getOrNull() ?: return null
        val itens = when (raiz) {
            is JsonArray -> raiz
            is JsonObject -> raiz["items"] as? JsonArray ?: return null
            else -> return null
        }
        return itens.mapNotNull { it as? JsonObject }.firstOrNull { it.long("lojaId") == sessao.lojaId }
    }

    private suspend fun lerRegistro(caminho: String): JsonObject {
        val texto = api.get(caminho, operacao = "registro de preço")
        return runCatching { api.json.parseToJsonElement(texto) as? JsonObject }.getOrNull()
            ?: throw ApiException("Resposta inesperada da API ao ler o registro de preço.")
    }

    private fun lerHistorico(): List<RegistroHistorico> =
        runCatching {
            api.json.decodeFromString(ListSerializer(RegistroHistorico.serializer()), sessao.historicoPrecosJson ?: "[]")
        }.getOrDefault(emptyList())

    private fun registrarNoAparelho(a: Alteracao) {
        val novo = RegistroHistorico(a.produtoId, a.descricao, a.anterior, a.novo, a.dataHora, a.usuario)
        val lista = (listOf(novo) + lerHistorico()).take(200)
        sessao.historicoPrecosJson = api.json.encodeToString(ListSerializer(RegistroHistorico.serializer()), lista)
    }

    private fun arredonda(v: Double): Double = round(v * 100) / 100

    private fun JsonObject.primitivo(campo: String): JsonPrimitive? = this[campo] as? JsonPrimitive

    private fun JsonObject.double(campo: String): Double? = primitivo(campo)?.doubleOrNull

    private fun JsonObject.long(campo: String): Long? = primitivo(campo)?.longOrNull

    private fun JsonObject.texto(campo: String): String? =
        primitivo(campo)?.takeIf { it.isString }?.content
}
