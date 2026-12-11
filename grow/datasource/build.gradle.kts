plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    alias(deps.plugins.ksp)
    id("configuration")
}

android {
    namespace = "com.tangem.grow.datasource"
}

dependencies {
    api(deps.moshi)
    ksp(deps.moshi.kotlin.codegen)
    api(deps.retrofit)
    api(deps.jodatime)
    api(deps.androidx.datastore)
    api(deps.kotlin.coroutines)
    api(deps.kotlin.serialization)
    api(deps.okHttp)
    api(deps.okio)

    implementation(deps.androidx.annotation)
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    implementation(tangemDeps.card.core)

    implementation(projects.libs.auth)

    api(projects.core.local)
    api(projects.core.remote)
    api(projects.core.socket)
    ksp(projects.core.socket.processor)
    api(projects.core.utils)
    api(projects.domain.models)
    implementation(projects.domain.staking.models)

    testImplementation(projects.test.core)
    testImplementation(deps.moshi.kotlin)
}