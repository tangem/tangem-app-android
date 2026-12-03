plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.store.features.shop.impl"
}

dependencies {
    /* Api */
    api(projects.store.features.shop.api)

    /* Project - Core */
    implementation(projects.core.analytics)
    implementation(projects.core.configToggles)
    implementation(projects.core.navigation)
    implementation(projects.core.utils)

    /* Project - Domain */
    implementation(projects.domain.wallets)
    implementation(projects.domain.wallets.models)

    /* Other libraries */
    implementation(deps.kotlin.coroutines)

    /* DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /* Test */
    testImplementation(projects.test.core)
}