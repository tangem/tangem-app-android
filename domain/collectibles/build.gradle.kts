plugins {
    alias(deps.plugins.kotlin.jvm)
    id("configuration")
}

dependencies {

    // region Other libraries
    api(deps.arrow.core)
    implementation(deps.hilt.core)
    // endregion

    // region Core
    api(projects.core.error)
    api(projects.core.pagination)
    api(projects.core.utils)
    // endregion

    // region Domain models
    api(projects.domain.core)
    api(projects.domain.models)
    api(projects.domain.collectibles.models)
    api(projects.domain.feedback.models)
    api(projects.domain.models)
    implementation(projects.domain.common)
    // endregion

    // region Tangem SDK (derivation path types)
    api(tangemDeps.card.core)
    // endregion

    // region Tests
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(deps.kotlin.coroutines)
    // endregion
}