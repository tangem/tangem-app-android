package com.tangem.features.txhistory.joint.requests.model

import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.features.txhistory.model.ResolvedOwner
import java.math.BigDecimal

internal sealed interface JointCosignRequest {

    val operation: JointOperation

    data class Transfer(
        override val operation: JointOperation,
        val transfer: JointOperationTransfer,
        val recipient: ResolvedOwner,
    ) : JointCosignRequest

    /**
     * @property recipient who a token sent through its module goes to; `null` for the other Yield Mode operations
     * @property balance the token balance the operation supplies or returns; `null` while it is not loaded
     */
    data class Yield(
        override val operation: JointOperation,
        val yield: JointOperationYield,
        val recipient: ResolvedOwner?,
        val balance: BigDecimal?,
    ) : JointCosignRequest
}