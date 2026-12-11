plugins {
    alias(deps.plugins.kotlin.jvm)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

dependencies {
    api(projects.core.analytics)
    api(projects.core.local)
    api(projects.core.remote)
    api(projects.core.utils)
    api(projects.domain.core)
    api(deps.arrow.core)
    api(deps.kotlin.coroutines)

    api(deps.androidx.datastore.core)
    implementation(deps.kotlin.serialization)
    implementation(deps.kotlin.serialization.core)
    api(deps.test.coroutine)
    api(deps.test.junit5)
    api(deps.test.mockk)
    api(deps.test.truth)
    api(deps.test.turbine)
    api(deps.moshi)
    implementation(deps.moshi.kotlin)
    api(deps.kotlin.serialization)
    implementation(deps.okHttp)
    implementation(deps.retrofit)
    implementation(deps.jodatime)
    testImplementation(deps.okio)
}