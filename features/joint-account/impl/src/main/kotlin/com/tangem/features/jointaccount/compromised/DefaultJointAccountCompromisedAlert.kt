package com.tangem.features.jointaccount.compromised

import com.tangem.core.decompose.di.GlobalUiMessageSender
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.account.status.supplier.SingleAccountStatusListSupplier
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.SendFeedbackEmailUseCase
import com.tangem.domain.feedback.models.FeedbackEmailType
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.JointAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.coroutines.AppCoroutineScope
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.tangem.core.res.R as CoreResR

internal class DefaultJointAccountCompromisedAlert @Inject constructor(
    @GlobalUiMessageSender private val uiMessageSender: UiMessageSender,
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase,
    private val sendFeedbackEmailUseCase: SendFeedbackEmailUseCase,
    private val appScope: AppCoroutineScope,
    private val singleAccountStatusListSupplier: SingleAccountStatusListSupplier,
) : JointAccountCompromisedAlert {

    override fun show(userWalletId: UserWalletId) {
        uiMessageSender.send(
            DialogMessage(
                title = resourceReference(CoreResR.string.joint_account_compromised_title),
                message = resourceReference(CoreResR.string.joint_account_compromised_message),
                firstActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(CoreResR.string.common_contact_support),
                        onClick = { openSupport(userWalletId) },
                    )
                },
                secondActionBuilder = {
                    EventMessageAction(
                        title = resourceReference(CoreResR.string.common_cancel),
                        onClick = onDismissRequest,
                    )
                },
            ),
        )
    }

    /**
     * Waits for the account's verified status rather than taking the first snapshot: on a cold start the joint
     * status is still loading, and a loading account is not a trusted one. No verdict in time blocks it too.
     */
    override suspend fun showIfCompromised(userWalletId: UserWalletId, accountId: String): Boolean {
        val trust = withTimeoutOrNull(STATUS_TIMEOUT) {
            singleAccountStatusListSupplier(userWalletId)
                .mapNotNull { list -> list.accountStatuses.firstOrNull { it.accountId.value == accountId } }
                .mapNotNull { status -> status.trustOrNull() }
                .first()
        } ?: Trust.COMPROMISED

        if (trust == Trust.COMPROMISED) show(userWalletId = userWalletId)
        return trust != Trust.VERIFIED
    }

    /** `null` while the joint status is loading or unavailable — the composition has not been verified yet */
    private fun AccountStatus.trustOrNull(): Trust? {
        if (this !is AccountStatus.Joint) return Trust.VERIFIED

        return when (value) {
            is JointAccountStatusValue.Loading,
            is JointAccountStatusValue.Error.Unavailable,
            -> null
            is JointAccountStatusValue.Error.Compromised -> Trust.COMPROMISED
            is JointAccountStatusValue.Error.NoAddress -> Trust.NO_ADDRESS
            else -> Trust.VERIFIED
        }
    }

    private enum class Trust {
        VERIFIED,

        /** Nothing to warn about, but nothing to open either: the account waits for the address synchronization */
        NO_ADDRESS,
        COMPROMISED,
    }

    private fun openSupport(userWalletId: UserWalletId) {
        appScope.launch {
            val metaInfo = getWalletMetaInfoUseCase(userWalletId).getOrNull() ?: return@launch
            sendFeedbackEmailUseCase(type = FeedbackEmailType.DirectUserRequest(walletMetaInfo = metaInfo))
        }
    }

    private companion object {
        val STATUS_TIMEOUT = 10.seconds
    }
}