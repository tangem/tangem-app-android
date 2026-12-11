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
    namespace = "com.tangem.features.createwalletstart.impl"
}
dependencies {
    /** Api */
    api(projects.features.createWalletStart.api)
    api(projects.features.onboardingV2.api)
    implementation(projects.features.hotWallet.api)
    implementation(projects.features.wallet.api)

    /** Project - Domain */
    api(projects.domain.card)
    implementation(projects.domain.appsflyer)
    api(projects.domain.common)
    api(projects.domain.hotWallet)
    api(projects.domain.settings)
    api(projects.domain.wallets)
    implementation(projects.domain.models)
    implementation(projects.domain.wallets.models)

    /** Core modules */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.utils)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)

    /** Common */
    runtimeOnly(projects.common.ui)

    /** Tangem libraries */
    implementation(tangemDeps.card.core)

    /** AndroidX libraries */
    implementation(deps.lifecycle.runtime.ktx)

    /** Compose libraries */
    api(deps.compose.animation)
    implementation(deps.compose.material3)
    implementation(deps.compose.foundation)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.decompose.ext.compose)

    /** Other libraries */
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.lifecycle.compose)

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Test */
    testImplementation(projects.test.core)
}