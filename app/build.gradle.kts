import java.io.FileInputStream
import java.util.Properties
import org.gradle.api.GradleException

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val versionProps = Properties().apply {
    val propsFile = rootProject.file("version.properties")
    if (propsFile.exists()) {
        FileInputStream(propsFile).use { load(it) }
    }
}
val defaultVersionCode = versionProps.getProperty("VERSION_CODE")?.trim()?.toIntOrNull()
    ?: error("Missing or invalid VERSION_CODE in version.properties")
val majorVersion = versionProps.getProperty("MAJOR")?.trim()?.toIntOrNull() ?: 0
val minorVersion = versionProps.getProperty("MINOR")?.trim()?.toIntOrNull() ?: 1
val patchVersion = versionProps.getProperty("PATCH")?.trim()?.toIntOrNull() ?: 0
val stageName = versionProps.getProperty("STAGE")?.trim().orEmpty()
val devBuild = versionProps.getProperty("DEV_BUILD")?.trim().orEmpty()
val defaultVersionName = buildString {
    append("$majorVersion.$minorVersion.$patchVersion")
    if (stageName.isNotEmpty()) {
        append("-$stageName")
        if (devBuild.isNotEmpty()) {
            append(".$devBuild")
        }
    }
}

val versionCodeOverride = project.findProperty("versionCodeOverride")?.toString()?.trim()?.toIntOrNull()
val versionNameOverride = project.findProperty("versionNameOverride")?.toString()?.takeIf { it.isNotBlank() }

fun resolveSingleVar(key: String, defaultValue: String): String =
    (System.getenv(key)?.takeIf { it.isNotBlank() }
        ?: project.findProperty(key)?.toString()?.takeIf { it.isNotBlank() }
        ?: defaultValue).trim()

