plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.compose.compiler)
    id("configuration")
}

android {
    namespace = "com.tangem.core.decompose.ui"
}

dependencies {

    // region Kotlin
    implementation(deps.kotlin.coroutines)
    // endregion

    // region Compose
    implementation(deps.compose.animation)
    implementation(deps.compose.foundation)
    implementation(deps.compose.ui)
    // endregion

    // region Other libraries
    implementation(deps.androidx.navigationEvent.compose)
    api(deps.decompose)
    api(deps.decompose.ext.compose)
    // endregion
}