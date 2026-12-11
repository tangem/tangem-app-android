plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.store.features.appsettings.impl"
}

dependencies {
    /* Api */
    api(projects.store.features.appSettings.api)

    /* Project - Core */
    implementation(projects.core.analytics)
    implementation(projects.core.decompose)
    implementation(projects.core.decompose.ui)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)

    /* Project - Domain */
    implementation(projects.domain.appCurrency)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.appTheme)
    implementation(projects.domain.appTheme.models)
    implementation(projects.domain.balanceHiding)
    implementation(projects.domain.balanceHiding.models)
    implementation(projects.domain.card)
    implementation(projects.domain.common)
    implementation(projects.domain.models)
    implementation(projects.domain.settings)
    implementation(projects.domain.wallets)

    /* Project - Libs */
    implementation(projects.libs.tangemSdkApi)
    implementation(tangemDeps.card.core)
    implementation(tangemDeps.hot.core)

    /* AndroidX */
    implementation(deps.androidx.annotation)
    implementation(deps.lifecycle.compose)

    /* Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)

    /* Other libraries */
    implementation(deps.arrow.core)
    implementation(deps.decompose.ext.compose)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)

    /* DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /* Test */
    testImplementation(projects.test.core)
}