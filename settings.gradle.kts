pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
        maven { url = uri("https://developer.huawei.com/repo/") }
    }

    includeBuild("plugins/configuration")
    includeBuild("plugins/settings")
}

plugins {
    id("meawallet-sdk")
}

val properties = java.util.Properties()
val propertiesFile = File(rootDir.absolutePath, "local.properties")
if (propertiesFile.exists()) {
    properties.load(propertiesFile.inputStream())
    println("Authenticating user: " + properties.getProperty("gpr.user"))
} else {
    println(
        "local.properties not found, please create it next to build.gradle and set gpr.user and gpr.key (Create a GitHub package read only + non expiration token at https://github.com/settings/tokens)\n" +
            "Or set GITHUB_ACTOR and GITHUB_TOKEN environment variables"
    )
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        flatDir {
            dirs("app/libs")
        }
        google {
            content {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        maven { url = uri("https://developer.huawei.com/repo/") }
        mavenLocal {
            content {
                includeGroupAndSubgroups("com.tangem.tangem-sdk-kotlin")
                includeGroupAndSubgroups("com.tangem.tangem-hot-sdk-kotlin")
                includeGroupAndSubgroups("com.tangem.vico")
                includeGroupAndSubgroups("com.tangem.usedesk")
                includeModule("com.tangem", "blstlib")
                includeModule("com.tangem", "blockchain")
                includeModule("com.tangem", "wallet-core-proto")
                includeModule("com.tangem", "wallet-core")
            }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/tangem-sdk-android")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content { includeGroupAndSubgroups("com.tangem.tangem-sdk-kotlin") }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/tangem-hot-sdk-kotlin")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content { includeGroupAndSubgroups("com.tangem.tangem-hot-sdk-kotlin") }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/blst-android")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content { includeModule("com.tangem", "blstlib") }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/blockchain-sdk-kotlin")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content { includeModule("com.tangem", "blockchain") }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/wallet-core")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content {
                includeModule("com.tangem", "wallet-core-proto")
                includeModule("com.tangem", "wallet-core")
            }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/vico")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content {
                includeGroupAndSubgroups("com.tangem.vico")
            }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/ic4j-agent")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content {
                includeGroupAndSubgroups("com.tangem.ic4j")
            }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/web3j")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content {
                includeGroupAndSubgroups("org.web3j")
            }
        }
        maven {
            // setting any repository from tangem project allows maven search all packages in the project
            url = uri("https://maven.pkg.github.com/tangem/ud-android-sdk")
            credentials {
                username = properties.getProperty("gpr.user") ?: System.getenv("GITHUB_ACTOR")
                password = properties.getProperty("gpr.key") ?: System.getenv("GITHUB_TOKEN")
            }
            content { includeGroupAndSubgroups("com.tangem.usedesk") }
        }
        maven("https://jitpack.io")
        maven("https://maven.sumsub.com/repository/maven-public/")
    }

    versionCatalogs {
        create("deps") {
            from(files("gradle/dependencies.toml"))
        }
        create("tangemDeps") {
            from(files("gradle/tangem_dependencies.toml"))
        }
    }

}

// Optional local composite build for the Blockchain SDK.
// Enable it from local.properties (which is git-ignored, so it never reaches CI/develop):
//
//   blockchainSdk.local=true
//   blockchainSdk.path=../blockchain-sdk-kotlin   # optional, this is the default
//
// When enabled, com.tangem:blockchain is resolved from local sources instead of the
// published Maven artifact (tangemBlockchainSdk in gradle/tangem_dependencies.toml).
if (properties.getProperty("blockchainSdk.local").toBoolean()) {
    val blockchainSdkPath = properties.getProperty("blockchainSdk.path") ?: "../blockchain-sdk-kotlin"
    println("Blockchain SDK: using local composite build from '$blockchainSdkPath'")
    includeBuild(blockchainSdkPath) {
        dependencySubstitution {
            substitute(module("com.tangem:blockchain")).using(project(":blockchain"))
        }
    }
}

// Optional local composite build for the Card SDK.
// Enable it from local.properties (which is git-ignored, so it never reaches CI/develop):
//
//   cardSdk.local=true
//   cardSdk.path=../tangem-sdk-android   # optional, this is the default
//
// When enabled, com.tangem.tangem-sdk-kotlin:* is resolved from local sources instead of the
// published Maven artifact (tangemCardSdk in gradle/tangem_dependencies.toml). A local Hot SDK
// build picks it up too.
if (properties.getProperty("cardSdk.local").toBoolean()) {
    val cardSdkPath = properties.getProperty("cardSdk.path") ?: "../tangem-sdk-android"
    println("Card SDK: using local composite build from '$cardSdkPath'")
    includeBuild(cardSdkPath) {
        dependencySubstitution {
            substitute(module("com.tangem.tangem-sdk-kotlin:core")).using(project(":tangem-sdk-core"))
            substitute(module("com.tangem.tangem-sdk-kotlin:android")).using(project(":tangem-sdk-android"))
        }
    }
}

