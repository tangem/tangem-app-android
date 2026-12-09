plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.ksp)
    alias(deps.plugins.hilt.android)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

android {
    namespace = "com.tangem.spend.datasource"
}

dependencies {
    implementation(deps.kotlin.coroutines)
    implementation(deps.kotlin.serialization)
    implementation(deps.jodatime)

    api(deps.retrofit)
    api(deps.jodatime)

    implementation(deps.hilt.android)
    implementation(deps.androidx.datastore)
    ksp(deps.hilt.compiler)

    api(projects.core.remote)
    api(projects.core.utils)
    // Exposed in public store interface signatures (UserWalletId, TangemPayReissueCardFee,
    // TangemPayTxHistoryItem, ...)
    api(projects.domain.models)
    // Exposed in TangemPayTxHistoryItemsStore (TangemPayTxHistoryItem)
    api(projects.domain.tangempay.models)
    implementation(projects.core.local)

    testImplementation(projects.test.core)
}