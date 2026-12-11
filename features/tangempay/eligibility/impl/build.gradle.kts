plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.tangempay.eligibility.impl"
}

dependencies {
    /** Core */
    api(projects.core.analytics)
    api(projects.core.decompose)
    api(projects.core.navigation)
    api(projects.core.ui)
    implementation(projects.core.res)
    api(projects.core.utils)

    /** Common */

    /** Features api */
    api(projects.features.tangempay.eligibility.api)
    implementation(projects.features.commonFeatures.api)
    implementation(projects.features.tangempay.onboarding.api)
    implementation(projects.features.kyc.api)
    implementation(projects.features.wallet.api)

    /** Domain */
    implementation(projects.domain.models)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.tangempay.models)

    /** Compose */
    api(deps.compose.coil)
    api(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.decompose.ext.compose)

    /** AndroidX */
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.appCompat)
    implementation(deps.lifecycle.compose)

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Other */
    api(deps.kotlin.coroutines)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)
    runtimeOnly(deps.room.runtime)

    /** Test */
    testImplementation(projects.test.core)
    testImplementation(deps.test.mockk)
    testImplementation(deps.test.coroutine)
}