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
    namespace = "com.tangem.features.feed.earn.impl"
}

dependencies {
    /* Project - API */
    implementation(projects.features.feed.api)
    implementation(projects.features.promoBanners.api)
    implementation(projects.features.commonFeatures.api)
    implementation(projects.features.earn.api)
    implementation(projects.features.earn.product.api)
    implementation(projects.features.staking.api)
    implementation(projects.features.tokendetails.api)
    implementation(projects.features.yieldSupply.api)

    /* Project - Domain */
    implementation(projects.domain.appCurrency)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.balanceHiding)
    implementation(projects.domain.common)
    implementation(projects.domain.earn)
    implementation(projects.domain.models)
    implementation(projects.domain.markets.models)
    implementation(projects.domain.search)
    implementation(projects.domain.staking)
    implementation(projects.domain.tokens.models)
    implementation(projects.domain.wallets)
    implementation(projects.domain.yieldSupply)
    implementation(projects.domain.yieldSupply.models)

    /* Project - Core */
    implementation(projects.core.analytics)
    implementation(projects.core.decompose)
    api(projects.core.navigation)
    implementation(projects.core.pagination)
    implementation(projects.core.remote)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)

    /* Project - Common */
    implementation(projects.common.ui)
    implementation(projects.common.uiMarkets)

    /* Project - Libs */
    implementation(projects.libs.blockchainSdk)
    implementation(tangemDeps.blockchain)

    /* Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.ui.utils)
    implementation(deps.lifecycle.compose)

    /* Other */
    implementation(deps.androidx.appCompat)
    implementation(deps.arrow.core)
    implementation(deps.decompose)
    implementation(deps.decompose.ext.compose)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.haze)

    /* DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(projects.common.test)
    testImplementation(projects.domain.staking.models)
}