// Optional local composite build for the Hot SDK.
// Enable it from local.properties (which is git-ignored, so it never reaches CI/develop):
//
//   hotSdk.local=true
//   hotSdk.path=../tangem-hot-sdk-kotlin   # optional, this is the default
//
// When enabled, com.tangem.tangem-hot-sdk-kotlin:* is resolved from local sources instead of the
// published Maven artifact (tangemHotSdk in gradle/tangem_dependencies.toml).
if (properties.getProperty("hotSdk.local").toBoolean()) {
    val hotSdkPath = properties.getProperty("hotSdk.path") ?: "../tangem-hot-sdk-kotlin"
    println("Hot SDK: using local composite build from '$hotSdkPath'")
    includeBuild(hotSdkPath) {
        dependencySubstitution {
            substitute(module("com.tangem.tangem-hot-sdk-kotlin:core")).using(project(":core"))
            substitute(module("com.tangem.tangem-hot-sdk-kotlin:android")).using(project(":android"))
        }
    }
}

// Optional local composite build for the Usedesk SDK fork.
// Enable it from local.properties (which is git-ignored, so it never reaches CI/develop):
//
//   usedesk.local=true
//   usedesk.path=../ud-android-sdk   # optional, this is the default
//
// When enabled, com.tangem.usedesk:* is resolved from local sources instead of the
// published Maven artifact (tangemUsedeskSdk in gradle/tangem_dependencies.toml).
if (properties.getProperty("usedesk.local").toBoolean()) {
    val usedeskPath = properties.getProperty("usedesk.path") ?: "../ud-android-sdk"
    println("Usedesk SDK: using local composite build from '$usedeskPath'")
    includeBuild(usedeskPath) {
        dependencySubstitution {
            substitute(module("com.tangem.usedesk:common-sdk")).using(project(":common-sdk"))
            substitute(module("com.tangem.usedesk:common-gui")).using(project(":common-gui"))
            substitute(module("com.tangem.usedesk:chat-sdk")).using(project(":chat-sdk"))
            substitute(module("com.tangem.usedesk:chat-gui")).using(project(":chat-gui"))
            substitute(module("com.tangem.usedesk:knowledgebase-sdk")).using(project(":knowledgebase-sdk"))
            substitute(module("com.tangem.usedesk:knowledgebase-gui")).using(project(":knowledgebase-gui"))
        }
    }
}


enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")
include(":benchmark")
include(":plugins:detekt-rules")

include(":test:core")
include(":test:mock")

// region Core modules
include(":core:ab-tests")
include(":core:analytics")
include(":core:analytics:impl")
include(":core:analytics:models")
include(":core:biometric-auth:api")
include(":core:biometric-auth:impl")
include(":core:config-toggles")
include(":core:datasource-impl")
include(":core:decompose")
include(":core:decompose:ui")
include(":core:error")
include(":core:error:ext")
include(":core:local")
include(":core:media")
include(":core:media:ui")
include(":core:navigation")
include(":core:navigation:impl")
include(":core:pagination")
include(":core:remote")
include(":core:socket")
include(":core:socket:processor")
include(":core:res")
include(":core:security")
include(":core:ui")
include(":core:utils")
// endregion Core modules

// region Common modules
include(":common")
include(":common:google")
include(":common:test")
include(":common:ui")
include(":common:ui-charts")
include(":common:ui-markets")
// endregion

// region Libs modules
include(":libs:auth")
include(":libs:blockchain-sdk")
include(":libs:crypto")
include(":libs:tangem-sdk-api")
// endregion Libs modules

// region Spend modules
include(":spend:datasource")
include(":spend:push-provisioning:api")
include(":spend:push-provisioning:mock")
include(":spend:push-provisioning:no-op")
// endregion Spend modules

// region Store modules
include(":store:features:ad-offer:api")
include(":store:features:ad-offer:impl")
include(":store:features:app-settings:api")
include(":store:features:app-settings:impl")
include(":store:features:card-settings:api")
include(":store:features:card-settings:impl")
include(":store:features:shop:api")
include(":store:features:shop:impl")
include(":store:datasource")
// endregion Store modules

