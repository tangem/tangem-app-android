plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.data.transaction"
}
dependencies {
    implementation(projects.core.remote)

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization)
    // endregion

    // region Other libraries
    implementation(deps.androidx.core.ktx)
    implementation(deps.arrow.core)
    implementation(deps.retrofit)
    // endregion

    // region Tangem SDKs
    api(tangemDeps.blockchain)
    // endregion

    // region DI
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)
    // endregion

    // region Core
    implementation(projects.store.datasource)
    api(projects.core.utils)
    // endregion

    // region Grow
    implementation(projects.grow.datasource)
    // endregion

    // region Common
    api(projects.data.common)
    // endregion

    // region Domain
    api(projects.domain.models)
    api(projects.domain.transaction)
    api(projects.domain.walletManager)
    implementation(projects.domain.demo)
    // endregion

    // region Domain models
    api(projects.domain.wallets.models)
    implementation(projects.domain.demo.models)
    implementation(projects.domain.transaction.models)
    // endregion

    // region Libs
    api(projects.libs.blockchainSdk)
    implementation(projects.libs.auth)
    implementation(projects.libs.crypto)
    // endregion

    // region tests
    testImplementation(deps.okHttp)
    testImplementation(deps.okio)
    testImplementation(deps.test.coroutine)
    testImplementation(deps.test.junit5)
    testImplementation(deps.test.mockk)
    testImplementation(deps.test.truth)
    testImplementation(projects.test.core)
    // endregion
}