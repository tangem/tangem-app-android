package com.tangem.domain.earn.vault

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal

/** The wrapped coin amount the user closed the unwrap notice at; the notice returns only once more is owed */
interface EarnVaultUnwrapDismissStore {

    fun dismissedOwed(userWalletId: UserWalletId, key: String): Flow<BigDecimal?>

    suspend fun dismiss(userWalletId: UserWalletId, key: String, owed: BigDecimal)

    suspend fun forget(userWalletId: UserWalletId, key: String)
}