plugins {
    alias(deps.plugins.kotlin.jvm)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

dependencies {

    // region Kotlin
    api(deps.kotlin.serialization)
    // endregion

    // region Other libraries
    api(deps.arrow.core)
    api(deps.jodatime)
    // endregion

    // region Core modules
    api(projects.core.error)
    // endregion

    // region Tangem SDK (derived public keys types for VA activation)
    api(tangemDeps.card.core)
    // endregion

    // region Domain models
    api(projects.domain.models)
    // endregion

    // region Tests
    testImplementation(projects.test.core)
    // endregion
}