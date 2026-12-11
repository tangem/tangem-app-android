package com.tangem.plugin.configuration.configurations.extension

import com.android.build.gradle.BaseExtension
import com.tangem.plugin.configuration.model.AppConfig
import com.tangem.plugin.configuration.utils.findPlugin
import org.gradle.api.JavaVersion
import org.gradle.api.Project

internal fun BaseExtension.configureSdk() {
    compileSdkVersion(AppConfig.compileSdkVersion)
    buildToolsVersion(AppConfig.buildToolsVersion)
}

internal fun BaseExtension.configureCompilerOptions() {
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

internal fun BaseExtension.configureCompose(project: Project) {
    val useCompose = with(project.path) {
        contains(":ui") ||
            contains(Regex(pattern = ":common-ui\$")) || // shared Composable UI component modules
            contains(":common:ui-charts") ||
            contains(Regex(pattern = ":presentation\$")) ||
            contains(Regex(pattern = ":app\$")) || // TODO: [REDACTED_JIRA]
            contains(Regex(pattern = ":features:rating:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:markets:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:feed:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:manage-tokens:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:txhistory:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:promo-banners:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:marketing:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:for-you:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:earn:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:tangempay:main:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:money-account:main:api\$")) || // provides Composable function
            contains(Regex(pattern = ":features:call-protection:api\$")) || // provides Composable function
            contains(Regex(pattern = ":store:features:ad-offer:api\$")) || // provides Composable function
            contains(Regex(pattern = ":impl\$")) &&
                !contains(":core:analytics") &&
                !contains(":core:biometric-auth") &&
                !contains(":core:navigation") &&
                !contains(":spend:push-provisioning") &&
                !contains(":store:features:ad-offer") &&
                !contains(":store:features:shop")
    }

    buildFeatures.compose = useCompose

    if (useCompose) {
        project.plugins.apply(project.findPlugin("kotlin-compose-compiler").pluginId)
    }
}