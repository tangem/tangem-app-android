plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    id("configuration")
}

android {
    namespace = "com.tangem.features.callprotection.api"
}

dependencies {
    api(projects.core.decompose)
    api(deps.compose.runtime)
    api(deps.compose.ui)
}