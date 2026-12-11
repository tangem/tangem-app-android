plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.jointaccount.impl"
}

dependencies {
    /** Core */
    api(projects.core.decompose)
    api(projects.core.utils)
    implementation(projects.core.analytics)
    implementation(projects.core.configToggles)
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)

    /** Api */
    api(projects.features.jointAccount.api)

    /** Common */
    implementation(projects.common)
    implementation(projects.common.ui)

    /** Features */
    implementation(projects.features.commonFeatures.api)
    implementation(projects.features.introduction.api)
    implementation(projects.features.onboardingV2.api)
    implementation(projects.features.pushNotifications.api)
    implementation(projects.features.wallet.api)
    implementation(projects.features.usedesk.api)

    /** Domain */
    implementation(projects.domain.account)
    implementation(projects.domain.appsflyer)
    implementation(projects.domain.account.status)
    implementation(projects.domain.common)
    implementation(projects.domain.jointAccount)
    implementation(projects.domain.models)
    implementation(projects.domain.notifications)
    implementation(projects.domain.notifications.models)
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.wallets)

    /** SDK */
    implementation(projects.libs.blockchainSdk)
    implementation(tangemDeps.blockchain)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.decompose.ext.compose)

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Other */
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.appCompat)
    implementation(deps.arrow.core)
    implementation(deps.decompose)
    implementation(deps.haze)
    implementation(deps.jodatime)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.lifecycle.compose)

    /** Tests */
    testImplementation(projects.common.test)
    testImplementation(projects.core.remote)
    testImplementation(projects.domain.appCurrency.models)
    testImplementation(projects.domain.core)
    testImplementation(projects.domain.wallets.models)
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
}