plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.tokenreceive.impl"
}

dependencies {

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.ui.utils)
    implementation(deps.androidx.activity.compose)

    implementation(deps.kotlin.immutable.collections)
    implementation(deps.lifecycle.compose)
    implementation(deps.kotlin.serialization)
    implementation(deps.decompose.ext.compose)
    implementation(deps.zxing.qrCore)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.haze)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.coroutines)
    kapt(deps.hilt.kapt)

    /** Common */
    implementation(projects.common.routing)
    implementation(projects.common.ui)

    /** Core modules */
    implementation(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.utils)
    implementation(projects.core.abTests)
    implementation(projects.core.analytics)
    implementation(projects.core.analytics.models)
    implementation(projects.core.configToggles)
    implementation(projects.core.decompose)

    /** Domain modules */
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)
    implementation(projects.domain.models)
    implementation(projects.domain.transaction)
    implementation(projects.domain.tokens)
    implementation(projects.domain.tokens.models)

    /** Libs */
    implementation(projects.libs.blockchainSdk)
    implementation(projects.libs.crypto)
    implementation(tangemDeps.blockchain)

    /** Feature Apis */
    implementation(projects.features.tokenRecieve.api)
    implementation(projects.features.usedesk.api)

    /** Tests */
    testImplementation(projects.test.core)
}