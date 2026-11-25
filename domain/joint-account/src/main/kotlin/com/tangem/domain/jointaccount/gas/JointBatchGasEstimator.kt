package com.tangem.domain.jointaccount.gas

import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import java.math.BigInteger

/**
 * Simulates the calls of a batch one after another on shared state, as sent by the Safe of the wallet's joint
 * account in [Network] — a later call sees what an earlier one changed, which a per-call node estimate cannot.
 */
interface JointBatchGasEstimator {

    suspend fun estimate(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
    ): JointBatchGasEstimate
}

sealed interface JointBatchGasEstimate {

    /** @property gas the sum over the calls, without any margin */
    data class Estimated(val gas: BigInteger) : JointBatchGasEstimate

    data object Reverted : JointBatchGasEstimate

    data object Unavailable : JointBatchGasEstimate
}