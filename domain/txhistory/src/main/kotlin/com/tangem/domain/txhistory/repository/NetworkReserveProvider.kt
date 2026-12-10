package com.tangem.domain.txhistory.repository

import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigDecimal

/** The reserve a network locks on an account to keep it alive, as the network requires it now */
interface NetworkReserveProvider {

    /**
     * @return the reserve in whole units of the coin of [network]; `null` when the network has none or it is not
     * known
     */
    suspend fun reserveOf(userWalletId: UserWalletId, network: Network): BigDecimal?
}