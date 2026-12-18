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
    namespace = "com.tangem.feature.swap.presentation"
}
dependencies {
    /** Api */
    api(projects.features.approval.api)
    api(projects.features.commonFeatures.api)
    api(projects.features.send.api)
    api(projects.features.swap.api)
    api(projects.features.swap.domain)
    implementation(projects.features.jointAccount.api)
    implementation(projects.features.marketing.api)
    implementation(projects.features.onramp.api)
    implementation(projects.features.send.impl)
    implementation(projects.features.tangempay.details.api)
    implementation(projects.features.txhistory.api)
    implementation(projects.features.stories.api)
    implementation(projects.features.tokendetails.api)
    implementation(projects.features.wallet.api)

    /** Core modules */
    api(projects.core.analytics)
    api(projects.core.configToggles)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    implementation(projects.core.res)
    api(projects.core.utils)
    implementation(projects.core.error)
    implementation(projects.core.remote)
    api(projects.common.ui)

    /** Data modules */
    implementation(projects.data.common)

    /** Domain modules **/
    api(projects.domain.account.status)
    implementation(projects.domain.appsflyer)
    api(projects.domain.appCurrency)
    api(projects.domain.appCurrency.models)
    api(projects.domain.balanceHiding)
    api(projects.domain.express.models)
    api(projects.domain.feedback)
    api(projects.domain.legacy)
    api(projects.domain.models)
    api(projects.domain.settings)
    api(projects.domain.stories)
    api(projects.domain.swap)
    api(projects.domain.swap.models)
    api(projects.domain.tokens)
    api(projects.domain.transaction)
    api(projects.domain.transaction.models)
    api(projects.domain.txhistory)
    api(projects.domain.tangempay)
    api(projects.domain.wallets)
    implementation(projects.domain.account)
    implementation(projects.domain.balanceHiding.models)
    implementation(projects.domain.collectibles)
    implementation(projects.domain.core)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.marketing.models)
    implementation(projects.domain.markets.models)
    implementation(projects.domain.mcp)
    implementation(projects.domain.mcp.models)
    implementation(projects.domain.moneyAccount)
    implementation(projects.domain.polymarket)
    implementation(projects.domain.quotes)
    implementation(projects.domain.stories.models)
    implementation(projects.domain.txhistory.models)
    implementation(projects.domain.tangempay.models)
    runtimeOnly(projects.domain.staking)

    /** AndroidX */
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)

    /** Compose */
    api(deps.compose.coil)
    api(deps.compose.foundation)
    api(deps.decompose.ext.compose)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.constraintLayout)

    /** Libs */
    implementation(projects.libs.blockchainSdk)
    implementation(projects.libs.crypto)

    /** Common */
    implementation(projects.common)
    implementation(projects.domain.onramp.models)
    implementation(projects.domain.tokens.models)
    implementation(projects.domain.wallets.models)
    implementation(projects.domain.common)

    /** Other libraries */
    api(deps.arrow.core)
    api(deps.kotlin.coroutines)
    api(deps.kotlin.immutable.collections)
    implementation(deps.jodatime)
    implementation(deps.kotlin.serialization)

    /** Tangem libs */
    api(tangemDeps.blockchain)

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Test */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(projects.domain.demo)
    testImplementation(tangemDeps.hot.core)
}