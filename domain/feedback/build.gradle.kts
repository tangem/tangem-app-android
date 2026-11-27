plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.domain.feedback"
}

dependencies {

    // region Other libraries
    api(deps.arrow.core)
    implementation(deps.jodatime)
    // endregion

    // region Core modules
    implementation(projects.core.analytics.models)
    implementation(projects.core.res)
    implementation(projects.core.utils)
    // endregion

    // region Domain
    api(projects.domain.models)
    implementation(projects.domain.tangempay.models)
    // endregion

    // region Domain models
    api(projects.domain.feedback.models)
    // endregion

    // region Tests
    testImplementation(projects.test.core)
    testImplementation(deps.test.coroutine)
    testImplementation(deps.test.junit5)
    testImplementation(deps.test.mockk)
    testImplementation(deps.test.truth)
    // endregion
}