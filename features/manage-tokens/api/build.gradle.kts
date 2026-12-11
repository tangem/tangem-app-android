plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

android {
    namespace = "com.tangem.features.managetokens.api"
}

dependencies {
    /* Kotlin */
    api(deps.kotlin.serialization.core)

    /* Project - Domain */
    api(projects.domain.models)
    api(projects.domain.manageTokens.models)

    /* Project - Libs */
    implementation(projects.libs.crypto)

    /* Project - Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    implementation(projects.core.res)

    /* Compose */
    implementation(deps.compose.runtime)
    implementation(deps.compose.material3)

    /* Test */
    testImplementation(projects.test.core)
}