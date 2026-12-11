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
    namespace = "com.tangem.store.features.cardsettings.impl"
}

dependencies {
    /* Api */
    api(projects.store.features.cardSettings.api)

    /* Project - Core */
    implementation(projects.core.analytics)
    implementation(projects.core.decompose)
    implementation(projects.core.decompose.ui)
    api(projects.core.navigation)
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.utils)

    /* Project - Domain */
    implementation(projects.domain.card)
    implementation(projects.domain.common)
    implementation(projects.domain.models)
    implementation(projects.domain.settings)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.wallets)
    implementation(projects.domain.wallets.models)

    /* Project - Libs */
    implementation(projects.libs.tangemSdkApi)
    implementation(projects.features.introduction.api)
    implementation(projects.features.onboardingV2.api)
    implementation(projects.features.wallet.api)
    implementation(tangemDeps.card.core)
    implementation(tangemDeps.card.android) {
        exclude(module = "joda-time")
    }

    /* AndroidX */
    implementation(deps.androidx.activity.compose)
    implementation(deps.androidx.annotation)
    implementation(deps.lifecycle.compose)

    /* Compose */
    implementation(deps.compose.animation)
    implementation(deps.compose.foundation)
    implementation(deps.compose.material3)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)

    /* Other libraries */
    implementation(deps.arrow.core)
    implementation(deps.decompose.ext.compose)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.immutable.collections)
    implementation(deps.kotlin.serialization.core)

    /* DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /* Test */
    testImplementation(projects.test.core)
    testImplementation(projects.common.test)
}