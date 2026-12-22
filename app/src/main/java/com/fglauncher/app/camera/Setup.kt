package com.fglauncher.app.camera

import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.k
import java.util.UUID

/** O cadastro de uma câmera: testa os endereços da marca e, se preciso, pergunta à própria câmera por ONVIF. */
object Setup {
    sealed class Result {
        data class Done(val camera: Camera) : Result()
        data class Fail(val reason: String) : Result()
    }

    suspend fun find(brandId: String, name: String, host: String, user: String, password: String, channel: Int, onvif: String?, onTry: (Int, Int) -> Unit): Result {
        val brand = Brands.byId(brandId)
        if (host.isBlank()) return Result.Fail(k("Digite o IP da câmera. Exemplo: 192.168.1.50"))
        val at = host.trim().removePrefix("rtsp://").substringBefore('/').substringBefore(':')
        val base = Camera(UUID.randomUUID().toString().take(8), name.ifBlank { brand.name }, brand.id, host.trim(), user, password, dual = false)

        // Endereço completo digitado à mão: vale o que a pessoa escreveu.
        if (host.trim().startsWith("rtsp://") && host.trim().removePrefix("rtsp://").contains('/')) {
            return when (Rtsp.probe(host.trim())) {
                Rtsp.Answer.WRONG_PASSWORD -> Result.Fail(WRONG)
                Rtsp.Answer.UNREACHABLE -> Result.Fail(AWAY)
                else -> Result.Done(base.copy(url = host.trim()))
            }
        }
        val services = listOfNotNull(onvif) + brand.onvif.map { "http://$at:$it/onvif/device_service" }
        val tries = Brands.candidates(brand, host, user, password, channel)
        var reached = false
        tries.forEachIndexed { i, url ->
            onTry(i + 1, tries.size + 1)
            when (Rtsp.probe(url)) {
                Rtsp.Answer.OK -> {
                    val low = brand.low.getOrNull(i)?.let { Brands.candidates(brand, host, user, password, channel, listOf(it)).first() } ?: Brands.candidates(brand, host, user, password, channel, brand.low).firstOrNull().orEmpty()
                    val ptz = services.take(3).firstNotNullOfOrNull { s -> Onvif.streams(s, user, password)?.takeIf { it.ptz != null } }
                    return Result.Done(base.copy(url = url, lowUrl = low, control = ptz?.ptz.orEmpty(), profile = ptz?.profile.orEmpty(), transport = if (brand.udp) "udp" else "auto"))
                }
                // Senha errada: para na hora. Insistir faz muitas câmeras bloquearem o acesso.
                Rtsp.Answer.WRONG_PASSWORD -> return Result.Fail(WRONG)
                Rtsp.Answer.NOT_FOUND -> reached = true
                Rtsp.Answer.UNREACHABLE -> Unit
            }
        }
        onTry(tries.size + 1, tries.size + 1)
        for (s in services) Onvif.streams(s, user, password)?.let { return Result.Done(base.copy(url = it.main, lowUrl = it.low.orEmpty(), control = it.ptz.orEmpty(), profile = it.profile)) }
        return Result.Fail(if (reached) k("A câmera respondeu, mas não reconheceu nenhum endereço desta marca. Tente \"Outra marca ou não sei\".") else AWAY)
    }

    private val WRONG = k("A câmera recusou o usuário ou a senha. Confira os passos ao lado: em geral a senha não é a da sua conta.")
    private val AWAY = k("Não há resposta neste IP. Confira se a TV e a câmera estão na mesma rede e se a transmissão local está ligada no aplicativo da câmera.")
}
