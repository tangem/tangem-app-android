plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("kotlin-parcelize")
    id("configuration")
}

android {
    namespace = "com.tangem.features.staking.api"
}

dependencies {
    /** Core */
    api(projects.core.analytics.models)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)

    /** Domain models */
    api(projects.domain.models)
    api(projects.domain.staking)
}