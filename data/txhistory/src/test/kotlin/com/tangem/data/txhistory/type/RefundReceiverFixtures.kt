package com.tangem.data.txhistory.type

import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider

internal fun refundReceiverProvider(receiver: String): JointRefundReceiverProvider =
    object : JointRefundReceiverProvider {

        override suspend fun refundReceiver(): String = receiver

        override suspend fun invalidate() = Unit
    }