plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.jointaccount.api"
}

dependencies {
    /** Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    implementation(projects.core.remote)
    api(projects.core.ui)
    implementation(projects.core.res)

    /** Domain */
    api(projects.domain.jointAccount)
    api(projects.domain.models)

    /** Common */
    api(projects.common.ui)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.runtime)
    implementation(deps.compose.ui)

    /** Other */
    api(deps.hilt.android)
    api(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization)

    /** Tests */
    testImplementation(projects.test.core)
}