
plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.ksp)
    id("configuration")
}

android {
    namespace = "com.example.data.managetokens"
}

dependencies {
    implementation(projects.core.remote)

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    // endregion

    // region Other libraries
    implementation(deps.arrow.core)
    implementation(deps.moshi)
    // endregion

    // region Tangem SDKs
    implementation(tangemDeps.blockchain)
    implementation(tangemDeps.card.core)
    // endregion

    // region DI
    implementation(deps.hilt.core)
    ksp(deps.hilt.compiler)
    // endregion

    // region Project - Core
    implementation(projects.core.local)
    implementation(projects.store.datasource)
    api(projects.core.utils)
    implementation(projects.core.pagination)
    // endregion

    // region Project - Data
    api(projects.data.common)
    runtimeOnly(projects.data.tokens)
    // endregion

    // region Project - Domain
    api(projects.domain.common)
    api(projects.domain.manageTokens)
    implementation(projects.domain.card)
    implementation(projects.domain.jointAccount)
    implementation(projects.domain.models)
    implementation(projects.domain.wallets)
    runtimeOnly(projects.domain.account)
    // endregion

    // region Project - Domain models
    implementation(projects.domain.manageTokens.models)
    // endregion

    // region Project - Libs
    api(projects.libs.blockchainSdk)
    implementation(projects.libs.crypto)
    // endregion

    // region Tests
    testImplementation(projects.common.test)
    testImplementation(projects.test.core)
    testImplementation(tangemDeps.hot.core)
    // endregion
}