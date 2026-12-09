plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.data.earn.vault"
}

dependencies {

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.datetime)
    implementation(deps.kotlin.serialization)
    // endregion

    // region Other libraries
    implementation(deps.androidx.datastore.core)
    implementation(deps.arrow.core)
    implementation(tangemDeps.blockchain)
    // endregion

    // region DI
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)
    // endregion

    // region Core
    implementation(projects.core.local)
    implementation(projects.core.remote)
    implementation(projects.core.utils)
    // endregion

    // region Grow
    implementation(projects.grow.datasource)
    // endregion

    // region Data
    implementation(projects.data.transaction)
    // endregion

    // region Domain
    api(projects.domain.earnVault)
    implementation(projects.domain.common)
    implementation(projects.domain.earnVault.models)
    implementation(projects.domain.models)
    implementation(projects.domain.transaction.models)
    implementation(projects.domain.walletManager)
    // endregion

    // region Tests
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    // endregion
}