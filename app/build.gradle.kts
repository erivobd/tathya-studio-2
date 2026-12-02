import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val studioToken = System.getenv("STUDIO_TOKEN")?.trim().orEmpty()
val studioTokenNonce: String
val studioTokenCipher: String
if (studioToken.isNotEmpty()) {
    val key = MessageDigest.getInstance("SHA-256").digest("com.erivobd.tathyastudio|studio-token-v1".toByteArray(Charsets.UTF_8))
    val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    studioTokenCipher = Base64.getEncoder().encodeToString(cipher.doFinal(studioToken.toByteArray(Charsets.UTF_8)))
    studioTokenNonce = Base64.getEncoder().encodeToString(nonce)
} else {
    studioTokenCipher = ""
    studioTokenNonce = ""
}

android {
    namespace = "com.erivobd.tathyastudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.erivobd.tathyastudio"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "2.0.5-beta"
        buildConfigField("String", "STUDIO_TOKEN_CIPHER", "\"$studioTokenCipher\"")
        buildConfigField("String", "STUDIO_TOKEN_NONCE", "\"$studioTokenNonce\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
