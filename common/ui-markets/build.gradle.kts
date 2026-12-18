plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    id("configuration")
}

android {
    namespace = "com.tangem.common.ui.markets"
}

dependencies {

    // region Kotlin
    api(deps.kotlin.coroutines)
    api(deps.kotlin.immutable.collections)
    // endregion

    // region Compose
    api(deps.compose.foundation)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui.utils)
    // endregion

    // region Other libraries
    implementation(deps.androidx.annotation)
    implementation(deps.arrow.core)
    implementation(deps.haze)
    implementation(deps.hilt.android)
    // endregion

    // region Project - Core
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    implementation(projects.core.res)
    api(projects.core.utils)
    // endregion

    // region Project - Common
    api(projects.common.uiCharts)
    implementation(projects.common.ui)
    // endregion

    // region Project - Domain
    api(projects.domain.appCurrency.models)
    api(projects.domain.models)
    api(projects.domain.tokens)
    implementation(projects.domain.onramp.models)
    implementation(projects.domain.staking)
    implementation(projects.domain.tokens.models)
    // endregion

    // region Project - Features
    implementation(projects.features.jointAccount.api)
    implementation(projects.features.staking.api)
    implementation(projects.features.onramp.api)
    implementation(projects.features.send.api)
    implementation(projects.features.swap.api)
    implementation(projects.features.yieldSupply.api)
    // endregion

    // region Test
    testImplementation(deps.test.coroutine)
    testImplementation(deps.test.junit5)
    testImplementation(deps.test.mockk)
    testImplementation(deps.test.truth)
    testImplementation(projects.common.test)
    testImplementation(projects.domain.core)
    testImplementation(tangemDeps.blockchain)
    // endregion
}