package com.tangem.domain.collectibles.activitylog

import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.domain.models.account.CollectiblesVaultBalance
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.pagination.BatchAction
import com.tangem.pagination.BatchFlow
import com.tangem.pagination.BatchListState
import com.tangem.pagination.BatchingContext

data class CollectibleVaultTransfersListConfig(val userWalletId: UserWalletId, val vault: CollectiblesVaultBalance?)

typealias CollectibleVaultTransfersBatchingContext = BatchingContext<Int, CollectibleVaultTransfersListConfig, Nothing>

typealias CollectibleVaultTransfersBatchAction = BatchAction<Int, CollectibleVaultTransfersListConfig, Nothing>

typealias CollectibleVaultTransfersBatchFlow = BatchFlow<Int, List<CollectibleVaultTransfer>, Nothing>

typealias CollectibleVaultTransfersBatchListState = BatchListState<Int, List<CollectibleVaultTransfer>>