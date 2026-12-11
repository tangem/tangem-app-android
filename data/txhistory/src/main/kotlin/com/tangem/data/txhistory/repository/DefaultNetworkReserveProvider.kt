package com.tangem.data.txhistory.repository

import com.tangem.blockchain.common.ReserveAmountProvider
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import com.tangem.domain.walletmanager.WalletManagersFacade
import java.math.BigDecimal
import javax.inject.Inject

/** The reserve is the one the wallet manager of the network holds: it is read from the node when the wallet updates */
internal class DefaultNetworkReserveProvider @Inject constructor(
    private val walletManagersFacade: WalletManagersFacade,
) : NetworkReserveProvider {

    override suspend fun reserveOf(userWalletId: UserWalletId, network: Network): BigDecimal? {
        val walletManager = walletManagersFacade.getOrCreateWalletManager(userWalletId, network)

        return (walletManager as? ReserveAmountProvider)?.getReserveAmount()
    }
}