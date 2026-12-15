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
    namespace = "com.tangem.features.hotwallet.impl"
}
dependencies {
    /** Api */
    api(projects.features.hotWallet.api)
    api(projects.features.onboardingV2.api)
    api(projects.features.pushNotifications.api)
    implementation(projects.features.storiesV2.api)
    implementation(projects.features.welcome.api)
    implementation(projects.features.details.api)
    implementation(projects.features.disclaimer.api)
    implementation(projects.features.introduction.api)
    implementation(projects.features.wallet.api)

    /** Core modules */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    api(projects.core.utils)
    implementation(projects.core.res)

    /** Domain */
    implementation(projects.domain.account)
    api(projects.domain.assetsdiscovery)
    implementation(projects.domain.appsflyer)
    api(projects.domain.card)
    api(projects.domain.common)
    api(projects.domain.hotWallet)
    api(projects.domain.settings)
    api(projects.domain.socialLogin)
    api(projects.domain.wallets)
    implementation(projects.domain.cloudBackup)
    implementation(projects.domain.models)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.tangempay.models)
    implementation(projects.domain.tokens)
    implementation(projects.domain.wallets.models)

    /** Data */
    implementation(projects.data.cloudBackup)

    /** Common */
    implementation(projects.common.google)
    runtimeOnly(projects.common.ui)

    /** Libs */
    implementation(projects.libs.tangemSdkApi)

    /** Tangem libraries */
    api(tangemDeps.hot.core)
    implementation(tangemDeps.card.core)
    implementation(tangemDeps.card.android) {
        exclude(module = "joda-time")
    }
    runtimeOnly(tangemDeps.hot.android)

    /** AndroidX libraries */
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)

    /** Compose libraries */
    api(deps.compose.animation)
    implementation(deps.compose.material3)
    implementation(deps.compose.foundation)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.lottie)
    implementation(deps.lottie.compose)
    implementation(deps.decompose.ext.compose)
    implementation(deps.androidx.activity.compose)

    /** Other libraries */
    api(deps.kotlin.coroutines)
    api(deps.kotlin.immutable.collections)
    implementation(deps.arrow.core)
    implementation(deps.arrow.fx)
    implementation(deps.kotlin.serialization)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.jodatime)
    ksp(deps.hilt.compiler)

    /** Test */
    testImplementation(projects.test.core)
}