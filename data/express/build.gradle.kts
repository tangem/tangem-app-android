plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    alias(deps.plugins.ksp)
    id("configuration")
}

android {
    namespace = "com.tangem.data.express"
}

dependencies {
    implementation(projects.core.analytics)
    api(projects.core.analytics.models)
    implementation(projects.core.configToggles)
    implementation(projects.core.local)
    implementation(projects.core.remote)

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization.core)
    // endregion

    // region Other libraries
    api(deps.moshi)
    ksp(deps.moshi.kotlin.codegen)
    implementation(deps.arrow.core)
    implementation(deps.androidx.datastore.base)
    implementation(deps.androidx.datastore.core)
    // endregion

    // region DI
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)
    // endregion

    // region Core
    implementation(projects.grow.datasource)
    implementation(projects.store.datasource)
    api(projects.core.utils)
    // endregion

    // region Data
    implementation(projects.data.common)
    // endregion

    // region Domain
    api(projects.domain.common)
    api(projects.domain.express)
    api(projects.domain.express.models)
    implementation(projects.domain.core)
    implementation(projects.domain.models)
    // endregion

    // region Tests
    testImplementation(projects.test.core)
    // endregion
}