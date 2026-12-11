plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.allservices.impl"
}

dependencies {
    /** Project - API */
    api(projects.features.allServices.api)

    /** Common */

    /** Core */
    implementation(projects.core.abTests)
    implementation(projects.core.analytics)
    implementation(projects.core.configToggles)
    implementation(projects.core.decompose)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)

    /** Features */
    implementation(projects.features.introduction.api)
    implementation(projects.features.welcome.api)
    implementation(projects.features.jointAccount.api)
    implementation(projects.features.account.api)
    implementation(projects.features.feed.api)
    implementation(projects.features.collectibles.api)
    implementation(projects.features.polymarket.api)
    implementation(projects.features.hotWallet.api)
    implementation(projects.features.tangempay.onboarding.api)

    /** Domain */
    implementation(projects.domain.common)
    implementation(projects.domain.wallets)
    implementation(projects.domain.earn)
    implementation(projects.domain.models)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.lifecycle.compose)

    /** DI */
    implementation(deps.decompose)
    implementation(deps.decompose.ext.compose)
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Other */
    implementation(deps.androidx.annotation)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(tangemDeps.hot.core)
}