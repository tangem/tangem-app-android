import com.tangem.plugin.configuration.configurations.extension.kaptForObfuscatingVariants

plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.kapt)
    alias(deps.plugins.kotlin.serialization)
    alias(deps.plugins.hilt.android)
    id("configuration")
}

android {
    namespace = "com.tangem.feature.swap.data"
}
dependencies {
    implementation(projects.core.remote)

    /** AndroidX */
    implementation(deps.androidx.datastore)

    /** Project*/
    implementation(projects.core.local)
    implementation(projects.grow.datasource)
    api(projects.core.utils)
    api(projects.features.swap.domain)
    implementation(projects.domain.express)
    implementation(projects.domain.express.models)
    implementation(projects.store.datasource)

    /** Network */
    api(deps.moshi)
    implementation(deps.arrow.core)
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization)
    kaptForObfuscatingVariants(deps.retrofit.response.type.keeper)

    /** Domain */
    api(projects.domain.account)
    api(projects.domain.models)
    runtimeOnly(projects.domain.account.status)
    runtimeOnly(projects.domain.wallets)

    implementation(projects.libs.blockchainSdk)
    implementation(projects.libs.crypto)

    /** Data */
    api(projects.data.common)
    implementation(projects.data.express)

    /** Tangem SDKs */
    implementation(tangemDeps.blockchain)

    /** Others */
    implementation(deps.jodatime)

    /** DI */
    implementation(deps.hilt.android)

    kapt(deps.hilt.kapt)

    /** Test */
    testImplementation(projects.test.core)
    testImplementation(projects.core.analytics)
    testImplementation(projects.core.configToggles)
    testImplementation(projects.common.test)
    testImplementation(projects.domain.card)
    testRuntimeOnly(deps.orgJson)
}