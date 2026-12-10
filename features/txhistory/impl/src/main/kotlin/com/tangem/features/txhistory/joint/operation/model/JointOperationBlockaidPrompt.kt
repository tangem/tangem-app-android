package com.tangem.features.txhistory.joint.operation.model

import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidSource
import com.tangem.features.jointaccount.analytics.JointBlockaidAnalyticsSender
import com.tangem.features.jointaccount.blockaid.JointBlockaidSheetKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import com.tangem.core.res.R as CoreResR

/**
 * The Blockaid sheet a signing stops at: a risky operation waits there for the user's word, a malicious one is only
 * declined.
 */
internal class JointOperationBlockaidPrompt(
    private val analyticsSender: JointBlockaidAnalyticsSender,
    private val blockchain: String,
    private val isColdWallet: Boolean,
) {

    private val prompt = MutableStateFlow<Prompt?>(null)

    val isShown: Boolean get() = prompt.value != null

    fun sheet(onSignAnyway: () -> Unit, onDecline: () -> Unit): Flow<BlockaidSheetUM?> = prompt.map { prompt ->
        prompt?.toSheet(onSignAnyway = onSignAnyway, onDecline = onDecline)
    }

    /** @return `true` when the verdict of [signing] stops it at the sheet, `false` when it goes on */
    fun stop(signing: PendingSigning): Boolean {
        analyticsSender.sendCheck(BlockaidSource.Sign, signing.prepared.verdict, blockchain)
        val prompt = when (JointBlockaidSheetKind.of(signing.prepared.verdict)) {
            null -> return false
            JointBlockaidSheetKind.RISKY -> Prompt.Risky(signing)
            JointBlockaidSheetKind.MALICIOUS -> Prompt.Malicious
        }
        show(prompt)

        return true
    }

    /** The backend's own check refused the operation the app let through */
    fun showMalicious() {
        show(Prompt.Malicious)
    }

    /** The signing the user lets through from the risky sheet; `null` when no such sheet is shown */
    fun signAnyway(): PendingSigning? {
        val pending = (prompt.value as? Prompt.Risky)?.pending ?: return null
        close()
        analyticsSender.sendSignAnyway(source = BlockaidSource.Sign, blockchain = blockchain)

        return pending
    }

    fun close() {
        prompt.value = null
    }

    private fun show(prompt: Prompt) {
        this.prompt.value = prompt
        analyticsSender.sendSheetShown(source = BlockaidSource.Sign, kind = prompt.kind, blockchain = blockchain)
    }

    private fun Prompt.toSheet(onSignAnyway: () -> Unit, onDecline: () -> Unit): BlockaidSheetUM {
        val decline = BlockaidSheetUM.ButtonUM(
            text = resourceReference(CoreResR.string.joint_blockaid_decline_transaction),
            onClick = onDecline,
        )

        return when (this) {
            is Prompt.Risky -> BlockaidSheetUM.risky(
                primaryButton = BlockaidSheetUM.ButtonUM(
                    text = resourceReference(CoreResR.string.joint_blockaid_sign_anyway),
                    hasTangemIcon = isColdWallet,
                    onClick = onSignAnyway,
                ),
                secondaryButton = decline,
                onClose = ::close,
            )
            Prompt.Malicious -> BlockaidSheetUM.malicious(primaryButton = decline, onClose = ::close)
        }
    }

    /** A signing prepared for [operation], kept while its verdict is weighed */
    data class PendingSigning(val operation: JointOperationState, val prepared: PreparedJointOperation.Signing)

    private sealed interface Prompt {

        val kind: JointBlockaidSheetKind

        data class Risky(val pending: PendingSigning) : Prompt {
            override val kind = JointBlockaidSheetKind.RISKY
        }

        data object Malicious : Prompt {
            override val kind = JointBlockaidSheetKind.MALICIOUS
        }
    }
}