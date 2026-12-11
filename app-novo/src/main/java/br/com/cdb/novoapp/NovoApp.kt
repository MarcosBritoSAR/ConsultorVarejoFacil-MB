package br.com.cdb.novoapp

import android.app.Application
import br.com.cdb.varejofacil.core.Dependencias

/** Integração com o Varejo Fácil vinda do núcleo compartilhado. */
class NovoApp : Application() {
    val dependencias: Dependencias by lazy { Dependencias(this) }
}
