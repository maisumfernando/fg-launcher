import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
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
    namespace = "com.fglauncher.ponte"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.fglauncher.ponte"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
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
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
        // Para experimentar antes de publicar: igual ao oficial, com outro nome de pacote. Instala-se ao lado dele.
        create("ensaio") {
            initWith(getByName("release"))
            applicationIdSuffix = ".teste"
            versionNameSuffix = "-teste"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        fatal += "NewApi"
        disable += setOf("SetJavaScriptEnabled")
    }
}
