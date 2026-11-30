plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.onboarding.v2.impl"
    // building a credential request goes through android.os.Bundle, which the unit-test android.jar stubs out
    testOptions.unitTests.isReturnDefaultValues = true
}
dependencies {
    /** Api */
    api(projects.features.biometry.api)
    api(projects.features.hotWallet.api)
    api(projects.features.manageTokens.api)
    api(projects.features.onboardingV2.api)
    api(projects.features.pushNotifications.api)
    implementation(projects.features.disclaimer.api)
    implementation(projects.features.introduction.api)
    implementation(projects.features.wallet.api)

    /** Core modules */
    api(projects.core.analytics)
    api(projects.core.analytics.models)
    api(projects.core.configToggles)
    implementation(projects.core.local)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    api(projects.core.utils)

    /** Common */
    api(projects.common.ui)
    implementation(projects.common.routing)
    implementation(projects.common)

    /** Domain */
    api(projects.domain.account)
    implementation(projects.domain.appsflyer)
    api(projects.domain.card)
    implementation(projects.domain.cloudBackup)
    api(projects.domain.common)
    api(projects.domain.feedback)
    api(projects.domain.models)
    api(projects.domain.networks)
    api(projects.domain.onboarding)
    api(projects.domain.settings)
    api(projects.domain.socialLogin)
    api(projects.domain.staking)
    api(projects.domain.tokens)
    api(projects.domain.wallets)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.staking.models)
    implementation(projects.domain.wallets.models)
    runtimeOnly(projects.domain.onramp)
    runtimeOnly(projects.domain.transaction)

    /** Tangem libraries */
    api(tangemDeps.card.core)
    api(projects.libs.tangemSdkApi)
    implementation(tangemDeps.hot.core)
    implementation(tangemDeps.hot.android)
    implementation(tangemDeps.card.android) {
        exclude(module = "joda-time")
    }

    /** AndroidX libraries */
    api(deps.androidx.appCompat)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.credentials)
    implementation(deps.moshi)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)

    /** Compose libraries */
    api(deps.compose.animation)
    api(deps.compose.foundation)
    api(deps.decompose.ext.compose)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.coil)
    implementation(deps.lottie)
    implementation(deps.lottie.compose)
    implementation(deps.androidx.activity.compose)

    /** Other libraries */
    api(deps.kotlin.coroutines)
    api(deps.kotlin.immutable.collections)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.serialization)

    /** DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /** Test */
    testImplementation(projects.test.core)
}