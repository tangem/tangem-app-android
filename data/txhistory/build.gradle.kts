plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.ksp)
    id("configuration")
}

android {
    namespace = "com.tangem.data.txhistory"
}

dependencies {
    implementation(projects.core.remote)

    implementation(projects.domain.common)
    implementation(projects.domain.walletManager)
    implementation(projects.domain.models)
    implementation(projects.domain.tokens.models)
    implementation(projects.domain.txhistory)
    implementation(projects.domain.txhistory.models)
    implementation(projects.domain.express)
    implementation(projects.domain.express.models)
    implementation(projects.domain.wallets)
    implementation(projects.domain.onramp)
    implementation(projects.domain.onramp.models)
    implementation(projects.domain.account)
    implementation(projects.domain.account.status)
    implementation(projects.domain.tangempay)
    implementation(projects.domain.tangempay.models)

    // region Other libraries
    implementation(deps.androidx.annotation)
    implementation(deps.androidx.paging.runtime)
    implementation(deps.arrow.core)
    implementation(deps.jodatime)
    implementation(deps.kotlin.serialization)
    implementation(deps.moshi)
    implementation(deps.room.runtime)
    // endregion

    // region Tangem SDK
    implementation(tangemDeps.blockchain)
    // endregion

    // region DI
    implementation(deps.hilt.android)
    implementation(deps.hilt.core)
    ksp(deps.hilt.compiler)
    // endregion

    // region Core modules
    api(projects.core.analytics)
    implementation(projects.core.local)
    implementation(projects.store.datasource)
    implementation(projects.grow.datasource)
    api(projects.core.utils)
    implementation(projects.core.pagination)
    // endregion

    // region Data
    api(projects.data.common)
    // endregion

    // region Domain
    api(projects.domain.account)
    api(projects.domain.common)
    api(projects.domain.express)
    api(projects.domain.models)
    api(projects.domain.onramp)
    api(projects.domain.txhistory)
    api(projects.domain.walletManager)
    api(projects.domain.wallets)
    implementation(projects.domain.account.status)
    implementation(projects.domain.earnVault)
    implementation(projects.domain.moneyAccount)
    implementation(projects.domain.quotes)
    implementation(projects.domain.yieldSupply)
    // endregion

    // region Domain models
    implementation(projects.domain.earnVault.models)
    implementation(projects.domain.express.models)
    implementation(projects.domain.jointAccount)
    implementation(projects.domain.transaction)
    implementation(projects.domain.onramp.models)
    implementation(projects.domain.tokens.models)
    implementation(projects.domain.txhistory.models)
    // endregion

    // region Features
    implementation(projects.features.jointAccount.api)
    // endregion

    // region Libs
    api(projects.libs.blockchainSdk)
    api(deps.kotlin.coroutines)
    // endregion

    // region Test
    testImplementation(projects.common.test)
    testImplementation(projects.domain.wallets.models)
    testImplementation(projects.test.core)
    testImplementation(projects.test.mock)
    testImplementation(deps.kotlin.coroutines)
    testImplementation(deps.kotlin.datetime)
    // endregion
}