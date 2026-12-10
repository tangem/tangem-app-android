plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    id("configuration")
}

android {
    namespace = "com.tangem.domain.card"
}

kotlin {
    compilerOptions {
        // ScanConfig.Callback members are defaults: JVM default methods keep implementors in other modules valid
        // when a default member is added, without compiled bridges
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}
dependencies {

    // region Kotlin
    api(deps.kotlin.coroutines)
    // endregion

    // region Other libraries
    api(deps.arrow.core)
    api(tangemDeps.blockchain) {
        exclude(module = "joda-time")
    }
    api(tangemDeps.card.core)
    // endregion

    // region Core modules
    api(projects.core.analytics)
    api(projects.core.utils)
    // endregion

    // region Domain
    implementation(projects.domain.demo.models)
    // endregion

    // region Domain models
    api(projects.domain.models)
    implementation(projects.domain.moneyAccount.models)
    // endregion

    // region Libs
    api(projects.libs.blockchainSdk)
    api(projects.libs.tangemSdkApi)
    // endregion

    // region Tests
    testImplementation(projects.test.core)
    testImplementation(tangemDeps.hot.core)
    // endregion
}