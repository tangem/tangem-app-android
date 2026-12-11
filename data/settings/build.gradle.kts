
plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.data.settings"
}

dependencies {

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    // endregion

    // region Others dependencies
    implementation(deps.androidx.core)
    implementation(deps.androidx.datastore)
    // endregion

    // region DI
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)
    // endregion

    // region Core modules
    implementation(projects.core.local)
    implementation(projects.store.datasource)
    api(projects.core.utils)
    // endregion

    // region Domain
    api(projects.domain.settings)
    // endregion

    // region Test
    testImplementation(projects.test.core)
    testImplementation(deps.moshi)
    // endregion
}
