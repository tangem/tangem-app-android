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
    namespace = "com.tangem.features.feed.impl"

    packaging {
        resources {
            merges += "paymentrequest.proto"
        }
    }
}
dependencies {
    implementation(projects.core.remote)
    /* Project - API */
    implementation(projects.features.allServices.api)
    api(projects.features.commonFeatures.api)
    api(projects.features.feed.api)
    api(projects.features.feed.search.api)
    api(projects.features.forYou.api)
    api(projects.features.marketing.api)
    implementation(projects.features.collectibles.api)
    implementation(projects.features.earn.api)
    implementation(projects.features.earn.product.api)
    implementation(projects.features.jointAccount.api)
    implementation(projects.features.walletSettings.api)
    implementation(projects.features.account.api)
    implementation(projects.features.referral.api)
    implementation(projects.features.tangempay.onboarding.api)
    implementation(projects.features.tangempay.eligibility.api)
    implementation(projects.features.tokendetails.api)
    implementation(projects.features.wallet.api)
    implementation(projects.features.yieldSupply.api)
    implementation(projects.features.polymarket.api)
    implementation(projects.features.swap.api)

    /* Data */
    implementation(projects.data.common)

    /* Domain */
    api(projects.domain.account.status)
    api(projects.domain.appCurrency)
    api(projects.domain.balanceHiding)
    api(projects.domain.common)
    api(projects.domain.earn)
    api(projects.domain.feedback)
    api(projects.domain.markets)
    api(projects.domain.models)
    api(projects.domain.news)
    api(projects.domain.search)
    api(projects.domain.settings)
    api(projects.domain.staking)
    api(projects.domain.tokens)
    api(projects.domain.wallets)
    api(projects.domain.yieldSupply)
    implementation(projects.domain.account)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.card)
    implementation(projects.domain.collectibles)
    implementation(projects.domain.core)
    implementation(projects.domain.demo)
    implementation(projects.domain.referral)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.tokens.models)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.legacy)
    implementation(projects.domain.polymarket)
    implementation(projects.domain.marketing.models)
    implementation(projects.domain.yieldSupply.models)
    runtimeOnly(projects.domain.manageTokens)
    runtimeOnly(projects.domain.offramp)

    /* Domain models */
    api(projects.domain.markets.models)

    /* Compose */
    api(deps.compose.coil)
    api(deps.compose.foundation)
    api(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.ui.utils)
    implementation(deps.lifecycle.compose)
    implementation(deps.androidx.activity.compose)
    implementation(deps.markdown.composeview)

    /* DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /* Other */
    api(deps.decompose.ext.compose)
    api(deps.kotlin.coroutines)
    api(deps.kotlin.immutable.collections)
    api(deps.kotlin.serialization.core)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.androidx.datastore.core)
    implementation(deps.arrow.core)
    implementation(deps.haze)
    implementation(deps.jodatime)

    /* Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    implementation(projects.core.res)
    api(projects.core.utils)
    implementation(projects.core.abTests)
    implementation(projects.core.configToggles)
    implementation(projects.core.local)
    implementation(projects.core.media)
    implementation(projects.core.media.ui)
    implementation(projects.core.pagination)

    /* Common */
    api(projects.common.ui)
    api(projects.common.uiMarkets)
    implementation(projects.common)
    implementation(projects.common.uiCharts)

    /* Libs */
    api(projects.libs.blockchainSdk)
    implementation(projects.libs.crypto)

    /** Tangem libraries */
    implementation(tangemDeps.blockchain)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(projects.common.test)
    testImplementation(projects.domain.wallets.models)
    testImplementation(tangemDeps.card.core)
}