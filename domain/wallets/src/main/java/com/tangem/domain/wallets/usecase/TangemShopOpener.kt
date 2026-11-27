package com.tangem.domain.wallets.usecase

interface TangemShopOpener {

    /** @return `false` if the shop link could not be built and nothing was opened */
    suspend fun open(source: Source): Boolean

    enum class Source(val utmCampaign: String) {
        Creation("prospect"),
        Settings("users"),
        AllServices("users"),
        Backup("backup"),
        Upgrade("upgrade"),
        Welcome("welcome"),
    }
}