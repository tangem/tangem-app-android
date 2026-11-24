package com.tangem.features.jointaccount.main.component

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import java.util.concurrent.atomic.AtomicBoolean

/** Every screen of the flow watches the same account, so one compromised update is reported by each of them */
internal class JointAccountCompromiseExit(
    private val userWalletId: UserWalletId,
    private val alert: JointAccountCompromisedAlert,
    private val closeFlow: () -> Unit,
) {

    private val isExited = AtomicBoolean(false)

    fun exit() {
        if (!isExited.compareAndSet(false, true)) return

        closeFlow()
        alert.show(userWalletId = userWalletId)
    }
}