// region Grow modules
include(":grow:datasource")
// endregion Grow modules

// region Feature modules
include(":features:address-book:api")
include(":features:address-book:impl")

include(":features:onboarding-v2:api")
include(":features:onboarding-v2:impl")

include(":features:introduction:api")
include(":features:introduction:impl")

include(":features:referral:api")
include(":features:referral:data")
include(":features:referral:domain")
include(":features:referral:impl")

include(":features:swap:api")
include(":features:swap:data")
include(":features:swap:domain")
include(":features:swap:domain:models")
include(":features:swap:domain:api")
include(":features:swap:impl")
include(":features:swap-v2:api")
include(":features:swap-v2:impl")

include(":features:tester:api")
include(":features:tester:impl")

include(":features:wallet:api")
include(":features:wallet:impl")

include(":features:tokendetails:api")
include(":features:tokendetails:impl")

include(":features:send:api")
include(":features:send:impl")

include(":features:manage-tokens:api")
include(":features:manage-tokens:impl")

include(":features:qr-scanning:api")
include(":features:qr-scanning:impl")

include(":features:staking:api")
include(":features:staking:impl")

include(":features:details:api")
include(":features:details:impl")

include(":features:disclaimer:api")
include(":features:disclaimer:impl")

include(":features:earn:api")
include(":features:earn:flow:api")
include(":features:earn:flow:impl")
include(":features:earn:impl")
include(":features:earn:lending:impl")
include(":features:earn:product:api")
include(":features:earn:staking:impl")
include(":features:earn:vault:impl")
include(":features:earn:yield:impl")

include(":features:force-update:api")
include(":features:force-update:impl")

include(":features:usedesk:api")
include(":features:usedesk:impl")

include(":features:push-notifications:api")
include(":features:push-notifications:impl")

include(":features:wallet-settings:api")
include(":features:wallet-settings:impl")

include(":features:push-notification-settings:api")
include(":features:push-notification-settings:impl")

include(":features:markets:api")
include(":features:markets:impl")

include(":features:onramp:api")
include(":features:onramp:impl")

include(":features:rating:api")
include(":features:rating:impl")

include(":features:call-protection:api")
include(":features:call-protection:impl")

include(":features:stories:api")
include(":features:stories:impl")

include(":features:stories-v2:api")
include(":features:stories-v2:impl")

include(":features:survey:api")
include(":features:survey:impl")

include(":features:txhistory:api")
include(":features:txhistory:impl")

include(":features:biometry:api")
include(":features:biometry:impl")

include(":features:nft:api")
include(":features:nft:impl")

include(":features:walletconnect:api")
include(":features:walletconnect:impl")

include(":features:hot-wallet:api")
include(":features:hot-wallet:impl")

include(":features:kyc:api")
include(":features:kyc:impl")
include(":features:kyc:mock")

include(":features:tangempay:common-ui")

include(":features:tangempay:main:api")
include(":features:tangempay:main:impl")

include(":features:tangempay:details:api")
include(":features:tangempay:details:impl")

include(":features:tangempay:eligibility:api")
include(":features:tangempay:eligibility:impl")

include(":features:tangempay:onboarding")
include(":features:tangempay:onboarding:api")
include(":features:tangempay:onboarding:impl")


include(":features:create-wallet-start:api")
include(":features:create-wallet-start:impl")

include(":features:welcome:api")
include(":features:welcome:impl")

include(":features:account:api")
include(":features:account:impl")

include(":features:token-recieve:api")
include(":features:token-recieve:impl")

include(":features:yield-supply:api")
include(":features:yield-supply:impl")

include(":features:polymarket:api")
include(":features:polymarket:impl")

include(":features:approval:api")
include(":features:approval:impl")

include(":features:feed:api")
include(":features:feed:impl")
include(":features:feed:crypto:api")
include(":features:feed:crypto:impl")
include(":features:feed:earn:impl")
include(":features:feed:search:api")
include(":features:feed:search:impl")
include(":features:feed:rwa:impl")

include(":features:promo-banners:api")
include(":features:promo-banners:impl")

include(":features:marketing:api")
include(":features:marketing:impl")

/* Joint Accounts */
include(":features:joint-account:api")
include(":features:joint-account:impl")

/* Money Account */

include(":features:money-account:main:api")
include(":features:money-account:main:impl")

include(":features:money-account:details:api")
include(":features:money-account:details:impl")

