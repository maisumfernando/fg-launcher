// Dois aplicativos de vídeo de mentira, só para os testes no emulador. Nunca são publicados: ver tools/assistindo.py.
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.exemplo.cinema"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    flavorDimensions += "casa"
    productFlavors {
        // O que conta à TV onde a pessoa parou, como manda o manual do Android TV.
        create("conta") { dimension = "casa"; applicationId = "com.exemplo.cinema"; manifestPlaceholders["nome"] = "Cinema Azul" }
        // O que não escreve nada na TV: só toca, com uma sessão de mídia.
        create("calado") { dimension = "casa"; applicationId = "com.exemplo.videos"; manifestPlaceholders["nome"] = "Vídeos Já" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint { checkReleaseBuilds = false; abortOnError = false }
}
