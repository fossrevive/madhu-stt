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

data class SigningInputs(
    val keystorePath: String?,
    val keystorePassword: String?,
    val keyAlias: String?,
    val keyPassword: String?,
    val keystoreType: String,
    val isConfigured: Boolean
)

fun readSigningInputs(prefix: String, requireFlag: String, pathEnv: String, label: String): SigningInputs {
    val required = System.getenv(requireFlag)?.trim().equals("true", ignoreCase = true) ||
        project.findProperty(requireFlag)?.toString()?.trim().equals("true", ignoreCase = true)
    val rawPath = System.getenv(pathEnv)
    val path = rawPath?.trim()?.takeIf { it.isNotEmpty() }
    val storePassword = System.getenv("${prefix}_KEYSTORE_PASSWORD")
    val keyAlias = System.getenv("${prefix}_KEY_ALIAS")?.trim()?.takeIf { it.isNotEmpty() }
    val keyPassword = System.getenv("${prefix}_KEY_PASSWORD")
    val storeType = System.getenv("${prefix}_KEYSTORE_TYPE")?.trim()?.takeIf { it.isNotEmpty() } ?: "PKCS12"
    if (required || rawPath != null) {
        if (path == null || !file(path).isFile) {
            throw GradleException("$label signing invalid: $pathEnv missing or file does not exist.")
        }
        if (storePassword.isNullOrBlank()) {
            throw GradleException("$label signing invalid: ${prefix}_KEYSTORE_PASSWORD is blank.")
        }
        if (keyAlias.isNullOrBlank()) {
            throw GradleException("$label signing invalid: ${prefix}_KEY_ALIAS is blank.")
        }
        if (keyPassword.isNullOrBlank()) {
            throw GradleException("$label signing invalid: ${prefix}_KEY_PASSWORD is blank.")
        }
    }
    val configured = path != null && file(path).isFile &&
        !storePassword.isNullOrBlank() && !keyAlias.isNullOrBlank() && !keyPassword.isNullOrBlank()
    return SigningInputs(path, storePassword, keyAlias, keyPassword, storeType, configured)
}

val releaseSigning = readSigningInputs("ANDROID", "REQUIRE_RELEASE_SIGNING", "ANDROID_KEYSTORE_PATH", "Release")
val hasReleaseSigning = releaseSigning.isConfigured

val betaSigning = readSigningInputs("BETA", "REQUIRE_BETA_SIGNING", "BETA_KEYSTORE_PATH", "Beta")
val hasBetaSigning = betaSigning.isConfigured

val devSigning = readSigningInputs("DEV", "REQUIRE_DEV_SIGNING", "DEV_KEYSTORE_PATH", "Dev")
val hasDevSigning = devSigning.isConfigured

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
        listOf(
            "release" to releaseSigning,
            "beta" to betaSigning,
            "dev" to devSigning
        ).forEach { (configName, inputs) ->
            if (inputs.isConfigured) {
                create(configName) {
                    storeFile = file(inputs.keystorePath!!)
                    storePassword = inputs.keystorePassword
                    keyAlias = inputs.keyAlias
                    keyPassword = inputs.keyPassword
                    storeType = inputs.keystoreType
                }
            }
        }
    }

    flavorDimensions += "channel"
    productFlavors {
        create("dev") {
            dimension = "channel"
            applicationIdSuffix = ".dev"
            val devVersionCode = (project.findProperty("devVersionCode")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: project.findProperty("DEV_VERSION_CODE")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: System.getenv("DEV_VERSION_CODE")?.trim()?.takeIf { it.isNotEmpty() })
                ?.toIntOrNull()
                ?.takeIf { it > 0 }
            val devVersionName = (project.findProperty("devVersionName")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: project.findProperty("DEV_VERSION_NAME")?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                ?: System.getenv("DEV_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() })
            if (devVersionCode != null) {
                versionCode = devVersionCode
            }
            if (devVersionName != null) {
                versionName = devVersionName
            }
            buildConfigField("boolean", "IS_DEV_FLAVOR", "true")
            resValue("string", "app_name", "Madhu STT Dev")
            if (hasDevSigning) {
                signingConfig = signingConfigs.getByName("dev")
            } else if (hasBetaSigning) {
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
                if (!hasDevSigning) {
                    signingConfig = signingConfigs.getByName("debug")
                }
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
