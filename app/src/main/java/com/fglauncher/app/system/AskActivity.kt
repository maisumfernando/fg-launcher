package com.fglauncher.app.system

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.fglauncher.app.Hub

/**
 * Pede uma permissão onde a pessoa estiver. É transparente e some junto com a pergunta: por cima de um jogo, nada além dela aparece, e o
 * jogo continua atrás.
 */
class AskActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val what = intent.getStringArrayExtra("o")
        if (what.isNullOrEmpty()) return finish()
        if (state == null) requestPermissions(what, 41)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, answers: IntArray) { super.onRequestPermissionsResult(code, names, answers); finish(); overridePendingTransition(0, 0); then?.invoke(); then = null }
    override fun onDestroy() { super.onDestroy(); if (isFinishing) then = null }

    companion object {
        private var then: (() -> Unit)? = null
        fun ask(hub: Hub, what: Array<String>, after: () -> Unit) { then = after; hub.tv.open(Intent(hub.app, AskActivity::class.java).putExtra("o", what).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
    }
}
