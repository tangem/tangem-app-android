plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.feature.referral.presentation"
}

dependencies {
    /** Api */
    api(projects.features.referral.api)
    api(projects.features.commonFeatures.api)
    api(projects.features.referral.domain)
    implementation(projects.features.wallet.api)

    /** Core modules */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.utils)
    implementation(projects.core.res)
    implementation(projects.core.ui)
    implementation(projects.common.ui)
    implementation(projects.common)
    implementation(projects.core.configToggles)
    implementation(projects.core.local)

    /** AndroidX */
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui.tooling)

    /** Domain */
    api(projects.domain.account.status)
    api(projects.domain.appCurrency)
    api(projects.domain.balanceHiding)
    api(projects.domain.demo)
    api(projects.domain.wallets)
    implementation(projects.domain.account)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.card)
    implementation(projects.domain.models)
    implementation(projects.domain.wallets.models)

    /** Other libraries */
    api(deps.decompose.ext.compose)
    api(deps.kotlin.coroutines)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(projects.common.test)
    testImplementation(projects.domain.core)
    testImplementation(projects.domain.demo.models)
    testImplementation(tangemDeps.blockchain)
    testImplementation(tangemDeps.card.core)
}