import java.util.Properties
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// IA Code — appli libre (licence MIT), non affiliée à Anthropic.
val appVersionCode = 5
val appVersionName = "0.1.4"

// Mots de passe du keystore : dans keystore.properties (jamais dans le code, jamais publié)
val ksProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.iacode.phone"
    compileSdk = 35
    buildToolsVersion = "35.0.0"

    defaultConfig {
        applicationId = "com.iacode.phone"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        // Claude Code n'existe qu'en ARM 64 bits pour Linux : inutile de livrer les autres architectures
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("release") {
            if (ksProps.getProperty("storeFile") != null) {
                storeFile = rootProject.file(ksProps.getProperty("storeFile"))
                storePassword = ksProps.getProperty("storePassword")
                keyAlias = ksProps.getProperty("keyAlias")
                keyPassword = ksProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    packaging {
        resources { excludes += listOf("META-INF/LICENSE*", "META-INF/NOTICE*") }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Le pont et le lanceur (dossier termux/) + les licences sont copiés dans l'APK
val copierPont by tasks.registering(Sync::class) {
    from("../../termux/pont") { into("pont") }
    from("../../termux") { include("claude", "proxy.cjs"); into("lanceur") }
    into("src/main/assets/iacode")
}
val copierLicences by tasks.registering(Sync::class) {
    from("../../LICENSE") { rename { "IA-Code-MIT.txt" } }
    from("../../licences")
    into("src/main/assets/licences")
}
// Bibliothèque de voix sherpa-onnx (Apache-2.0) : pas rangée dans le dépôt (52 Mo),
// téléchargée depuis sa publication officielle au premier build, puis vérifiée (SHA-256).
val aarSherpa = file("libs/sherpa-onnx-2.0.3.aar")
val telechargerSherpa by tasks.registering {
    onlyIf { !aarSherpa.exists() }
    doLast {
        val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar"
        val attendu = "4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50"
        aarSherpa.parentFile.mkdirs()
        val tmp = File(aarSherpa.path + ".part")
        URI(url).toURL().openStream().use { e -> tmp.outputStream().use { e.copyTo(it) } }
        val sha = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes()).joinToString("") { "%02x".format(it) }
        if (sha != attendu) { tmp.delete(); throw GradleException("sherpa-onnx : empreinte SHA-256 incorrecte") }
        tmp.renameTo(aarSherpa)
    }
}
tasks.named("preBuild") { dependsOn(copierPont, copierLicences, telechargerSherpa) }

dependencies {
    // Voix de lecture : bibliothèque sherpa-onnx (k2-fsa, Apache-2.0). Le modèle de voix est téléchargé à part.
    implementation(files("libs/sherpa-onnx-2.0.3.aar"))
    // Décompression de l'archive officielle de la voix (.tar.bz2) — Apache-2.0
    implementation("org.apache.commons:commons-compress:1.27.1")
}

android.applicationVariants.all {
    val variant = this
    outputs.all {
        (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
            "IACode-v${variant.versionName}-${variant.buildType.name}.apk"
    }
}