include(":features:common-features:api")
include(":features:common-features:impl")

include(":features:for-you:api")
include(":features:for-you:impl")

include(":features:collectibles:api")
include(":features:collectibles:impl")

include(":features:mcp:api")
include(":features:mcp:impl")

include(":features:all-services:api")
include(":features:all-services:impl")
// endregion Feature modules

// region Domain modules
// TODO: Remove, temporary modules
include(":domain:models")
include(":domain:legacy")

include(":domain:account")
include(":domain:account:status")
include(":domain:address-book")
include(":domain:app-update")
include(":domain:card")
include(":domain:common")
include(":domain:core")
include(":domain:demo")
include(":domain:demo:models")
include(":domain:dynamic-addresses")
include(":domain:dynamic-addresses:models")
include(":domain:joint-account")
include(":domain:settings")
include(":domain:tokens")
include(":domain:tokens:models")
include(":domain:assetsdiscovery")
include(":domain:wallets")
include(":domain:wallets:models")
include(":domain:txhistory")
include(":domain:txhistory:models")
include(":domain:app-currency")
include(":domain:app-currency:models")
include(":domain:app-theme")
include(":domain:app-theme:models")
include(":domain:balance-hiding")
include(":domain:balance-hiding:models")
include(":domain:push-notification-preferences")
include(":domain:transaction")
include(":domain:transaction:models")
include(":domain:appsflyer")
include(":domain:tangempay")
include(":domain:tangempay:models")
include(":domain:money-account")
include(":domain:money-account:models")
include(":domain:onboarding")
include(":domain:feedback")
include(":domain:feedback:models")
include(":domain:qr-scanning")
include(":domain:qr-scanning:models")
include(":domain:staking")
include(":domain:staking:models")
include(":domain:wallet-connect")
include(":domain:wallet-connect:models")
include(":domain:markets")
include(":domain:markets:models")
include(":domain:manage-tokens")
include(":domain:manage-tokens:models")
include(":domain:onramp")
include(":domain:onramp:models")
include(":domain:offramp")
include(":domain:stories")
include(":domain:stories:models")
include(":domain:marketing")
include(":domain:marketing:models")
include(":domain:collectibles")
include(":domain:collectibles:models")
include(":domain:nft")
include(":domain:nft:models")
include(":domain:hot-wallet")
include(":domain:cloud-backup")
include(":domain:social-login")
include(":domain:networks")
include(":domain:quotes")
include(":domain:blockaid")
include(":domain:blockaid:models")
include(":domain:notifications")
include(":domain:notifications:models")
include(":domain:express")
include(":domain:express:models")
include(":domain:referral")
include(":domain:swap")
include(":domain:swap:models")
include(":domain:wallet-manager")
include(":domain:wallet-manager:models")
include(":domain:yield-supply")
include(":domain:yield-supply:models")
include(":domain:polymarket")
include(":domain:promo")
include(":domain:promo:models")
include(":domain:news")
include(":domain:earn")
include(":domain:earn-vault")
include(":domain:earn-vault:models")
include(":domain:search")
include(":domain:mcp")
include(":domain:mcp:models")
// endregion Domain modules

// region Data modules
include(":data:account")
include(":data:address-book")
include(":data:app-currency")
include(":data:app-update")
include(":data:app-theme")
include(":data:balance-hiding")
include(":data:push-notification-preferences")
include(":data:common")
include(":data:card")
include(":data:tokens")
include(":data:assetsdiscovery")
include(":data:settings")
include(":data:txhistory")
include(":data:wallets")
include(":data:transaction")
include(":data:appsflyer")
include(":data:tangempay")
include(":data:money-account")
include(":data:stories")
include(":data:marketing")
include(":data:onboarding")
include(":data:dynamic-addresses")
include(":data:feedback")
include(":data:qr-scanning")
include(":data:staking")
include(":data:wallet-connect")
include(":data:markets")
include(":data:manage-tokens")
include(":data:networks")
include(":data:nft")
include(":data:hot-wallet")
include(":data:cloud-backup")
include(":data:social-login")
include(":data:onramp")
include(":data:offramp")
include(":data:quotes")
include(":data:notifications")
include(":data:blockaid")
include(":data:swap")
include(":data:express")
include(":data:wallet-manager")
include(":data:yield-supply")
include(":data:polymarket")
include(":data:promo")
include(":data:news")
include(":data:earn")
include(":data:earn-vault")
include(":data:search")
include(":data:joint-account")
include(":data:collectibles")
include(":data:mcp")
// endregion Data modules
