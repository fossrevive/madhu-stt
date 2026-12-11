import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

subprojects {
    tasks.withType(Test::class.java).configureEach {
        val toolchainService = project.extensions.findByType(JavaToolchainService::class.java)
        if (toolchainService != null) {
            javaLauncher.set(
                toolchainService.launcherFor {
                    languageVersion.set(JavaLanguageVersion.of(17))
                }
            )
        }
    }
}
