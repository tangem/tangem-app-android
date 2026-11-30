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
    implementation(projects.core.remote)
    implementation(projects.core.ui)
    implementation(projects.core.utils)

    /* Project - Domain */
    implementation(projects.domain.common)

    /* Project - Data */
    implementation(projects.store.datasource)

    /* Other libraries */
    implementation(deps.androidx.datastore.core)
    implementation(deps.coil)
    implementation(deps.kotlin.coroutines)
    implementation(deps.moshi)

    /* DI */
    implementation(deps.hilt.android)
    kapt(deps.hilt.kapt)

    /* Test */
    testImplementation(projects.domain.models)
    testImplementation(projects.test.core)
}