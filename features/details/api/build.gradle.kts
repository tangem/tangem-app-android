plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.details.api"
}

dependencies {

    /* Project - Core */
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)

    /* Project - Domain */
    api(projects.domain.models)

    /* Project - Features */
    api(projects.features.introduction.api)
}