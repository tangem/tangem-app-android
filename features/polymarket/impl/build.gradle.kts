plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.features.polymarket.impl"
}

dependencies {

    /** Feature */
    implementation(projects.features.polymarket.api)
    api(projects.features.commonFeatures.api)
    implementation(projects.features.tokenRecieve.api)
    implementation(projects.features.wallet.api)
    implementation(projects.features.stories.api)
    implementation(projects.features.storiesV2.api)
    implementation(projects.features.swap.api)
    implementation(projects.features.usedesk.api)

    /** Common */
    implementation(projects.common.ui)
    implementation(projects.common.uiCharts)
    implementation(projects.domain.feedback)
    implementation(projects.domain.feedback.models)

    /** Core */
    api(projects.core.analytics)
    implementation(projects.core.abTests)
    implementation(projects.core.analytics.models)
    implementation(projects.core.configToggles)
    implementation(projects.core.decompose)
    implementation(projects.core.media)
    implementation(projects.core.media.ui)
    implementation(projects.core.navigation)
    implementation(projects.core.pagination)
    implementation(projects.core.res)
    implementation(projects.core.ui)
    implementation(projects.core.utils)

    /** Domain */
    implementation(projects.domain.appCurrency.models)
    implementation(projects.domain.balanceHiding)
    implementation(projects.domain.common)
    implementation(projects.domain.models)
    implementation(projects.domain.polymarket)
    implementation(projects.domain.core)
    implementation(projects.domain.stories)
    implementation(projects.domain.stories.models)
    implementation(projects.domain.wallets)
    implementation(projects.domain.wallets.models)

    /** Kotlin */
    implementation(deps.jodatime)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.runtime)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(tangemDeps.vico.core)
    implementation(tangemDeps.vico.compose)

    /** Decompose */
    implementation(deps.decompose)
    implementation(deps.decompose.ext.compose)

    /** DI */
    implementation(deps.hilt.android)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.appCompat)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization.core)
    implementation(deps.jodatime)
    implementation(deps.arrow.core)
    implementation(deps.compose.coil)
    implementation(deps.lifecycle.compose)
    implementation(deps.lifecycle.runtime.ktx)
    kapt(deps.hilt.kapt)
    api(projects.core.utils)

    /** Tests */
    testImplementation(projects.test.core)
}