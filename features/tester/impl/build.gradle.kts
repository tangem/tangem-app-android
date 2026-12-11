plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

android {
    namespace = "com.tangem.feature.tester.impl"
}

dependencies {
    /** AndroidX */
    implementation(deps.androidx.activity)
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.androidx.core)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.accompanist.systemUiController)
    implementation(deps.compose.material3)
    implementation(deps.compose.navigation)
    implementation(deps.compose.navigation.hilt)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.ui.utils)

    /** DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /** Domain modules */
    api(projects.domain.account)
    api(projects.domain.common)
    api(projects.domain.feedback)
    api(projects.domain.markets)
    api(projects.domain.settings)
    api(projects.domain.wallets)
    implementation(projects.domain.hotWallet)
    implementation(projects.domain.account.status)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.demo)
    implementation(projects.domain.demo.models)
    implementation(projects.domain.dynamicAddresses)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.legacy)
    implementation(projects.domain.markets.models)
    implementation(projects.domain.models)
    implementation(projects.domain.moneyAccount)
    implementation(projects.domain.nft)
    implementation(projects.domain.notifications)
    implementation(projects.domain.offramp)
    implementation(projects.domain.polymarket)
    implementation(projects.domain.socialLogin)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.tokens)
    implementation(projects.domain.transaction)
    implementation(projects.domain.walletManager)
    runtimeOnly(projects.domain.card)
    runtimeOnly(projects.domain.manageTokens)

    /** Data */
    api(projects.data.common)

    /** Other libraries */
    api(deps.kotlin.immutable.collections)
    api(deps.kotlin.serialization)
    implementation(deps.arrow.core)
    implementation(deps.decompose)
    implementation(deps.haze)
    implementation(deps.kotlin.coroutines)
    implementation(deps.androidx.core.ktx)
    implementation(deps.androidx.datastore.core)
    implementation(deps.kotlin.datetime)

    /** Core modules */
    api(projects.core.configToggles)
    implementation(projects.core.analytics)
    implementation(projects.core.local)
    implementation(projects.core.remote)
    implementation(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    api(projects.core.utils)
    implementation(projects.core.pagination)
    implementation(projects.grow.datasource)
    implementation(projects.store.datasource)

    /** Feature Apis */
    api(projects.features.storiesV2.api)
    api(projects.features.survey.api)
    api(projects.features.tester.api)
    implementation(projects.features.collectibles.api)
    implementation(projects.features.commonFeatures.api)
    implementation(projects.features.earn.api)
    implementation(projects.features.earn.flow.api)
    implementation(projects.features.earn.impl)
    implementation(projects.features.earn.product.api)
    implementation(projects.features.hotWallet.api)
    implementation(projects.features.pushNotifications.api)
    implementation(projects.features.polymarket.impl)
    implementation(projects.store.features.adOffer.api)

    /* SDK */
    implementation(tangemDeps.blockchain)

    /** Other modules */
    api(projects.libs.blockchainSdk)
    implementation(projects.common)
    implementation(projects.common.ui)
    implementation(projects.common.uiCharts)
    implementation(projects.libs.auth)
    implementation(projects.libs.crypto)
    implementation(projects.domain.staking)

    /** Tests */
    testImplementation(projects.test.core)
}