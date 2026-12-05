plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("kotlin-parcelize")
    id("configuration")
}

android {
    namespace = "com.tangem.features.swap.api"
}

dependencies {
    /** Project - Common */
    api(projects.common.routing)

    /** Project - Core */
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)

    /** Project - Domain */
    api(projects.domain.models)
}