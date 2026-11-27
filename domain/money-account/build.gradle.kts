plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.domain.moneyaccount"
}

dependencies {

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    // endregion

    // region Other libraries
    implementation(deps.arrow.core)
    // endregion

    // region Core modules
    api(projects.core.analytics)
    api(projects.core.analytics.models)
    api(projects.core.utils)
    // endregion

    // region Domain
    api(projects.domain.account)
    api(projects.domain.core)
    api(projects.domain.networks)
    api(projects.domain.quotes)
    api(projects.domain.tangempay)
    // endregion

    // region Feature api
    implementation(projects.features.tangempay.details.api)
    // endregion

    // region Domain models
    api(projects.domain.models)
    api(projects.domain.moneyAccount.models)
    api(projects.domain.tangempay.models)
    // endregion

    // region Tests
    testImplementation(deps.test.coroutine)
    testImplementation(deps.test.junit5)
    testImplementation(deps.test.mockk)
    testImplementation(deps.test.truth)
    testImplementation(tangemDeps.card.core)
    testImplementation(projects.domain.common)
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    // endregion
}