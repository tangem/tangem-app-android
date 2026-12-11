plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.forceupdate.impl"
}

dependencies {
    /* AndroidX */
    implementation(deps.androidx.activity.compose)
    implementation(deps.lifecycle.compose)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.material3)

    /** Core modules */
    implementation(projects.core.analytics)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)
    implementation(projects.core.navigation)
    implementation(projects.core.decompose)

    /** Feature modules */
    implementation(projects.features.forceUpdate.api)

    /** Domain modules */
    implementation(projects.domain.appUpdate)
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.androidx.appCompat)
    implementation(deps.decompose)
    implementation(deps.kotlin.coroutines)
    ksp(deps.hilt.compiler)

    /** Tests */
    testImplementation(projects.test.core)
}