plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

android {
    namespace = "com.tangem.features.survey.api"
}

dependencies {
    api(projects.common.routing)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    api(projects.domain.models)
    api(deps.kotlin.coroutines)
    api(deps.kotlin.serialization.core)
}