package com.tangem.features.txhistory.joint.operation.model

import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.domain.jointaccount.model.JointOperationRejectError
import com.tangem.core.res.R as CoreResR

/**
 * The initiator cancels the operation for everyone, any other member only declines it — two different questions
 * before the same request.
 */
internal class JointOperationRefusalMessages(
    private val onConfirm: () -> Unit,
) {

    fun confirmation(isInitiator: Boolean): DialogMessage {
        val (title, message, action) = if (isInitiator) {
            Triple(
                CoreResR.string.joint_operation_cancel_alert_title,
                CoreResR.string.joint_operation_delete_alert_message,
                CoreResR.string.common_confirm,
            )
        } else {
            Triple(
                CoreResR.string.joint_operation_decline_alert_title,
                CoreResR.string.joint_operation_decline_alert_message,
                CoreResR.string.common_decline,
            )
        }

        return DialogMessage(
            title = resourceReference(title),
            message = resourceReference(message),
            firstActionBuilder = {
                EventMessageAction(title = resourceReference(action), isWarning = true, onClick = onConfirm)
            },
            secondActionBuilder = { cancelAction() },
        )
    }

    fun error(error: JointOperationRejectError): DialogMessage? = when (error) {
        JointOperationRejectError.OperationNotFound -> null
        JointOperationRejectError.ThresholdReached -> DialogMessage(
            title = resourceReference(CoreResR.string.joint_operation_threshold_reached_title),
            message = resourceReference(CoreResR.string.joint_operation_threshold_reached_subtitle),
            firstActionBuilder = {
                EventMessageAction(title = resourceReference(CoreResR.string.common_got_it), onClick = {})
            },
        )
        JointOperationRejectError.NotAMember,
        is JointOperationRejectError.Failed,
        -> DialogMessage(
            title = resourceReference(CoreResR.string.common_error),
            message = resourceReference(CoreResR.string.common_something_went_wrong),
        )
    }
}