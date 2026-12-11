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
    namespace = "com.tangem.feature.walletsettings.impl"
}

dependencies {

    /* Project - API */
    api(projects.features.jointAccount.api)
    api(projects.features.wallet.api)
    api(projects.features.walletSettings.api)
    implementation(projects.features.hotWallet.api)
    implementation(projects.features.pushNotifications.api)
    implementation(projects.features.account.api)
    implementation(projects.features.introduction.api)
    implementation(projects.features.manageTokens.api)
    implementation(projects.features.onboardingV2.api)
    implementation(projects.features.pushNotificationSettings.api)
    implementation(projects.features.referral.api)
    implementation(projects.store.features.cardSettings.api)

    /* Project - Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.utils)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.common.ui)

    /* Project - Data */
    implementation(projects.data.account)

    /* Project - Domain */
    api(projects.domain.account)
    implementation(projects.domain.jointAccount)
    api(projects.domain.account.status)
    api(projects.domain.appCurrency)
    api(projects.domain.assetsdiscovery)
    api(projects.domain.balanceHiding)
    implementation(projects.domain.cloudBackup)
    implementation(projects.domain.socialLogin)
    api(projects.domain.nft)
    api(projects.domain.notifications)
    api(projects.domain.wallets)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.card)
    implementation(projects.domain.common)
    implementation(projects.domain.models)
    implementation(projects.domain.notifications.models)
    implementation(projects.domain.txhistory)
    implementation(projects.domain.txhistory.models)
    implementation(projects.domain.wallets.models)

    /* AndroidX */
    implementation(deps.androidx.appCompat)
    implementation(deps.lifecycle.compose)

    /* Compose */
    api(deps.compose.foundation)
    api(deps.decompose.ext.compose)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.material3)
    implementation(deps.compose.reorderableV2)

    /* DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /* Other */
    implementation(deps.arrow.core)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.haze)
    implementation(deps.jodatime)

    /** Tangem libraries */
    implementation(tangemDeps.hot.core)
    implementation(tangemDeps.card.core)

    /* Test */
    testImplementation(projects.domain.core)
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
}