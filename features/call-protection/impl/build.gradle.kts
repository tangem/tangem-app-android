plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.callprotection.impl"
}

dependencies {
    api(projects.core.navigation)
    api(projects.features.callProtection.api)

    implementation(projects.core.analytics)
    implementation(projects.core.decompose)
    implementation(projects.core.res)
    implementation(projects.core.ui)
    implementation(projects.core.utils)

    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.models)
    implementation(projects.domain.wallets)

    implementation(projects.features.usedesk.api)

    implementation(deps.compose.animation)
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.decompose)
    implementation(deps.kotlin.coroutines)
    implementation(deps.lifecycle.compose)

    implementation(deps.androidx.annotation)
    implementation(deps.arrow.core)
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    testImplementation(projects.domain.wallets.models)
    testImplementation(projects.test.core)
}