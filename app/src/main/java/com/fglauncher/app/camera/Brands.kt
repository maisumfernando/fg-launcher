package com.fglauncher.app.camera

import com.fglauncher.app.core.Camera
import com.fglauncher.app.core.k
import java.net.URLEncoder

/**
 * O que muda de uma marca de câmera para outra: o endereço do vídeo, o usuário e onde ligar a transmissão no aplicativo
 * do fabricante. {c} é o número do canal, para gravadores; {u} e {p} são usuário e senha, quando vão no caminho.
 */
data class Brand(
    val id: String,
    val name: String,
    val user: String = "admin",
    val port: Int = 554,
    val main: List<String>,
    val low: List<String> = emptyList(),
    val steps: List<String>,
    val secret: String = Brands.PASSWORD,
    val onvif: List<Int> = listOf(80, 8000, 8080),
    val channels: Boolean = false,
    val dual: Boolean = false,
    /** Segunda lente em endereço próprio, quando a marca separa. */
    val second: List<String> = emptyList(),
    val udp: Boolean = false,
    val works: Boolean = true,
    // Para o guia, que mostra uma coisa por tela (ver Guide): quais [steps] se fazem no aplicativo do fabricante, qual deles explica a senha e
    // qual avisa que alguns modelos não servem. São os mesmos textos do cadastro direto e do celular: os três caminhos dizem a mesma coisa.
    val todo: List<Int> = emptyList(),
    val key: Int = 0,
    val limit: Int = -1,
    /** Marca de câmera de casa, das que também vendem modelos a bateria ou só de nuvem: vale avisar antes de começar. */
    val home: Boolean = false,
)

object Brands {
    internal val PASSWORD = k("Senha")
    private val router = k("Descubra o IP da câmera em \"Procurar na rede\", aqui no launcher, ou nas informações do aparelho no aplicativo da câmera.")

