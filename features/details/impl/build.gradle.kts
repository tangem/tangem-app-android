plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.details.impl"
}
dependencies {

    /* Project - API */
    api(projects.features.details.api)
    api(projects.features.onboardingV2.api)
    api(projects.features.wallet.api)
    implementation(projects.features.introduction.api)
    implementation(projects.features.welcome.api)
    implementation(projects.features.addressBook.api)
    implementation(projects.features.disclaimer.api)
    implementation(projects.features.tangempay.onboarding.api)
    implementation(projects.features.usedesk.api)
    implementation(projects.features.walletSettings.api)
    implementation(projects.features.walletconnect.api)
    implementation(projects.store.features.appSettings.api)

    /* Project - Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.utils)
    implementation(projects.core.ui)
    implementation(projects.core.res)

    /* Common */
    implementation(projects.common.ui)

    /* Project - Domain */
    api(projects.domain.card)
    api(projects.domain.feedback)
    api(projects.domain.tangempay)
    api(projects.domain.walletConnect)
    api(projects.domain.wallets)
    implementation(projects.domain.common)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.models)
    runtimeOnly(projects.domain.appCurrency)
    runtimeOnly(projects.domain.balanceHiding)
    runtimeOnly(projects.domain.tokens)

    /* SDK */
    // TODO: For TangemError model, should be removed after card domain scanning refactoring
    implementation(tangemDeps.card.core)

    /* AndroidX */
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.lifecycle.compose)

    /* Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.animation)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.material3)
    implementation(deps.compose.coil)
    implementation(deps.compose.reorderableV2)

    /* DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /* Other */
    implementation(deps.arrow.core)
    implementation(deps.decompose)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)

    /* Test */
    testImplementation(projects.test.core)
}