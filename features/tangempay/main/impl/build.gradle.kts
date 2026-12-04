plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.tangempay.main.impl"
}

dependencies {
    /** Core */
    implementation(projects.core.analytics)
    implementation(projects.core.analytics.models)
    api(projects.core.decompose)
    api(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.utils)

    /** Domain */
    implementation(projects.domain.account.status)
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.models)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.tangempay.models)

    /** Features api */
    implementation(projects.features.moneyAccount.main.api)
    implementation(projects.features.tangempay.details.api)
    implementation(projects.features.tangempay.eligibility.api)
    implementation(projects.features.kyc.api)
    implementation(projects.features.tangempay.main.api)
    implementation(projects.features.tangempay.onboarding.api)

    /** Compose */
    api(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)

    /** DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /** Other */
    implementation(deps.androidx.appCompat)
    implementation(deps.arrow.core)
    implementation(deps.decompose)
    implementation(deps.decompose.ext.compose)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.lifecycle.compose)

    /** Tests */
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
}