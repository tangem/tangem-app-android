plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.store.features.adoffer.impl"
}

dependencies {
    /* Api */
    api(projects.store.features.adOffer.api)

    /* Project - Core */
    implementation(projects.core.analytics)
    implementation(projects.core.configToggles)
    implementation(projects.core.local)
    implementation(projects.core.utils)

    /* Other libraries */
    implementation(deps.androidx.datastore.core)
    implementation(deps.kotlin.coroutines)

    /* DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /* Test */
    testImplementation(projects.test.core)
}