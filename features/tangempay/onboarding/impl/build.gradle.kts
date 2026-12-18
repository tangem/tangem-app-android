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
    namespace = "com.tangem.features.tangempay.onboarding.impl"
}
dependencies {
    /** Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.utils)
    implementation(projects.core.error)
    implementation(projects.core.decompose.ui)
    implementation(projects.core.media)
    implementation(projects.core.media.ui)
    implementation(projects.core.ui)
    implementation(projects.core.res)

    /** Common */
    implementation(projects.common.ui)

    /** Features api */
    api(projects.features.tangempay.onboarding.api)
    api(projects.features.wallet.api)
    implementation(projects.features.tangempay.commonUi)
    implementation(projects.features.tangempay.details.api)
    implementation(projects.features.tangempay.eligibility.api)
    implementation(projects.features.introduction.api)
    implementation(projects.features.kyc.api)
    implementation(projects.features.moneyAccount.details.api)

    /** Domain */
    api(projects.domain.common)
    api(projects.domain.hotWallet)
    implementation(projects.domain.appsflyer)
    api(projects.domain.tangempay)
    api(projects.domain.tangempay.models)
    api(projects.domain.wallets)
    implementation(projects.domain.wallets.models)
    implementation(projects.domain.models)
    implementation(projects.domain.moneyAccount)

    /** Libs */
    implementation(tangemDeps.hot.core)

    /** Data **/
    runtimeOnly(projects.data.tangempay)

    /** Compose */
    api(deps.compose.foundation)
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
    ksp(deps.hilt.compiler)

    /** Other */
    api(deps.kotlin.coroutines)
    implementation(deps.arrow.core)
    implementation(deps.jodatime)
    implementation(deps.kotlin.serialization.core)

    /** Test */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
}