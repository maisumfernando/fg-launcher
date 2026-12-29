import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// A assinatura oficial vem de keystore.properties (no computador) ou de variáveis de ambiente (no GitHub Actions).
val keystore = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
    System.getenv("FG_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let {
        setProperty("storeFile", it)
        setProperty("storePassword", System.getenv("FG_KEYSTORE_PASSWORD").orEmpty())
        setProperty("keyAlias", "fglauncher")
        setProperty("keyPassword", System.getenv("FG_KEYSTORE_PASSWORD").orEmpty())
    }
}

android {
    namespace = "com.fglauncher.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.fglauncher.app"
        minSdk = 26
        targetSdk = 36
        // O número interno só cresce: 18 é a 1.8, e os dois últimos dizem qual das compilações dela. As de teste vão até 89; a que vai ao
        // público é a 1890, e por isso entra por cima de qualquer uma delas.
        versionCode = (project.findProperty("codigo") as String?)?.toInt() ?: 1890
        versionName = "1.8"
        // De onde o launcher fica sabendo de uma versão nova, e de onde ele aceita baixá-la. Só os testes no emulador mudam isso.
        buildConfigField("String", "FONTE", "\"${project.findProperty("fonte") ?: "https://maisumfernando.github.io/fg-launcher/versao.json"}\"")
        buildConfigField("String", "ORIGEM", "\"${project.findProperty("origem") ?: "https://github.com/maisumfernando/fg-launcher/releases/download/"}\"")
        // Verdadeiro só nas compilações que nunca vão ao público: nelas, o termo de uso não é pedido, a não ser que a prova o peça. Ver Pact.
        buildConfigField("boolean", "BANCADA", "false")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Duas edições do mesmo aplicativo. A leve sai sem o assistente do controle e sem a leitura de avisos, as duas
    // permissões que fazem o Play Protect recusar aplicativos instalados por arquivo.
    flavorDimensions += "edicao"
    productFlavors {
        create("completa") { dimension = "edicao"; isDefault = true; buildConfigField("boolean", "LEVE", "false") }
        create("leve") { dimension = "edicao"; buildConfigField("boolean", "LEVE", "true") }
    }

    signingConfigs {
        if (keystore.containsKey("storeFile")) {
            create("release") {
                storeFile = rootProject.file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug { buildConfigField("boolean", "BANCADA", "true") }
        release {
            buildConfigField("boolean", "BANCADA", "${project.hasProperty("emulador")}")
            isMinifyEnabled = true
            isShrinkResources = true
            // As bibliotecas trazem listas próprias do que compilar, feitas para qualquer aplicativo. Somadas, dobravam o que a TV carrega: vale só a de src/main.
            baselineProfile { ignoreFromAllExternalDependencies = true }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            // Televisores usam processadores ARM; o debug, usado no emulador, mantém todos.
            // Só o teste de atualização, num emulador, pede também os dele (-Pemulador).
            ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") + if (project.hasProperty("emulador")) listOf("x86", "x86_64") else emptyList() }
        }
        // Para experimentar antes de publicar: igual ao oficial, com outro nome de pacote. Instala-se ao lado dele e das
        // experiências das outras versões, porque cada uma é assinada por uma chave provisória diferente.
        create("ensaio") {
            initWith(getByName("release"))
            applicationIdSuffix = ".teste16"
            buildConfigField("boolean", "BANCADA", "true")
            // Para anotar que partes do código são usadas, os nomes e as funções têm de ser os do código: ver tools/receita.py.
            if (project.hasProperty("semEncolher")) { isMinifyEnabled = false; isShrinkResources = false }
            versionNameSuffix = "-teste"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            // O emulador usa processador x86.
            ndk { abiFilters += listOf("x86", "x86_64") }
        }
        // A versão final, para o dono usar antes de a oficial ser assinada: o mesmo código, o mesmo número e nada a mais no manifesto.
        // O pacote é outro porque a assinatura também é: com o nome oficial, ela não entraria por cima da que está publicada.
        // O final .v14 fica: a prévia da 1.6 atualiza a da 1.4, a da 1.5 e a da 1.5.1, que o dono já usa na TV, e as escolhas dele continuam.
        create("previa") {
            initWith(getByName("release"))
            applicationIdSuffix = ".v14"
            buildConfigField("boolean", "BANCADA", "true")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            ndk { abiFilters += listOf("x86", "x86_64") }
        }
        // A mesma versão final, para o teste das saídas: só abre as telas de dentro a quem as pede de fora, porque a TV emulada não deixa
        // o teste entrar no aplicativo. Nunca sai do GitHub.
        create("saidas") {
            initWith(getByName("release"))
            applicationIdSuffix = ".v14"
            buildConfigField("boolean", "BANCADA", "true")
            proguardFiles(file("src/saidas/nomes.pro"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            ndk { abiFilters += listOf("x86", "x86_64") }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Os jogadores automáticos servem aos testes das regras e aos do emulador.
    sourceSets { for (n in listOf("test", "androidTest")) getByName(n).kotlin.directories += "src/jogadores/java" }

    // As mesmas apresentações servem aos testes do leitor e aos do emulador.
    sourceSets { getByName("androidTest").assets.directories += "src/test/resources/slides" }

    sourceSets { getByName("saidas").res.directories += "src/previa/res" }

    packaging { resources { excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES") } }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        fatal += "NewApi"
        disable += setOf("ProtectedPermissions", "QueryAllPackagesPermission")
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.emoji2)
    // Já vinha com o Compose. Declarada porque o launcher pergunta a ela se a lista do que compilar foi aceita.
    implementation(libs.androidx.profileinstaller)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.rtsp)
    implementation(libs.media3.hls)
    implementation(libs.media3.dash)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.zxing.core)
    implementation(libs.androidx.webkit)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
}
