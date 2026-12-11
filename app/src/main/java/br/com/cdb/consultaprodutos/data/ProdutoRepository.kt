package br.com.cdb.consultaprodutos.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.serializer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Regras de consulta de produtos sobre a API do Varejo Fácil.
 * Endpoints usados (todos GET, documentados no Swagger):
 *  - /v1/produto/produtos (lista com filtro FIQL) e /v1/produto/produtos/{id}
 *  - /v1/produto/produtos/consulta/{id}           (ID ou EAN)
 *  - /v1/produto/codigos-auxiliares                (EAN -> produto)
 *  - /v1/produto/produtos/{id}/codigos-auxiliares
 *  - /v1/produto/produtos/{id}/precos
 *  - /v1/estoque/saldos
 *  - /v1/produto/secoes/{s}[/grupos/{g}[/subgrupos/{sg}]]
 *  - /v1/produto/produtos/{id}/custos
 *  - /v1/compra/notas-fiscais (filtro itens.produtoId, confirmado no teste da API)
 *  - /v1/pessoa/fornecedores/{id}
 */
class ProdutoRepository(private val api: VarejoApi, private val sessao: SessaoStore) {

    private val ptBR = Locale.forLanguageTag("pt-BR")
    private val cacheDescricoes = ConcurrentHashMap<String, String>()
    private val cacheFornecedores = ConcurrentHashMap<Long, String>()
    @Volatile private var cacheLocais: List<LocalEstoque>? = null

    // A documentação não diz como a API faz "contém". Testamos as duas formas
    // comuns do FIQL e lembramos a que funcionou.
    @Volatile private var sintaxeDescricao: Int? = null
    private val sintaxes: List<(String) -> String> = listOf(
        { padrao -> "descricao==\"$padrao\"" },
        { padrao -> "descricao==$padrao" },
    )

    // ------------------------------------------------- pesquisa por descrição

