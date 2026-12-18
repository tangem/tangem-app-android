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
    namespace = "com.tangem.features.moneyaccount.main.impl"
}

dependencies {
    /** Common */

    /** Core */
    implementation(projects.core.analytics)
    api(projects.core.decompose)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)

    /** Domain */
    implementation(projects.domain.account)
    implementation(projects.domain.account.status)
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.models)
    implementation(projects.domain.moneyAccount)
    implementation(projects.domain.moneyAccount.models)
    implementation(projects.domain.tangempay.models)
    implementation(projects.domain.wallets)
    implementation(projects.domain.wallets.models)

    /** Features api */
    implementation(projects.features.moneyAccount.main.api)
    implementation(projects.features.kyc.api)
    implementation(projects.features.tangempay.details.api)
    implementation(projects.features.moneyAccount.details.api)
    implementation(projects.features.tangempay.onboarding.api)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)

    /** Other */
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.decompose)
    implementation(deps.decompose.ext.compose)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.lifecycle.compose)

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(deps.kotlin.immutable.collections)
}