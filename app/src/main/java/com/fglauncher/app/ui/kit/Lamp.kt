package com.fglauncher.app.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.fglauncher.app.core.Config
import com.fglauncher.app.core.Store
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A luz quente e o quanto se escurece a imagem. Mudam a cada toque na seta, e só a barra delas se importa: junto do resto da configuração, cada passo
 * refazia a tela inteira, e numa TV lenta a barra andava aos trancos.
 */
data class Lamp(val warmth: Int, val dim: Int) { constructor(c: Config) : this(c.warmth, c.dim) }

@Composable
fun Store.lamp(): Lamp { val l by remember(this) { config.map(::Lamp).distinctUntilChanged() }.collectAsState(Lamp(now)); return l }

private fun Config.steady() = if (warmth == 0 && dim == 0) this else copy(warmth = 0, dim = 0)

/** A configuração sem a luz, que se lê em [lamp]. */
@Composable
fun Store.steady(): Config { val c by remember(this) { config.map { it.steady() }.distinctUntilChanged() }.collectAsState(remember(this) { now.steady() }); return c }
