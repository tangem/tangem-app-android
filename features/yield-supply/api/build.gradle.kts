plugins {
    alias(deps.plugins.android.library)
    alias(deps.plugins.kotlin.android)
    alias(deps.plugins.kotlin.serialization)
    id("configuration")
}

android {
    namespace = "com.tangem.features.yield.supply.api"
}

dependencies {
    /** Core */
    api(projects.core.decompose)
    api(projects.core.ui)
    api(projects.core.analytics.models)

    /** Routing */
    api(projects.common.routing)

    /** Serialization */
    api(deps.kotlin.serialization.core)

    /** Domain */
    api(projects.domain.models)
    api(projects.domain.tokens.models)

    /** Test */
    testImplementation(projects.test.core)

    /** Compose */

    /** Tests */
    testImplementation(projects.test.core)
}