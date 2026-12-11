plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.domain.tangempay"
}

dependencies {

    // region Kotlin
    api(deps.kotlin.coroutines)
    // endregion

    // region Other libraries
    api(deps.arrow.core)
    api(deps.jodatime)
    // endregion

    // region Core modules
    api(projects.core.analytics)
    api(projects.core.error)
    api(projects.core.pagination)
    api(projects.core.utils)
    // endregion

    // region Domain
    api(projects.domain.account)
    api(projects.domain.common)
    api(projects.domain.core)
    api(projects.domain.quotes)
    // endregion

    // region Domain models
    api(projects.domain.models)
    api(projects.domain.tangempay.models)
    implementation(projects.features.tangempay.details.api)
    // endregion

    // region Libs
    implementation(projects.libs.blockchainSdk)
    implementation(tangemDeps.blockchain)
    api(tangemDeps.card.core)
    api(tangemDeps.hot.core)
    // endregion

    // region Runtime
    runtimeOnly(deps.room.runtime)
    // endregion

    // region Tests
    testImplementation(deps.test.coroutine)
    testImplementation(deps.test.junit5)
    testImplementation(deps.test.mockk)
    testImplementation(deps.test.truth)
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    // endregion
}