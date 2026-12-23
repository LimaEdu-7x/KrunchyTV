import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CLIENT_AUTH fica em local.properties (fora do git). O valor nunca é impresso nem versionado.
val propriedadesLocais = Properties().apply {
    val arquivo = rootProject.file("local.properties")
    if (arquivo.exists()) arquivo.inputStream().use { load(it) }
}

android {
    namespace = "dev.krunchytv.tv"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.krunchytv.tv"
        minSdk = 28
        targetSdk = 34
        versionCode = 37
        versionName = "0.9.17"
        buildConfigField("String", "CLIENT_AUTH", "\"${propriedadesLocais.getProperty("CLIENT_AUTH") ?: ""}\"")
        // Trava de teste: com o id aqui (local.properties), só esse perfil aceita gravação.
        buildConfigField("String", "PERFIL_TESTE", "\"${propriedadesLocais.getProperty("PERFIL_TESTE") ?: ""}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Mesma chave de debug que já existe na máquina, só para instalar na TV.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

tasks.withType<Test>().configureEach {
    jvmArgs(
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
        "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.base/java.io=ALL-UNNAMED",
        "--add-opens=java.base/java.net=ALL-UNNAMED",
        "--add-opens=java.base/java.security=ALL-UNNAMED",
    )
    systemProperty("robolectric.pixelCopyRenderMode", "hardware")
    systemProperty("roborazzi.test.record", System.getProperty("roborazzi.test.record") ?: "true")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.08.00")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.tv:tv-material:1.1.0")
    implementation("androidx.tvprovider:tvprovider:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    // Módulo de rede do Coil 3: sem ele, URL https não carrega.
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
    // Fonte: ZXing Core (https://github.com/zxing/zxing), Apache License 2.0 — geração local de QR code.
    implementation("com.google.zxing:core:3.5.3")
    // Player real (mesma versão validada em 1080p Widevine L1 na TV).
    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-session:$media3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.81.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.81.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
