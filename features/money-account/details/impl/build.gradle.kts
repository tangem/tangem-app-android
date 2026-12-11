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
    namespace = "com.tangem.features.moneyaccount.details.impl"
}

dependencies {
    /** Core */
    implementation(projects.core.analytics)
    implementation(projects.core.configToggles)
    implementation(projects.core.decompose)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)

    /** Common */

    /** Domain */
    implementation(projects.domain.balanceHiding)
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.models)
    implementation(projects.domain.moneyAccount)
    api(projects.domain.moneyAccount.models)
    implementation(projects.domain.txhistory)
    implementation(projects.domain.txhistory.models)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.tangempay.models)
    implementation(projects.domain.wallets)

    /** Features */
    implementation(projects.features.moneyAccount.details.api)
    implementation(projects.features.tangempay.commonUi)
    implementation(projects.features.tangempay.details.api)
    implementation(projects.features.tokenRecieve.api)
    implementation(projects.features.txhistory.api)
    implementation(projects.features.yieldSupply.api)
    implementation(projects.features.kyc.api)
    implementation(projects.features.swap.api)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.decompose.ext.compose)

    /** Other */
    implementation(deps.androidx.annotation)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)
    implementation(tangemDeps.blockchain)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.appCompat)
    implementation(deps.haze)
    implementation(deps.kotlin.coroutines)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)
    ksp(deps.hilt.compiler)

    /** Tests */
    testImplementation(projects.domain.express.models)
    testImplementation(projects.domain.jointAccount)
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
}