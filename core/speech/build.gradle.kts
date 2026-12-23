import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
}

val sherpaAarFile = file("local-maven/com/k2fsa/sherpa/onnx/sherpa-onnx/2.0.3/sherpa-onnx-2.0.3.aar")
val sherpaAarUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar"
val sherpaAarSha256 = "4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50"

val ensureSherpaOnnxAar by tasks.registering {
    outputs.file(sherpaAarFile)
    onlyIf { !sherpaAarFile.exists() }
    doLast {
        sherpaAarFile.parentFile.mkdirs()
        val tempFile = File(sherpaAarFile.parentFile, "sherpa-onnx-2.0.3.aar.part")
        URI(sherpaAarUrl).toURL().openStream().use { input ->
            tempFile.outputStream().use { output -> input.copyTo(output) }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        tempFile.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(sherpaAarSha256, ignoreCase = true)) {
            tempFile.delete()
            throw GradleException("Sherpa-ONNX AAR SHA-256 mismatch: expected $sherpaAarSha256, got $actual")
        }
        tempFile.renameTo(sherpaAarFile)
    }
}

tasks.named("preBuild") {
    dependsOn(ensureSherpaOnnxAar)
}

android {
    namespace = "com.bolbuddy.core.speech"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.sherpa.onnx)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
