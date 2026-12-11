plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.feature.pushnotifications.impl"
}

dependencies {
    /** AndroidX */
    implementation(deps.androidx.activity.compose)

    /** Compose */
    implementation(deps.compose.material3)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.foundation)
    implementation(deps.lifecycle.compose)

    /** Other dependencies */
    implementation(deps.arrow.core)
    implementation(deps.kotlin.immutable.collections)

    /** Core modules */
    implementation(projects.core.decompose)
    api(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.analytics)
    implementation(projects.core.utils)
    implementation(projects.core.abTests)

    /** Common modules */
    implementation(projects.common.ui)

    /** Domain module */
    implementation(projects.domain.settings)
    implementation(projects.domain.notifications)
    implementation(projects.domain.pushNotificationPreferences)
    implementation(projects.domain.common)
    implementation(projects.domain.models)
    implementation(projects.domain.wallets)

    /** Feature modules */
    implementation(projects.features.pushNotifications.api)
    implementation(projects.features.introduction.api)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.androidx.appCompat)
    implementation(deps.decompose)
    implementation(deps.kotlin.coroutines)
    ksp(deps.hilt.compiler)

    /** Test */
    testImplementation(projects.test.core)
    testImplementation(deps.kotlin.coroutines)
}