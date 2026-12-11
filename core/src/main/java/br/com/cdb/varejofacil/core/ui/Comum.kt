package br.com.cdb.varejofacil.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.cdb.varejofacil.core.data.ApiException
import br.com.cdb.varejofacil.core.data.ProdutoResumo
import kotlinx.coroutines.CancellationException
import java.text.NumberFormat
import java.util.Locale

/** Estado de uma consulta exibida na tela. */
sealed interface Carga<out T> {
    data object Carregando : Carga<Nothing>
    data class Pronto<T>(val dado: T) : Carga<T>
    data class Erro(val mensagem: String, val sessaoExpirada: Boolean = false) : Carga<Nothing>
}

suspend fun <T> carregar(bloco: suspend () -> T): Carga<T> =
    try {
        Carga.Pronto(bloco())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ApiException) {
        Carga.Erro(e.message ?: "Falha na consulta.", e.sessaoExpirada)
    } catch (e: Exception) {
        Carga.Erro("Erro inesperado: ${e.message ?: e.javaClass.simpleName}")
    }

object Formato {
    private val ptBR: Locale = Locale.forLanguageTag("pt-BR")

    fun moeda(valor: Double?): String =
        if (valor == null) "—" else NumberFormat.getCurrencyInstance(ptBR).format(valor)

    fun quantidade(valor: Double?): String {
        if (valor == null) return "—"
        val nf = NumberFormat.getNumberInstance(ptBR)
        nf.maximumFractionDigits = 3
        return nf.format(valor)
    }

    /** "2026-11-05" ou "2026-11-05T10:00:00" -> "05/11/2026". */
    fun data(iso: String?): String {
        if (iso == null || iso.length < 10) return "—"
        val partes = iso.substring(0, 10).split("-")
        return if (partes.size == 3) "${partes[2]}/${partes[1]}/${partes[0]}" else iso
    }
}

@Composable
fun TelaCarregando(texto: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(texto, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun TelaMensagem(
    titulo: String,
    mensagem: String,
    modifier: Modifier = Modifier,
    acaoPrincipal: Pair<String, () -> Unit>? = null,
    acaoSecundaria: Pair<String, () -> Unit>? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(mensagem, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        acaoPrincipal?.let { (rotulo, acao) ->
            Button(onClick = acao, modifier = Modifier.fillMaxWidth()) { Text(rotulo) }
        }
        acaoSecundaria?.let { (rotulo, acao) ->
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = acao, modifier = Modifier.fillMaxWidth()) { Text(rotulo) }
        }
    }
}

/** Erro padrão: sessão expirada leva ao login; outros erros permitem tentar de novo. */
@Composable
fun TelaErro(erro: Carga.Erro, onTentarNovamente: () -> Unit, onEntrar: () -> Unit, modifier: Modifier = Modifier) {
    if (erro.sessaoExpirada) {
        TelaMensagem("Sessão expirada", erro.mensagem, modifier, acaoPrincipal = "Entrar novamente" to onEntrar)
    } else {
        TelaMensagem("Não foi possível consultar", erro.mensagem, modifier, acaoPrincipal = "Tentar novamente" to onTentarNovamente)
    }
}

@Composable
fun ListaProdutos(
    produtos: List<ProdutoResumo>,
    cabecalho: String?,
    onProduto: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        if (cabecalho != null) {
            item {
                Text(
                    cabecalho,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        items(produtos, key = { it.id }) { produto ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { onProduto(produto.id) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(produto.descricao, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        "Cód. ${produto.codigoInterno?.takeIf { it.isNotBlank() } ?: produto.id}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    produto.codigoAuxiliar?.let {
                        Text(
                            "Aux. $it",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider()
        }
    }
}
