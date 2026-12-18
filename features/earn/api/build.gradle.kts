plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    id("configuration")
}

android {
    namespace = "com.tangem.features.earn.api"
}

dependencies {
    /** Core */
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    implementation(projects.core.res)

    /** Domain */
    api(projects.domain.core)
    api(projects.domain.models)

    /** Kotlin */
    api(deps.kotlin.coroutines)
    api(deps.kotlin.immutable.collections)

    /** Compose */
    implementation(deps.compose.material3)
    implementation(deps.compose.ui.tooling)

    /** Tests */
    testImplementation(projects.test.core)
}