plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.moiseszeleny.tecladobt"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.moiseszeleny.tecladobt"
        minSdk = 28 // BluetoothHidDevice existe desde Android 9
        targetSdk = 36
        versionCode = 6
        versionName = "0.5.1"
    }
    // Firma fija para poder actualizar sin desinstalar. El almacén llega por un secreto de
    // GitHub; la contraseña no protege nada por sí sola. Sin él se usa la clave de depuración local.
    val keystorePath = System.getenv("SIGNING_KEYSTORE").orEmpty()
    if (keystorePath.isNotEmpty()) {
        signingConfigs.getByName("debug") {
            storeFile = file(keystorePath)
            storeType = "pkcs12"
            storePassword = "teclado-bt"
            keyAlias = "teclado"
            keyPassword = "teclado-bt"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.11.0")
    testImplementation("junit:junit:4.13.2")
}
