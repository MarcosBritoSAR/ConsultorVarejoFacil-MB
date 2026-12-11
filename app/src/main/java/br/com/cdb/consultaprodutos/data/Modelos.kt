package br.com.cdb.consultaprodutos.data

import kotlinx.serialization.Serializable

// Modelos da API do Varejo Fácil (somente os campos usados pelo app).
// Campos desconhecidos são ignorados na leitura do JSON.

@Serializable
data class Produto(
    val id: Long,
    val codigoInterno: String? = null,
    val descricao: String? = null,
    val descricaoReduzida: String? = null,
    val secaoId: Long? = null,
    val grupoId: Long? = null,
    val subgrupoId: Long? = null,
    val unidadeDeVenda: String? = null,
    val estoqueDoProduto: List<EstoqueDoProduto> = emptyList(),
)

@Serializable
data class EstoqueDoProduto(
    val lojaId: Long? = null,
    val estoqueMinimo: Double? = null,
    val estoqueMaximo: Double? = null,
)

@Serializable
data class CodigoAuxiliar(
    val id: String? = null,
    val produtoId: Long? = null,
    val tipo: String? = null,
)

@Serializable
data class Preco(
    val lojaId: Long? = null,
    val produtoId: Long? = null,
    val precoVenda1: Double? = null,
    val precoOferta1: Double? = null,
    val precoVenda2: Double? = null,
    val quantidadeMinimaPreco2: Double? = null,
    val dataUltimoReajustePreco1: String? = null,
)

@Serializable
data class SaldoEstoque(
    val lojaId: Long? = null,
    val produtoId: Long? = null,
    val localId: Long? = null,
    val saldo: Double? = null,
    val atualizadoEm: String? = null,
)

@Serializable
data class ItemComDescricao(
    val descricao: String? = null,
)

@Serializable
data class Custo(
    val lojaId: Long? = null,
    val custoReposicao: Double? = null,
    val custoMedio: Double? = null,
)

@Serializable
data class Fornecedor(
    val nome: String? = null,
    val fantasia: String? = null,
)

@Serializable
data class NotaFiscalCompra(
    val id: Long,
    val numeroNota: String? = null,
    val serie: String? = null,
    val fornecedorId: Long? = null,
    val lojaId: Long? = null,
    val dataEmissao: String? = null,
    val dataOperacao: String? = null,
    val situacao: String? = null,
    val modalidade: String? = null,
    val itens: List<ItemNotaFiscal> = emptyList(),
)

@Serializable
data class ItemNotaFiscal(
    val produtoId: Long? = null,
    val quantidade: Double? = null,
    val quantidadeDeItensNaUnidade: Double? = null,
    val quantidadeCompleta: Double? = null,
    val unidadeDeMedida: String? = null,
    val valorDaEmbalagem: Double? = null,
    val valorTotalDoItem: Double? = null,
    val custoReposicao: Double? = null,
)

// ---------- Modelos usados pelas telas ----------

data class ProdutoResumo(
    val id: Long,
    val descricao: String,
    val codigoInterno: String?,
    val codigoAuxiliar: String?,
)

data class EstoqueInfo(
    val saldo: Double,
    val locais: Int,
    val minimo: Double?,
    val maximo: Double?,
    val atualizadoEm: String?,
    /** Saldo de cada local de estoque com quantidade diferente de zero (dados reais da API). */
    val porLocal: List<SaldoPorLocal> = emptyList(),
) {
    /** Só há estoque no local geral: a tela mantém a exibição simples de antes. */
    val somenteNoGeral: Boolean
        get() = porLocal.isEmpty() || (porLocal.size == 1 && porLocal[0].geral)
}

data class SaldoPorLocal(
    val localId: Long?,
    val nome: String,
    val saldo: Double,
    val geral: Boolean,
    val terceiros: Boolean,
)

data class FichaProduto(
    val produto: Produto,
    val secao: String?,
    val grupo: String?,
    val subgrupo: String?,
    val codigosAuxiliares: List<CodigoAuxiliar>,
    val preco: Preco?,
    val precoErro: String?,
    val custo: Custo?,
    val estoque: EstoqueInfo?,
    val estoqueErro: String?,
)

@Serializable
data class AjusteEstoque(
    val id: Long? = null,
    val lojaId: Long? = null,
    val localId: Long? = null,
    val dataDaMovimentacao: String? = null,
    val observacao: String? = null,
    val funcionarioId: Long? = null,
    val tipoDeOperacao: String? = null,
    val tipoDeAjusteId: Long? = null,
    val idExterno: String? = null,
    val itens: List<ItemAjusteEstoque> = emptyList(),
)

@Serializable
data class ItemAjusteEstoque(
    val id: Long? = null,
    val produtoId: Long? = null,
    val quantidade: Double? = null,
)

@Serializable
data class LocalEstoque(
    val id: Long,
    val descricao: String? = null,
    val tipoDeEstoque: String? = null,
)

@Serializable
data class TipoAjusteEstoque(
    val id: Long,
    val descricao: String? = null,
    val tipoDeOperacao: String? = null,
)

@Serializable
data class Funcionario(
    val id: Long,
    val nome: String? = null,
)

@Serializable
data class Encarte(
    val id: Long? = null,
    val descricao: String? = null,
    val periodoInicial: String? = null,
    val periodoFinal: String? = null,
    val atualizaPreco1: Boolean? = null,
    val atualizaPreco2: Boolean? = null,
    val atualizaPreco3: Boolean? = null,
    val status: String? = null,
    val lojaId: Long? = null,
    val lojasIds: List<Long>? = null,
    val produtos: List<ProdutoEncarte>? = null,
)

@Serializable
data class ProdutoEncarte(
    val id: Long? = null,
    val produtoId: Long? = null,
    val valorOfertaPreco1: Double? = null,
    val valorOfertaPreco2: Double? = null,
    val valorOfertaPreco3: Double? = null,
)

/** Uma entrada do produto (uma nota fiscal de compra). */
data class Compra(
    val notaId: Long,
    val numeroNota: String?,
    val serie: String?,
    val fornecedor: String,
    val dataEntrada: String?,
    val dataEmissao: String?,
    val embalagens: Double,
    val itensPorEmbalagem: Double?,
    val quantidadeTotal: Double,
    val unidade: String?,
    val valorEmbalagem: Double?,
    val valorPago: Double,
    val custoUnitario: Double?,
)

data class PaginaCompras(
    val compras: List<Compra>,
    /** Posição para buscar as compras anteriores; null quando não há mais. */
    val proximoInicio: Int?,
    val total: Long?,
)

/** Resultado de uma busca por código (interno ou de barras). */
sealed interface Resolucao {
    data class Unico(val produtoId: Long) : Resolucao
    data class Varios(val produtos: List<ProdutoResumo>) : Resolucao
    data class NaoEncontrado(val mensagem: String) : Resolucao
}

/** Erro de comunicação com a API, já com mensagem para o usuário. */
class ApiException(
    message: String,
    val httpStatus: Int? = null,
    val sessaoExpirada: Boolean = false,
    /** Envio interrompido sem resposta: a operação pode ou não ter sido gravada. */
    val semResposta: Boolean = false,
) : Exception(message)