    val all = listOf(
        Brand("yoosee", "Yoosee", main = listOf("/onvif1"), low = listOf("/onvif2"), onvif = listOf(5000), dual = true, udp = true, secret = k("Senha NVR"), todo = listOf(0, 1), key = 1, home = true, steps = listOf(
            k("No aplicativo Yoosee, toque na engrenagem da câmera e entre em Segurança (ou Configurações de segurança)."),
            k("Procure \"Conexão NVR\" ou \"RTSP\", ligue e crie uma senha. É essa senha que você vai digitar aqui, não a da sua conta."),
            k("O usuário é sempre admin."), router)),
        Brand("intelbras_mibo", "Intelbras Mibo", main = listOf("/cam/realmonitor?channel=1&subtype=0&unicast=true&proto=Onvif", "/cam/realmonitor?channel=1&subtype=0"), low = listOf("/cam/realmonitor?channel=1&subtype=1&unicast=true&proto=Onvif"), secret = k("Chave de acesso"), dual = true, limit = 2, home = true, steps = listOf(
            k("A senha é a chave de acesso, impressa na etiqueta embaixo da câmera, ou a senha que você criou no aplicativo Mibo."),
            k("O usuário é sempre admin."),
            k("Alguns modelos só transmitem pela nuvem da Intelbras e não aparecem aqui. Se a busca não encontrar a câmera, este é o motivo mais provável."), router)),
        Brand("intelbras", "Intelbras (VIP, MHDX, NVD)", main = listOf("/cam/realmonitor?channel={c}&subtype=0"), low = listOf("/cam/realmonitor?channel={c}&subtype=1"), channels = true, steps = listOf(
            k("Use o mesmo usuário e a mesma senha com que você entra no gravador ou na câmera."),
            k("Em gravadores, cada câmera tem um número de canal. Escolha \"Todos\" em Canal para trazer todas de uma vez."), router)),
        Brand("tapo", "TP-Link Tapo", user = "", main = listOf("/stream1"), low = listOf("/stream2"), second = listOf("/stream6", "/stream7"), onvif = listOf(2020), secret = k("Senha da conta da câmera"), todo = listOf(0, 1), key = 1, limit = 2, home = true, steps = listOf(
            k("No aplicativo Tapo, abra a câmera, toque na engrenagem e entre em Configurações avançadas, Conta da câmera."),
            k("Crie um usuário e uma senha. São esses que você digita aqui, não os da sua conta TP-Link."),
            k("Modelos a bateria não transmitem por RTSP."), router)),
        Brand("icsee", "iCSee / XMEye", main = listOf("/user={u}&password={p}&channel={c}&stream=0.sdp?real_stream", "/user={u}_password={p}_channel={c}_stream=0.sdp?real_stream", "/onvif1"), low = listOf("/user={u}&password={p}&channel={c}&stream=1.sdp?real_stream"), onvif = listOf(8899), channels = true, dual = true, todo = listOf(0), key = 1, home = true, steps = listOf(
            k("No aplicativo iCSee, abra as configurações da câmera e entre em Gerenciamento de senha do dispositivo."),
            k("Use o usuário e a senha do dispositivo. Se nunca mudou, a senha costuma vir em branco."), router)),
        Brand("v380", "V380 / V380 Pro", main = listOf("/live/ch00_0", "/live/ch00_1"), low = listOf("/live/ch00_1"), onvif = listOf(8899, 80), dual = true, todo = listOf(0), key = 1, limit = 2, home = true, steps = listOf(
            k("No aplicativo V380 Pro, abra as configurações da câmera e procure \"Acesso local\", \"RTSP\" ou \"ONVIF\". Ligue e anote a senha."),
            k("O usuário é admin e a senha é a do dispositivo."),
            k("Nem todo modelo V380 tem essa opção. Sem ela, a câmera só funciona no aplicativo do fabricante."), router)),
        Brand("ezviz", "EZVIZ", main = listOf("/ch1/main", "/h264/ch1/main/av_stream", "/Streaming/Channels/101"), low = listOf("/ch1/sub", "/h264/ch1/sub/av_stream"), secret = k("Código de verificação"), todo = listOf(1), home = true, steps = listOf(
            k("A senha é o código de verificação: seis letras maiúsculas impressas na etiqueta da câmera."),
            k("No aplicativo EZVIZ, em Configurações, Visualização ao vivo na rede local, confirme que o serviço local está ligado. Em alguns modelos também é preciso desligar a criptografia de imagem."), router)),
        Brand("hikvision", "Hikvision / HiLook", main = listOf("/Streaming/Channels/{c}01"), low = listOf("/Streaming/Channels/{c}02"), channels = true, steps = listOf(
            k("Use o usuário e a senha criados na ativação da câmera ou do gravador."),
            k("Em gravadores, cada câmera tem um número de canal. Escolha \"Todos\" em Canal para trazer todas de uma vez."), router)),
        Brand("dahua", "Dahua / Amcrest / Lorex", main = listOf("/cam/realmonitor?channel={c}&subtype=0"), low = listOf("/cam/realmonitor?channel={c}&subtype=1"), channels = true, steps = listOf(k("Use o usuário e a senha do aparelho."), router)),
        Brand("reolink", "Reolink", main = listOf("/Preview_0{c}_main", "/h264Preview_0{c}_main"), low = listOf("/Preview_0{c}_sub", "/h264Preview_0{c}_sub"), channels = true, onvif = listOf(8000), todo = listOf(0), key = 1, home = true, steps = listOf(
            k("No aplicativo Reolink, entre em Rede, Avançado, Configurações de portas e ligue RTSP e ONVIF. Em muitos modelos eles vêm desligados."),
            k("Use o usuário e a senha do aparelho. Modelos a bateria não transmitem por RTSP."), router)),
        Brand("tuya", "Tuya / Smart Life / Positivo", main = listOf("/Streaming/Channels/101", "/main", "/stream1"), port = 8554, onvif = listOf(8000, 80), todo = listOf(0), limit = 1, home = true, steps = listOf(
            k("Só alguns modelos têm transmissão local. No aplicativo, abra as configurações da câmera e procure \"ONVIF\". Ligue e crie uma senha."),
            k("Se a opção não existir, a câmera só funciona no aplicativo do fabricante."), router)),
        Brand("vigi", "TP-Link VIGI", main = listOf("/stream1"), low = listOf("/stream2"), steps = listOf(k("Use o usuário e a senha do aparelho."), router)),
        Brand("uniview", "Uniview", main = listOf("/media/video1", "/unicast/c{c}/s0/live"), low = listOf("/media/video2", "/unicast/c{c}/s1/live"), channels = true, steps = listOf(k("Use o usuário e a senha do aparelho."), router)),
        Brand("camhi", "CamHi / HiSilicon", main = listOf("/11", "/1/h264major"), low = listOf("/12", "/1/h264minor"), steps = listOf(k("Use o usuário e a senha do aparelho."), router)),
        Brand("foscam", "Foscam", main = listOf("/videoMain"), low = listOf("/videoSub"), port = 88, onvif = listOf(888), steps = listOf(k("Use o usuário e a senha do aparelho."), router)),
        Brand("axis", "Axis", user = "root", main = listOf("/axis-media/media.amp"), steps = listOf(k("Use o usuário e a senha do aparelho."), router)),
        Brand("phonecam", k("Celular antigo como câmera"), user = "", port = 8080, main = listOf("/h264_ulaw.sdp", "/h264_pcm.sdp", "/h264.sdp"), todo = listOf(0), key = 1, steps = listOf(
            k("Instale no celular antigo o aplicativo IP Webcam, da Google Play, e toque em Iniciar servidor."),
            k("O endereço IP aparece na tela do celular. Usuário e senha só se você tiver criado."))),
        Brand("other", k("Outra marca ou não sei"), main = GENERIC, todo = listOf(0), key = 1, home = true, steps = listOf(
            k("No aplicativo da câmera, abra as configurações dela e procure \"RTSP\", \"ONVIF\", \"NVR\" ou \"rede local\". Se achar, ligue e crie uma senha."),
            k("O launcher testa os endereços mais comuns, um por um, com o usuário e a senha que você digitar."),
            k("Se a câmera falar ONVIF, o endereço certo vem dela mesma."), router)),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.last()

    /** Quais marcas costumam abrir cada porta: ajuda a sugerir a marca de uma câmera achada na rede. */
    fun guess(open: Set<Int>): String? = when {
        5000 in open -> "yoosee"
        2020 in open -> "tapo"
        34567 in open || 8899 in open -> "icsee"
        37777 in open -> "intelbras"
        8554 in open -> "tuya"
        else -> null
    }

    /** Monta os endereços a testar, do mais provável ao menos. */
    fun candidates(brand: Brand, host: String, user: String, password: String, channel: Int, paths: List<String> = brand.main): List<String> {
        val address = host.trim().removePrefix("rtsp://").removePrefix("http://").trimEnd('/')
        val at = if (':' in address) address else "$address:${brand.port}"
        val auth = if (user.isBlank()) "" else enc(user) + (if (password.isEmpty()) "" else ":" + enc(password)) + "@"
        return paths.map { "rtsp://$auth$at" + it.replace("{c}", channel.toString()).replace("{u}", enc(user)).replace("{p}", enc(password)) }
    }

    /** Em lote: "de cima" e "de baixo" de uma câmera de duas lentes que usa endereços separados. */
    fun secondLens(c: Camera): List<String> = byId(c.brand).let { if (it.second.isEmpty()) emptyList() else candidates(it, c.host, c.user, c.password, 1, it.second) }

    private fun enc(v: String) = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
}

private val GENERIC = listOf("/onvif1", "/stream1", "/cam/realmonitor?channel=1&subtype=0", "/Streaming/Channels/101", "/live/ch00_0", "/ch1/main", "/h264Preview_01_main", "/media/video1", "/11", "/live", "/live.sdp", "/videoMain", "/h264", "/1", "/")
