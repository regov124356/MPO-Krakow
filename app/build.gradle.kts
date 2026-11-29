import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val appVersion = rootProject.file("version.txt").readText().trim().toInt()
val signingStore = layout.buildDirectory.file("signing/wywoz.p12").get().asFile.apply {
    parentFile.mkdirs()
    writeBytes(Base64.getMimeDecoder().decode(file("signing.b64").readText()))
}

android {
    namespace = "pl.necek.wywoz"
    compileSdk = 36

    defaultConfig {
        applicationId = "pl.necek.wywoz"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersion
        versionName = appVersion.toString()
    }

    signingConfigs {
        getByName("debug") {
            storeFile = signingStore
            storePassword = "wywoz-debug"
            keyAlias = "wywoz"
            keyPassword = "wywoz-debug"
            storeType = "pkcs12"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.apache.pdfbox:pdfbox:2.0.32")
}

tasks.withType<Test>().configureEach {
    testLogging {
        showStandardStreams = true
        events("passed", "skipped", "failed")
        exceptionFormat = TestExceptionFormat.FULL
    }
}
