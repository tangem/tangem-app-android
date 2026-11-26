plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.mcp.api"
}

dependencies {
    api(projects.core.decompose)
    api(projects.core.ui)
    api(projects.domain.mcp.models)

    implementation(projects.core.remote)

    testImplementation(projects.test.core)
}