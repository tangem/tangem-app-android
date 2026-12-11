plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.kotlin.serialization)
    id("kotlin-parcelize")
    id("configuration")
}

android {
    namespace = "com.tangem.features.foryou.api"
}

dependencies {
    /** Project - Core */
    api(projects.core.decompose)
    api(projects.core.ui)
    implementation(projects.core.res)
    api(projects.core.utils)

    /** Project - Domain */
    api(projects.domain.models)
    api(deps.kotlin.serialization.core)
    api(deps.kotlin.coroutines)
    api(deps.compose.runtime)
    api(deps.compose.ui)
    api(projects.domain.markets.models)
}