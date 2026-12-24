package com.fglauncher.app.camera

/**
 * As vagas de cada câmera. As mais baratas atendem uma ou duas conversas por vez, e só liberam a vaga depois do adeus. Quem abre uma
 * conversa nova logo depois de encerrar outra espera aqui por esse adeus: sem isso, a câmera recusava a nova, ou a aceitava e não
 * mandava imagem nenhuma.
 */
internal object Doors {
    private val lock = Object()
    private val leaving = HashMap<String, Int>()

    /** Uma conversa com [host] vai terminar. Quem chama avisa quando terminou. */
    fun closing(host: String): () -> Unit {
        synchronized(lock) { leaving[host] = (leaving[host] ?: 0) + 1 }
        var told = false
        return { synchronized(lock) { if (!told) { told = true; val n = (leaving[host] ?: 1) - 1; if (n <= 0) leaving.remove(host) else leaving[host] = n; lock.notifyAll() } } }
    }

    /** Espera os adeuses a [host], por no máximo [ms]. Não pode ser chamado da linha da tela. */
    fun await(host: String, ms: Long) {
        val end = System.nanoTime() + ms * 1_000_000
        synchronized(lock) { while (host in leaving) { val left = (end - System.nanoTime()) / 1_000_000; if (left <= 0) return; runCatching { lock.wait(left) } } }
    }

    /** Como uma câmera é chamada aqui: o endereço e a porta dela. */
    fun of(url: String): String = runCatching { java.net.URI(url).let { "${it.host}:${if (it.port > 0) it.port else 554}" } }.getOrDefault(url)

    fun busy(host: String): Boolean = synchronized(lock) { host in leaving }
}