    suspend fun pesquisarDescricao(termo: String): List<ProdutoResumo> {
        val palavras = termo.uppercase(ptBR)
            .replace(Regex("[\"'`;,()*\\\\]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
        if (palavras.isEmpty()) return emptyList()
        // "arroz tio" -> *ARROZ*TIO*  (as palavras nessa ordem, em qualquer parte)
        val padrao = palavras.joinToString(separator = "*", prefix = "*", postfix = "*")

        val ordem = sintaxeDescricao?.let { listOf(it) } ?: sintaxes.indices.toList()
        var ultimoErro: ApiException? = null
        for (indice in ordem) {
            val produtos = try {
                lista<Produto>(
                    "/v1/produto/produtos",
                    mapOf("q" to sintaxes[indice](padrao), "sort" to "descricao", "start" to "0", "count" to "$LIMITE_PESQUISA"),
                    "pesquisa por descrição",
                )
            } catch (e: ApiException) {
                if (e.httpStatus != 400 || e.sessaoExpirada) throw e
                ultimoErro = e
                continue
            }
            if (produtos.isNotEmpty() || sintaxeDescricao != null) {
                sintaxeDescricao = indice
                return resumir(produtos)
            }
        }
        ultimoErro?.let { throw it }
        return emptyList()
    }

    // ------------------------------------------------ pesquisa por código

    /**
     * Código digitado: tenta o código interno; se tiver cara de EAN, o código
     * de barras; por fim, o ID do produto.
     */
    suspend fun buscarPorCodigo(entrada: String): Resolucao {
        val codigo = entrada.trim().replace("\"", "")
        if (codigo.isEmpty()) return Resolucao.NaoEncontrado("Informe um código.")
        val soDigitos = codigo.all { it.isDigit() }

        // O código do produto no Varejo Fácil da loja é o ID (o teste da API
        // mostrou codigoInterno vazio). Códigos curtos: tenta o ID primeiro.
        if (soDigitos && codigo.length <= 7) {
            porId(codigo)?.let { return it }
        }

        val porInterno = try {
            lista<Produto>(
                "/v1/produto/produtos",
                mapOf("q" to "codigoInterno==\"$codigo\"", "start" to "0", "count" to "20"),
                "pesquisa por código interno",
            )
        } catch (e: ApiException) {
            if (e.httpStatus != 400 || e.sessaoExpirada) throw e
            emptyList()
        }
        if (porInterno.size == 1) return Resolucao.Unico(porInterno[0].id)
        if (porInterno.size > 1) return Resolucao.Varios(resumir(porInterno))

        if (soDigitos && codigo.length in setOf(8, 12, 13, 14)) {
            val porBarras = buscarPorCodigoBarras(codigo)
            if (porBarras !is Resolucao.NaoEncontrado) return porBarras
        }
        if (soDigitos && codigo.length in 8..12) {
            porId(codigo)?.let { return it }
        }
        return Resolucao.NaoEncontrado("Nenhum produto com o código $codigo.")
    }

    private suspend fun porId(codigo: String): Resolucao? =
        try {
            Resolucao.Unico(objeto<Produto>("/v1/produto/produtos/$codigo", "consulta do produto").id)
        } catch (e: ApiException) {
            if (e.httpStatus != 404 && e.httpStatus != 400) throw e
            null
        }

    // --------------------------------------------- leitura de código de barras

    suspend fun buscarPorCodigoBarras(lido: String): Resolucao {
        val bruto = lido.trim().replace("\"", "")
        for (codigo in variacoesCodigoBarras(bruto)) {
            val achados = lista<CodigoAuxiliar>(
                "/v1/produto/codigos-auxiliares",
                mapOf("q" to "id==\"$codigo\"", "start" to "0", "count" to "10"),
                "busca do código de barras",
            ).filter { it.id == codigo && it.produtoId != null }
            val ids = achados.mapNotNull { it.produtoId }.distinct()
            if (ids.size == 1) return Resolucao.Unico(ids[0])
            if (ids.size > 1) {
                val produtos = ids.mapNotNull { id ->
                    runCatching { objeto<Produto>("/v1/produto/produtos/$id", "consulta do produto") }.getOrNull()
                }
                return Resolucao.Varios(resumir(produtos))
            }
        }
        // Último recurso: endpoint "Buscar Produtos por Id ou EAN".
        try {
            val produto = objeto<Produto>("/v1/produto/produtos/consulta/$bruto", "consulta por EAN")
            return Resolucao.Unico(produto.id)
        } catch (e: ApiException) {
            if (e.httpStatus != 404 && e.httpStatus != 400) throw e
        }
        return Resolucao.NaoEncontrado("O código de barras $bruto não está cadastrado.")
    }

    // ------------------------------------------------------- ficha do produto

    suspend fun ficha(produtoId: Long): FichaProduto = coroutineScope {
        val loja = sessao.lojaId
        val produtoD = async { objeto<Produto>("/v1/produto/produtos/$produtoId", "consulta do produto") }
        val codigosD = async {
            opcional { lista<CodigoAuxiliar>("/v1/produto/produtos/$produtoId/codigos-auxiliares", operacao = "códigos auxiliares") }
        }
        val precoD = async {
            tentarComErro {
                lista<Preco>("/v1/produto/produtos/$produtoId/precos", operacao = "preço do produto")
                    .firstOrNull { it.lojaId == loja }
            }
        }
        val saldosD = async {
            tentarComErro {
                lista<SaldoEstoque>(
                    "/v1/estoque/saldos",
                    mapOf("q" to "produtoId==$produtoId;lojaId==$loja", "start" to "0", "count" to "100"),
                    "estoque",
                ).filter { it.lojaId == null || it.lojaId == loja }
            }
        }

        val locaisD = async { locaisDeEstoque() }

        val custoD = async {
            opcional {
                lista<Custo>("/v1/produto/produtos/$produtoId/custos", operacao = "custos do produto")
                    .firstOrNull { it.lojaId == loja }
            }
        }

        val produto = produtoD.await()
        val secaoD = async { produto.secaoId?.let { descricao("/v1/produto/secoes/$it") } }
        val grupoD = async {
            if (produto.secaoId != null && produto.grupoId != null) {
                descricao("/v1/produto/secoes/${produto.secaoId}/grupos/${produto.grupoId}")
            } else null
        }
        val subgrupoD = async {
            if (produto.secaoId != null && produto.grupoId != null && produto.subgrupoId != null) {
                descricao("/v1/produto/secoes/${produto.secaoId}/grupos/${produto.grupoId}/subgrupos/${produto.subgrupoId}")
            } else null
        }

        val (preco, precoErro) = precoD.await()
        val (saldos, estoqueErro) = saldosD.await()
        val limites = produto.estoqueDoProduto.firstOrNull { it.lojaId == loja }
        val locais = locaisD.await()
        val estoque = saldos?.let { lista ->
            EstoqueInfo(
                saldo = lista.sumOf { it.saldo ?: 0.0 },
                locais = lista.size,
                minimo = limites?.estoqueMinimo,
                maximo = limites?.estoqueMaximo,
                atualizadoEm = lista.mapNotNull { it.atualizadoEm }.maxOrNull(),
                porLocal = saldoPorLocal(lista, locais),
            )
        }

        FichaProduto(
            produto = produto,
            secao = secaoD.await(),
            grupo = grupoD.await(),
            subgrupo = subgrupoD.await(),
            codigosAuxiliares = codigosD.await().orEmpty(),
            preco = preco,
            precoErro = precoErro ?: if (preco == null) "Sem preço cadastrado para a loja $loja." else null,
            custo = custoD.await(),
            estoque = estoque,
            estoqueErro = estoqueErro,
        )
    }

    // ------------------------------------------------- estoque por local

    /** Locais de estoque cadastrados no Varejo Fácil (mudam pouco: consulta uma vez). */
    private suspend fun locaisDeEstoque(): List<LocalEstoque> {
        cacheLocais?.let { return it }
        val locais = opcional {
            lista<LocalEstoque>("/v1/estoque/locais", mapOf("start" to "0", "count" to "200"), "locais de estoque")
        } ?: return emptyList()
        cacheLocais = locais
        return locais
    }

    /**
     * Agrupa os saldos reais por local, só os diferentes de zero (inclusive negativos,
     * que também precisam aparecer). A soma bate com o saldo total da ficha.
     */
    private fun saldoPorLocal(saldos: List<SaldoEstoque>, locais: List<LocalEstoque>): List<SaldoPorLocal> {
        val porId = locais.associateBy { it.id }
        return saldos
            .groupBy { it.localId }
            .map { (localId, registros) ->
                val local = localId?.let { porId[it] }
                val nome = local?.descricao?.trim()?.takeIf { it.isNotEmpty() } ?: "Local ${localId ?: "?"}"
                SaldoPorLocal(
                    localId = localId,
                    nome = nome,
                    saldo = registros.sumOf { it.saldo ?: 0.0 },
                    geral = nome.uppercase(ptBR).contains("GERAL"),
                    terceiros = local?.tipoDeEstoque == "TERCEIROS",
                )
            }
            .filter { kotlin.math.abs(it.saldo) > 0.0005 }
            .sortedWith(compareByDescending<SaldoPorLocal> { it.geral }.thenByDescending { it.saldo })
    }

    // ------------------------------------------- apoio para outros módulos

    /** Custo de reposição na loja atual (ou null se não der para consultar). */
    suspend fun custoReposicao(produtoId: Long): Double? = opcional {
        lista<Custo>("/v1/produto/produtos/$produtoId/custos", operacao = "custos do produto")
            .firstOrNull { it.lojaId == sessao.lojaId }?.custoReposicao
    }

    /** Cadastro básico do produto (lança ApiException 404 se não existir). */
    suspend fun produtoBasico(produtoId: Long): Produto =
        objeto("/v1/produto/produtos/$produtoId", "consulta do produto")

    /** Preço do produto na loja atual (ou null se não houver). */
    suspend fun precoDaLoja(produtoId: Long): Preco? =
        lista<Preco>("/v1/produto/produtos/$produtoId/precos", operacao = "preço do produto")
            .firstOrNull { it.lojaId == sessao.lojaId }

    /** Saldo total do produto na loja (soma dos locais), ou null se não der para consultar. */
    suspend fun saldoTotal(produtoId: Long): Double? {
        val loja = sessao.lojaId
        return opcional {
            lista<SaldoEstoque>(
                "/v1/estoque/saldos",
                mapOf("q" to "produtoId==$produtoId;lojaId==$loja", "start" to "0", "count" to "100"),
                "estoque",
            ).filter { it.lojaId == null || it.lojaId == loja }.sumOf { it.saldo ?: 0.0 }
        }
    }

    // ---------------------------------------------------- histórico de compras

    // Filtro por item da nota (itens.produtoId) confirmado no teste da API.
    // Se a API recusar uma combinação, tenta a seguinte e lembra a que deu certo.
    @Volatile private var consultaCompras: Int? = null

    private fun opcoesCompras(produtoId: Long, loja: Long): List<Pair<String, String>> = listOf(
        "lojaId==$loja;tipoDeOperacao==ENTRADA;situacao==EFETIVADA;itens.produtoId==$produtoId" to "-dataOperacao",
        "lojaId==$loja;tipoDeOperacao==ENTRADA;itens.produtoId==$produtoId" to "-dataOperacao",
        "lojaId==$loja;tipoDeOperacao==ENTRADA;itens.produtoId==$produtoId" to "-dataEmissao",
    )

    /** Compras do produto, da mais recente para a mais antiga, em páginas. */
    suspend fun compras(produtoId: Long, inicio: Int, quantidade: Int = COMPRAS_POR_PAGINA): PaginaCompras {
        val opcoes = opcoesCompras(produtoId, sessao.lojaId)
        val ordem = consultaCompras?.let { listOf(it) } ?: opcoes.indices.toList()
        var ultimoErro: ApiException? = null
        for (indice in ordem) {
            val (q, ordenacao) = opcoes[indice]
            val (notas, total) = try {
                listaComTotal<NotaFiscalCompra>(
                    "/v1/compra/notas-fiscais",
                    mapOf("q" to q, "sort" to ordenacao, "start" to "$inicio", "count" to "$quantidade"),
                    "histórico de compras",
                )
            } catch (e: ApiException) {
                if (e.sessaoExpirada || (e.httpStatus != 400 && e.httpStatus != 422)) throw e
                ultimoErro = e
                continue
            }
            consultaCompras = indice

            val validas = notas.filter { nf ->
                (nf.situacao == null || nf.situacao == "EFETIVADA") &&
                    (nf.modalidade == null || nf.modalidade in MODALIDADES_COMPRA)
            }
            val nomes = validas.mapNotNull { it.fornecedorId }.distinct().associateWith { nomeFornecedor(it) }
            val compras = validas
                .mapNotNull { nf -> paraCompra(nf, produtoId, nf.fornecedorId?.let { nomes[it] }) }
                .sortedByDescending { it.dataEntrada.orEmpty() }

            val proximo = inicio + notas.size
            val haMais = notas.size >= quantidade && (total == null || proximo < total)
            return PaginaCompras(compras, if (haMais) proximo else null, total)
        }
        throw ultimoErro ?: ApiException("Não foi possível consultar o histórico de compras.")
    }

    private fun paraCompra(nf: NotaFiscalCompra, produtoId: Long, fornecedor: String?): Compra? {
        val itens = nf.itens.filter { it.produtoId == produtoId }
        if (itens.isEmpty()) return null
        val embalagens = itens.sumOf { it.quantidade ?: 0.0 }
        val quantidadeTotal = itens.sumOf {
            it.quantidadeCompleta ?: ((it.quantidade ?: 0.0) * (it.quantidadeDeItensNaUnidade ?: 1.0))
        }
        val valorPago = itens.sumOf { it.valorTotalDoItem ?: 0.0 }
        return Compra(
            notaId = nf.id,
            numeroNota = nf.numeroNota,
            serie = nf.serie,
            fornecedor = fornecedor ?: nf.fornecedorId?.let { "Fornecedor $it" } ?: "Fornecedor não informado",
            dataEntrada = nf.dataOperacao ?: nf.dataEmissao,
            dataEmissao = nf.dataEmissao,
            embalagens = embalagens,
            itensPorEmbalagem = itens.mapNotNull { it.quantidadeDeItensNaUnidade }.distinct().singleOrNull(),
            quantidadeTotal = quantidadeTotal,
            unidade = itens.firstNotNullOfOrNull { it.unidadeDeMedida },
            valorEmbalagem = itens.mapNotNull { it.valorDaEmbalagem }.distinct().singleOrNull(),
            valorPago = valorPago,
            custoUnitario = if (quantidadeTotal > 0) valorPago / quantidadeTotal else null,
        )
    }

    private suspend fun nomeFornecedor(id: Long): String? {
        cacheFornecedores[id]?.let { return it }
        val fornecedor = opcional { objeto<Fornecedor>("/v1/pessoa/fornecedores/$id", "fornecedor") } ?: return null
        val nome = fornecedor.fantasia?.takeIf { it.isNotBlank() } ?: fornecedor.nome?.takeIf { it.isNotBlank() } ?: return null
        cacheFornecedores[id] = nome.trim()
        return nome.trim()
    }

    // ------------------------------------------------------------------ apoio

    private suspend fun resumir(produtos: List<Produto>): List<ProdutoResumo> {
        if (produtos.isEmpty()) return emptyList()
        val ids = produtos.map { it.id }.distinct()
        // Um único pedido para os códigos de barras de toda a lista (se a API aceitar).
        val codigos = opcional {
            lista<CodigoAuxiliar>(
                "/v1/produto/codigos-auxiliares",
                mapOf("q" to "produtoId=in=(${ids.joinToString(",")})", "start" to "0", "count" to "500"),
                "códigos de barras",
            )
        }.orEmpty().groupBy { it.produtoId }
        return produtos.map { p ->
            val doProduto = codigos[p.id].orEmpty()
            ProdutoResumo(
                id = p.id,
                descricao = p.descricao ?: p.descricaoReduzida ?: "(sem descrição)",
                codigoInterno = p.codigoInterno,
                codigoAuxiliar = (doProduto.firstOrNull { it.tipo == "EAN" } ?: doProduto.firstOrNull())?.id,
            )
        }
    }

    private suspend fun descricao(caminho: String): String? {
        cacheDescricoes[caminho]?.let { return it }
        val texto = opcional { objeto<ItemComDescricao>(caminho, "classificação").descricao } ?: return null
        cacheDescricoes[caminho] = texto
        return texto
    }

    /** Executa; se falhar (exceto sessão expirada/cancelamento), devolve null. */
    private suspend fun <T> opcional(bloco: suspend () -> T): T? =
        try {
            bloco()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            null
        } catch (e: Exception) {
            null
        }

    /** Executa; devolve (resultado, null) ou (null, mensagem de erro). */
    private suspend fun <T> tentarComErro(bloco: suspend () -> T): Pair<T?, String?> =
        try {
            bloco() to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.sessaoExpirada) throw e
            null to (e.message ?: "Falha na consulta.")
        } catch (e: Exception) {
            null to "Resposta inesperada da API."
        }

    private suspend inline fun <reified T> objeto(caminho: String, operacao: String): T {
        val texto = api.get(caminho, operacao = operacao)
        return try {
            api.json.decodeFromString(serializer<T>(), texto)
        } catch (e: Exception) {
            throw ApiException("Resposta inesperada da API em $operacao.")
        }
    }

    private suspend inline fun <reified T> lista(
        caminho: String,
        parametros: Map<String, String> = emptyMap(),
        operacao: String,
    ): List<T> = decodificarLista(api.get(caminho, parametros, operacao), serializer<T>(), operacao)

    private suspend inline fun <reified T> listaComTotal(
        caminho: String,
        parametros: Map<String, String>,
        operacao: String,
    ): Pair<List<T>, Long?> {
        val texto = api.get(caminho, parametros, operacao)
        val total = try {
            (api.json.parseToJsonElement(texto) as? JsonObject)?.get("total")?.jsonPrimitive?.longOrNull
        } catch (e: Exception) {
            null
        }
        return decodificarLista(texto, serializer<T>(), operacao) to total
    }

    // As listas da API vêm como {start, count, total, items:[...]}; algumas como [...] direto.
    private fun <T> decodificarLista(texto: String, item: KSerializer<T>, operacao: String): List<T> {
        if (texto.isBlank()) return emptyList()
        return try {
            val raiz: JsonElement = api.json.parseToJsonElement(texto)
            val array = when (raiz) {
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
        const val LIMITE_PESQUISA = 50
        const val COMPRAS_POR_PAGINA = 4
        private val MODALIDADES_COMPRA = setOf("NORMAL", "SIMPLIFICADA")

        /**
         * O Varejo Fácil costuma gravar o EAN-13 com zero à esquerda (14 dígitos),
         * mas cadastros antigos podem estar sem ele. Testa as variações nessa ordem.
         */
        fun variacoesCodigoBarras(bruto: String): List<String> {
            val codigo = bruto.replace(Regex("\\s+"), "")
            if (codigo.isEmpty()) return emptyList()
            if (!codigo.all { it.isDigit() }) return listOf(codigo)
            val preferido = if (codigo.length == 13) "0$codigo" else codigo
            return listOf(preferido, codigo, codigo.trimStart('0'), codigo.padStart(14, '0'))
                .filter { it.length >= 8 }
                .distinct()
        }
    }
}
