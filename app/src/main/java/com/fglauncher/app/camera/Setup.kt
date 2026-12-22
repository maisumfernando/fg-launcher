package com.fglauncher.app.camera

import com.fglauncher.app.Hub
import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.k
import com.fglauncher.app.core.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

/** O cadastro de uma câmera: testa os endereços da marca e, se preciso, pergunta à própria câmera por ONVIF. */
object Setup {
    sealed class Result {
        /** [more] traz os outros canais de um gravador, quando a pessoa pediu todos. */
        data class Done(val camera: Camera, val more: List<Camera> = emptyList()) : Result()
        data class Fail(val reason: String) : Result()
    }

    /** O que foi digitado e ainda não virou câmera. Fechar a janela sem querer não obriga a digitar a senha de novo. */
    data class Draft(val brand: String, val host: String, val user: String, val password: String, val channel: Int)
    @Volatile var draft: Draft? = null

    private fun blank(brand: Brand, name: String, host: String, user: String, password: String) =
        Camera(UUID.randomUUID().toString().take(8), name.ifBlank { if (brand.id == "other") t("Câmera") else t(brand.name) }, brand.id, host.trim(), user.trim(), password, transport = if (brand.udp) "udp" else "auto")

    private fun whole(host: String) = host.trim().let { it.startsWith("rtsp://") && it.removePrefix("rtsp://").contains('/') }

    /** A câmera como a pessoa descreveu, sem teste: serve quando ela está desligada agora, ou longe. */
    fun asTold(brandId: String, host: String, user: String, password: String, channel: Int): Camera {
        val brand = Brands.byId(brandId)
        val c = blank(brand, "", host, user, password)
        if (whole(host)) return c.copy(url = host.trim())
        return c.copy(url = Brands.candidates(brand, host, user, password, channel.coerceAtLeast(1)).first(), lowUrl = Brands.candidates(brand, host, user, password, channel.coerceAtLeast(1), brand.low).firstOrNull().orEmpty())
    }

    /** @param channel o canal do gravador, ou 0 para trazer todos os que tiverem imagem. */
    suspend fun find(brandId: String, name: String, host: String, user: String, password: String, channel: Int, onvif: String?, onTry: (Int, Int) -> Unit): Result {
        val brand = Brands.byId(brandId)
        if (host.isBlank()) return Result.Fail(k("Digite o IP da câmera. Exemplo: 192.168.1.50"))
        val base = blank(brand, name, host, user, password)

        // Endereço completo digitado à mão: vale o que a pessoa escreveu.
        if (whole(host)) return when (Rtsp.probe(host.trim())) {
            Rtsp.Answer.WRONG_PASSWORD -> Result.Fail(WRONG)
            Rtsp.Answer.UNREACHABLE -> Result.Fail(AWAY)
            else -> Result.Done(base.copy(url = host.trim()))
        }
        val tries = Brands.candidates(brand, host, user, password, channel.coerceAtLeast(1))
        var reached = false
        tries.forEachIndexed { i, url ->
            onTry(i + 1, tries.size + 1)
            when (Rtsp.probe(url)) {
                Rtsp.Answer.OK -> {
                    fun low(n: Int) = brand.low.getOrNull(i)?.let { Brands.candidates(brand, host, user, password, n, listOf(it)).first() } ?: Brands.candidates(brand, host, user, password, n, brand.low).firstOrNull().orEmpty()
                    val one = base.copy(url = url, lowUrl = low(channel.coerceAtLeast(1)))
                    if (channel > 0 || !brand.channels) return Result.Done(one)
                    // Um gravador numera as câmeras em sequência. Dois canais mudos seguidos querem dizer que acabou.
                    val more = ArrayList<Camera>()
                    var quiet = 0; var n = 2
                    while (n <= 32 && quiet < 2) {
                        onTry(n, 32)
                        val next = Brands.candidates(brand, host, user, password, n)[i]
                        if (Rtsp.probe(next) == Rtsp.Answer.OK) { quiet = 0; more += base.copy(id = UUID.randomUUID().toString().take(8), name = t("Câmera {0}", n), url = next, lowUrl = low(n)) } else quiet++
                        n++
                    }
                    return Result.Done(if (more.isEmpty()) one else one.copy(name = t("Câmera {0}", 1)), more)
                }
                // Senha errada: para na hora. Insistir faz muitas câmeras bloquearem o acesso.
                Rtsp.Answer.WRONG_PASSWORD -> return Result.Fail(WRONG)
                Rtsp.Answer.NOT_FOUND -> reached = true
                Rtsp.Answer.UNREACHABLE -> Unit
            }
        }
        onTry(tries.size + 1, tries.size + 1)
        for (s in services(brand, host, onvif)) Onvif.streams(s, user, password)?.let { return Result.Done(base.copy(url = it.main, lowUrl = it.low.orEmpty(), control = it.ptz.orEmpty(), profile = it.profile)) }
        return Result.Fail(if (reached) k("A câmera respondeu, mas não reconheceu nenhum endereço desta marca. Tente \"Outra marca ou não sei\".") else AWAY)
    }

    private fun services(brand: Brand, host: String, onvif: String?): List<String> {
        val at = host.trim().removePrefix("rtsp://").substringAfterLast('@').substringBefore('/').substringBefore(':')
        return listOfNotNull(onvif) + brand.onvif.map { "http://$at:$it/onvif/device_service" }
    }

    /** Guarda já, na hora em que deu certo. O nome e o motor que gira a câmera vêm depois, sem segurar ninguém. */
    fun keep(hub: Hub, done: Result.Done, onvif: String? = null, instead: Camera? = null) {
        val c = if (instead == null) done.camera else done.camera.copy(id = instead.id, name = instead.name, dual = instead.dual, lens = instead.lens, sound = instead.sound)
        hub.store.edit { s -> if (instead == null) s.copy(cameras = s.cameras + c + done.more) else s.copy(cameras = s.cameras.map { if (it.id == c.id) c else it }) }
        draft = null
        if (c.control.isEmpty() && c.host.isNotEmpty()) hub.scope.launch(Dispatchers.IO) {
            val s = services(Brands.byId(c.brand), c.host, onvif).take(3).firstNotNullOfOrNull { a -> Onvif.streams(a, c.user, c.password)?.takeIf { it.ptz != null } } ?: return@launch
            hub.store.edit { x -> x.copy(cameras = x.cameras.map { if (it.id == c.id) it.copy(control = s.ptz.orEmpty(), profile = s.profile) else it }) }
        }
    }

    val WRONG = k("A câmera recusou o usuário ou a senha. Confira os passos ao lado: em geral a senha não é a da sua conta.")
    val AWAY = k("Não há resposta neste IP. Confira se a TV e a câmera estão na mesma rede e se a transmissão local está ligada no aplicativo da câmera.")
}
