plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.feature.qrscanning.impl"
}

dependencies {

    /** Core */
    implementation(projects.core.ui)
    implementation(projects.core.res)
    implementation(projects.core.decompose)
    implementation(projects.core.utils)
    implementation(projects.core.navigation)

    implementation(deps.androidx.activity.compose)
    implementation(deps.lifecycle.compose)

    /** Camera */
    api(deps.camera.core)
    runtimeOnly(deps.camera.camera2)
    implementation(deps.camera.lifecycle)
    implementation(deps.camera.view)

    implementation(deps.listenableFuture)
    implementation(deps.mlKit.barcodeScanning)

    /** Excluded dependencies */
    implementation("com.google.guava:guava:30.0-android") {
        // excludes version 9999.0-empty-to-avoid-conflict-with-guava
        exclude(group="com.google.guava", module = "listenablefuture")
    }

    /** DI */
    implementation(deps.hilt.android)
    ksp(deps.hilt.compiler)

    /** Api */
    implementation(projects.features.qrScanning.api)

    /** Domain */
    implementation(projects.domain.qrScanning)
    implementation(projects.domain.qrScanning.models)

    /** Data */
    implementation(projects.data.card)

    /** Compose */
    implementation(deps.compose.foundation)
    implementation(deps.compose.ui)
    implementation(deps.compose.ui.tooling)
    implementation(deps.compose.material3)
    implementation(deps.androidx.activity)
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.core)

    /** Other dependencies */
    implementation(tangemDeps.card.core)
    api(deps.androidx.appCompat)
    api(deps.decompose)
    api(deps.kotlin.coroutines)
}