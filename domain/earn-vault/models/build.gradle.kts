plugins {
    alias(deps.plugins.kotlin.jvm)
    id("configuration")
}

dependencies {

    // region Kotlin
    api(deps.kotlin.datetime)
    // endregion

    // region Domain models
    api(projects.domain.models)
    api(projects.domain.transaction.models)
    // endregion
}