fun escapeBuildConfig(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val feedbackEmail = resolveSingleVar("FEEDBACK_EMAIL", "fossrevive@proton.me")
val feedbackTelegramUrl = resolveSingleVar("FEEDBACK_TELEGRAM_URL", "https://t.me/share/url")
val feedbackGithubUrl = resolveSingleVar(
    "FEEDBACK_GITHUB_URL",
    "https://github.com/Saurabhkumargoel/madhu-stt/issues/new/choose"
)

val requireReleaseSigning = System.getenv("REQUIRE_RELEASE_SIGNING")?.trim().equals("true", ignoreCase = true) ||
    project.findProperty("REQUIRE_RELEASE_SIGNING")?.toString()?.trim().equals("true", ignoreCase = true)
val rawReleaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH")
val releaseKeystorePath = rawReleaseKeystorePath?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeystorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
val releaseKeystoreType = System.getenv("ANDROID_KEYSTORE_TYPE")?.trim()?.takeIf { it.isNotEmpty() } ?: "PKCS12"

if (requireReleaseSigning || rawReleaseKeystorePath != null) {
    if (releaseKeystorePath == null || !file(releaseKeystorePath).isFile) {
        throw GradleException("Release signing invalid: ANDROID_KEYSTORE_PATH missing or file does not exist.")
    }
    if (releaseKeystorePassword.isNullOrBlank()) {
        throw GradleException("Release signing invalid: ANDROID_KEYSTORE_PASSWORD is blank.")
    }
    if (releaseKeyAlias.isNullOrBlank()) {
        throw GradleException("Release signing invalid: ANDROID_KEY_ALIAS is blank.")
    }
    if (releaseKeyPassword.isNullOrBlank()) {
        throw GradleException("Release signing invalid: ANDROID_KEY_PASSWORD is blank.")
    }
}
val hasReleaseSigning = releaseKeystorePath != null &&
    file(releaseKeystorePath).isFile &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

val requireBetaSigning = System.getenv("REQUIRE_BETA_SIGNING")?.trim().equals("true", ignoreCase = true) ||
    project.findProperty("REQUIRE_BETA_SIGNING")?.toString()?.trim().equals("true", ignoreCase = true)
val rawBetaKeystorePath = System.getenv("BETA_KEYSTORE_PATH")
val betaKeystorePath = rawBetaKeystorePath?.trim()?.takeIf { it.isNotEmpty() }
val betaKeystorePassword = System.getenv("BETA_KEYSTORE_PASSWORD")
val betaKeyAlias = System.getenv("BETA_KEY_ALIAS")?.trim()?.takeIf { it.isNotEmpty() }
val betaKeyPassword = System.getenv("BETA_KEY_PASSWORD")
val betaKeystoreType = System.getenv("BETA_KEYSTORE_TYPE")?.trim()?.takeIf { it.isNotEmpty() } ?: "PKCS12"

if (requireBetaSigning || rawBetaKeystorePath != null) {
    if (betaKeystorePath == null || !file(betaKeystorePath).isFile) {
        throw GradleException("Beta signing configuration invalid: BETA_KEYSTORE_PATH is missing or keystore file does not exist.")
    }
    if (betaKeystorePassword.isNullOrBlank()) {
        throw GradleException("Beta signing configuration invalid: BETA_KEYSTORE_PASSWORD is blank.")
    }
    if (betaKeyAlias.isNullOrBlank()) {
        throw GradleException("Beta signing configuration invalid: BETA_KEY_ALIAS is blank.")
    }
    if (betaKeyPassword.isNullOrBlank()) {
        throw GradleException("Beta signing configuration invalid: BETA_KEY_PASSWORD is blank.")
    }
}
val hasBetaSigning = betaKeystorePath != null &&
    file(betaKeystorePath).isFile &&
    !betaKeystorePassword.isNullOrBlank() &&
    !betaKeyAlias.isNullOrBlank() &&
    !betaKeyPassword.isNullOrBlank()

android {
    namespace = "com.madhumangal.stt"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.fossrevive.stt"
        minSdk = 26
        targetSdk = 35
        versionCode = versionCodeOverride ?: defaultVersionCode
        versionName = versionNameOverride ?: defaultVersionName
        buildConfigField("String", "FEEDBACK_EMAIL", "\"${escapeBuildConfig(feedbackEmail)}\"")
        buildConfigField("String", "FEEDBACK_TELEGRAM_URL", "\"${escapeBuildConfig(feedbackTelegramUrl)}\"")
        buildConfigField("String", "FEEDBACK_GITHUB_URL", "\"${escapeBuildConfig(feedbackGithubUrl)}\"")
        resValue("string", "feedback_email", feedbackEmail)
    }

    sourceSets {
        getByName("main") {
            val contractAidl = rootProject.file("libs/madhu-contract/contract-api/src/main/aidl")
            if (contractAidl.isDirectory) {
                aidl.srcDir(contractAidl)
            }
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                storeType = releaseKeystoreType
            }
        }
        if (hasBetaSigning) {
            create("beta") {
                storeFile = file(betaKeystorePath!!)
                storePassword = betaKeystorePassword
                keyAlias = betaKeyAlias
                keyPassword = betaKeyPassword
                storeType = betaKeystoreType
            }
        }
    }

    flavorDimensions += "channel"
    productFlavors {
        create("dev") {
            dimension = "channel"
            applicationIdSuffix = ".dev"
            buildConfigField("boolean", "IS_DEV_FLAVOR", "true")
            resValue("string", "app_name", "Madhu STT Dev")
            if (hasBetaSigning) {
                signingConfig = signingConfigs.getByName("beta")
            } else if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        create("beta") {
            dimension = "channel"
            applicationIdSuffix = ".beta"
            buildConfigField("boolean", "IS_DEV_FLAVOR", "true")
            resValue("string", "app_name", "Madhu STT Beta")
            signingConfig = if (hasBetaSigning) {
                signingConfigs.getByName("beta")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        create("normal") {
            dimension = "channel"
            isDefault = true
            buildConfigField("boolean", "IS_DEV_FLAVOR", "false")
            resValue("string", "app_name", "Madhu STT")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning && !hasBetaSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else if (!hasBetaSigning) {
                signingConfig = signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        aidl = true
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation("dev.madhu.contract:contract-api")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
