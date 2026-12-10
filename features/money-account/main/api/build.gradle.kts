plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    id("configuration")
}

android {
    namespace = "com.tangem.features.moneyaccount.main.api"
}

dependencies {
    /** Core */
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)

    /** Domain */
    api(projects.domain.models)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.runtime)
    implementation(deps.compose.ui)
}