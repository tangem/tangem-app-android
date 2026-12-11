plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    id("configuration")
}

android {
    namespace = "com.tangem.features.tangempay.commonui"
}

dependencies {
    /** Core */
    api(projects.core.ui)
    implementation(projects.core.res)
    api(projects.core.analytics)
    api(projects.core.decompose)

    /** Domain */
    api(projects.domain.tangempay)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.coil)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(projects.domain.models)
    testImplementation(deps.kotlin.immutable.collections)
    testImplementation(deps.arrow.core)
}