plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.yield.supply.impl"
}
dependencies {

    /** Feature */
    implementation(projects.features.yieldSupply.api)
    implementation(projects.features.moneyAccount.details.api)
    implementation(projects.features.jointAccount.api)
    implementation(projects.features.send.api)
    implementation(projects.features.marketing.api)
    implementation(projects.features.onramp.api)
    implementation(projects.features.txhistory.api)
    implementation(projects.features.feed.api)
    implementation(projects.features.stories.api)
    implementation(projects.features.tokendetails.api)

    /** Core */
    implementation(projects.core.abTests)
    implementation(projects.core.decompose)
    implementation(projects.core.res)
    implementation(projects.core.ui)
    implementation(projects.core.navigation)
    implementation(projects.core.analytics)
    implementation(projects.core.analytics.models)
    implementation(projects.core.utils)

    /** Compose */
    implementation(tangemDeps.vico.core)
    implementation(tangemDeps.vico.compose)

    /** Common */
    implementation(projects.common.ui)

    /** SDK */
    implementation(tangemDeps.blockchain) {
        exclude(module = "joda-time")
    }

    /** Domain */
    implementation(projects.domain.models)
    implementation(projects.domain.appsflyer)
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.appCurrency)
    implementation(projects.domain.account.status)
    implementation(projects.domain.wallets.models)
    implementation(projects.domain.wallets)
    implementation(projects.domain.tokens.models)
    implementation(projects.domain.tokens)
    implementation(projects.domain.transaction.models)
    implementation(projects.domain.transaction)
    implementation(projects.domain.yieldSupply.models)
    implementation(projects.domain.yieldSupply)
    implementation(projects.domain.jointAccount)
    implementation(projects.domain.stories.models)
    implementation(projects.domain.stories)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.feedback)
    implementation(projects.domain.marketing.models)
    implementation(projects.libs.blockchainSdk)
    implementation(projects.libs.crypto)
    implementation(projects.common)
    implementation(projects.domain.account)
    implementation(projects.domain.onramp.models)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.runtime)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.coil)

    /** Other */
    implementation(deps.decompose)
    implementation(deps.decompose.ext.compose)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.datetime)
    implementation(deps.jodatime)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)
    kapt(deps.hilt.kapt)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(projects.domain.core)
    testImplementation(deps.arrow.core)
    testImplementation(deps.kotlin.coroutines)
    api(deps.kotlin.coroutines)
    api(projects.domain.moneyAccount.models)
    api(projects.domain.networks)
}