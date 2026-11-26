plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.disclaimer.api"
}

dependencies {

    /* Project - Core */
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)

    /* Common */
    api(projects.common.routing)
}