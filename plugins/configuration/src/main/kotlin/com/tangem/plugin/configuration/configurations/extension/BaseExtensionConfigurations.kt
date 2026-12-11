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

/**
 * A module opts into Compose by applying the `kotlin-compose-compiler` plugin; the Kotlin plugin does not turn on
 * AGP's `buildFeatures.compose`, so it is enabled here to follow it.
 */
internal fun BaseExtension.configureCompose(project: Project) {
    project.pluginManager.withPlugin(project.findPlugin("kotlin-compose-compiler").pluginId) {
        buildFeatures.compose = true
    }
}