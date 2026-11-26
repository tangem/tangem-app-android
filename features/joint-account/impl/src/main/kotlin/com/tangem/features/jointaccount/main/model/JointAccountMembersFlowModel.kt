package com.tangem.features.jointaccount.main.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.features.jointaccount.compromised.JointAccountCompromiseCallback
import com.tangem.features.jointaccount.compromised.JointAccountCompromisedAlert
import com.tangem.features.jointaccount.main.JointAccountMembersComponent
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/** Every screen of the flow watches the same account, so one compromised update is reported by each of them */
@ModelScoped
internal class JointAccountMembersFlowModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val jointAccountCompromisedAlert: JointAccountCompromisedAlert,
) : Model(), JointAccountCompromiseCallback {

    private val params = paramsContainer.require<JointAccountMembersComponent.Params>()

    private val isCompromiseReported = AtomicBoolean(false)

    override fun onCompromised() {
        if (!isCompromiseReported.compareAndSet(false, true)) return

        router.pop()
        jointAccountCompromisedAlert.show(userWalletId = params.userWalletId)
    }
}