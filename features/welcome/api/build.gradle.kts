plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.welcome.api"
}

dependencies {
    /** Core */
    api(projects.core.analytics.models)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    api(projects.domain.common)

    /** Other */
    runtimeOnly(deps.room.runtime)
}