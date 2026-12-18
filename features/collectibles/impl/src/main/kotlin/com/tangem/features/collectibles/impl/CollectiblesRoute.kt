package com.tangem.features.collectibles.impl

import com.tangem.core.navigation.Route
import com.tangem.domain.collectibles.models.CollectibleNftOwnership
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.Serializable

@Serializable
internal sealed interface CollectiblesRoute : Route {

    /** @property userWalletId `null` until the user chooses the wallet on the onboarding itself */
    @Serializable
    data class Onboarding(val userWalletId: UserWalletId?) : CollectiblesRoute

    @Serializable
    data object Stories : CollectiblesRoute

    @Serializable
    data class Main(val userWalletId: UserWalletId) : CollectiblesRoute

    @Serializable
    data class MachineDetails(val externalId: String) : CollectiblesRoute

    /** @property reopenTxId a paid pack left unopened: the screen opens it at once instead of offering a purchase */
    @Serializable
    data class ConfirmOrder(
        val machineId: String,
        val isTurboEnabled: Boolean,
        val reopenTxId: String? = null,
    ) : CollectiblesRoute

    /** @property txId the purchase that failed, so Get assistance tells support which one */
    @Serializable
    data class PackOpenFailed(val txId: String) : CollectiblesRoute

    @Serializable
    data object Inventory : CollectiblesRoute

    @Serializable
    data object ActivityLog : CollectiblesRoute

    @Serializable
    data class NftDetails(
        val nftAddress: String,
        val ownership: CollectibleNftOwnership,
    ) : CollectiblesRoute
}