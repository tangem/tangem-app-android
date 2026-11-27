plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.tangempay.details.impl"
}

dependencies {
    /** Core */
    api(projects.core.analytics)
    api(projects.core.configToggles)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    api(projects.core.utils)
    implementation(projects.core.abTests)
    implementation(projects.core.analytics.models)
    implementation(projects.core.biometricAuth.api)
    implementation(projects.core.error)
    implementation(projects.core.pagination)

    /** Common */
    implementation(projects.common.ui)
    implementation(projects.common.routing)

    /** Features api */
    api(projects.features.tangempay.details.api)
    implementation(projects.features.tangempay.commonUi)
    implementation(projects.features.tangempay.eligibility.api)
    api(projects.features.tokenRecieve.api)
    implementation(projects.features.tokendetails.api)
    implementation(projects.features.txhistory.api)
    api(projects.features.promoBanners.api)
    implementation(projects.features.kyc.api)
    implementation(projects.features.swap.api)
    implementation(projects.features.tangempay.onboarding.api)
    implementation(projects.features.wallet.api)

    /** Domain */
    api(projects.domain.balanceHiding)
    api(projects.domain.feedback)
    api(projects.domain.models)
    api(projects.domain.moneyAccount)
    api(projects.domain.moneyAccount.models)
    api(projects.domain.tangempay)
    implementation(projects.domain.balanceHiding.models)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.legacy)
    implementation(projects.domain.moneyAccount)
    implementation(projects.domain.transaction)
    implementation(projects.domain.transaction.models)
    implementation(projects.domain.tangempay.models)
    implementation(projects.domain.wallets)
    implementation(projects.domain.wallets.models)
    runtimeOnly(projects.domain.txhistory)

    /** Spend */
    implementation(projects.spend.pushProvisioning.api)

    /** Tangem SDK */
    implementation(tangemDeps.blockchain)
    implementation(projects.libs.blockchainSdk)

    /** Compose */
    api(deps.compose.coil)
    api(deps.compose.foundation)
    implementation(deps.compose.constraintLayout)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.decompose.ext.compose)

    /** AndroidX */
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)

    /** DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /** Other */
    api(deps.kotlin.coroutines)
    implementation(deps.arrow.core)
    implementation(deps.haze)
    implementation(deps.jodatime)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)

    /** Test */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
}