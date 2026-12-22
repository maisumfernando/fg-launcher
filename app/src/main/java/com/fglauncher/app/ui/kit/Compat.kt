package com.fglauncher.app.ui.kit

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged

fun Modifier.focusRestorerCompat(): Modifier = focusRestorer()

fun Modifier.onFocus(action: (Boolean) -> Unit): Modifier = onFocusChanged { action(it.isFocused) }
