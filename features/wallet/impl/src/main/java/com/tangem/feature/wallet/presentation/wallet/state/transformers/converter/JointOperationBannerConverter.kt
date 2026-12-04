package com.tangem.feature.wallet.presentation.wallet.state.transformers.converter

import androidx.annotation.StringRes
import com.tangem.common.ui.cosign.CosignRequestBannerUM
import com.tangem.common.ui.cosign.SignatureProgressUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.percent
import com.tangem.domain.jointaccount.model.JointOperationTransfer
import com.tangem.domain.jointaccount.model.JointOperationYield
import com.tangem.domain.jointaccount.model.JointPendingOperation
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.isSending
import com.tangem.feature.wallet.presentation.wallet.state.model.JointOperationBannerUM
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal
import java.math.BigInteger
import com.tangem.core.ui.R as CoreUiR

/**
 * @param yieldSupplyApyMap the APY a token would earn in Yield Mode, see `YieldSupplyApyFlowUseCase`
 */
internal class JointOperationBannerConverter(
    private val isBalanceHidden: Boolean,
    private val yieldSupplyApyMap: Map<String, BigDecimal>,
    private val onBannerClick: (JointPendingOperation) -> Unit,
) : Converter<List<JointPendingOperation>, ImmutableList<JointOperationBannerUM>> {

    override fun convert(value: List<JointPendingOperation>): ImmutableList<JointOperationBannerUM> {
        return value
            .sortedWith(compareBy({ it.hasOwnSignature }, { it.threshold - it.collected }))
            .mapNotNull { operation ->
                val texts = texts(operation) ?: return@mapNotNull null

                JointOperationBannerUM(
                    operationId = operation.operationId,
                    banner = CosignRequestBannerUM(
                        title = texts.title,
                        subtitle = texts.subtitle,
                        progress = SignatureProgressUM(
                            collected = operation.collected,
                            total = operation.threshold,
                        ),
                        // The sheet of switching Yield Mode is not there yet, so such a banner opens nothing
                        onClick = { onBannerClick(operation) }.takeIf { operation.subject.isSending },
                    ),
                )
            }
            .toImmutableList()
    }

    /** `null` for an operation no banner is drawn for */
    private fun texts(operation: JointPendingOperation): Texts? = when (val subject = operation.subject) {
        is JointOperationTransfer -> sending(
            operation = operation,
            amountWei = subject.intent.amountWei,
            recipient = subject.intent.recipient,
        )
        is JointOperationYield -> when (val intent = subject.intent) {
            // A token earning yield is sent through its module; for the member it is the same transfer
            is JointYieldIntent.Send -> sending(
                operation = operation,
                amountWei = intent.amountWei,
                recipient = intent.recipient,
            )
            is JointYieldIntent.Enable -> Texts(
                title = requested(
                    operation = operation,
                    ownId = CoreUiR.string.joint_operation_banner_title_yield_enable_own,
                    memberId = CoreUiR.string.joint_operation_banner_title_yield_enable,
                ),
                subtitle = yieldApyPercentOf(currency = subject.currency, yieldModuleApyMap = yieldSupplyApyMap)
                    ?.let { apyPercent ->
                        resourceReference(
                            id = CoreUiR.string.joint_operation_banner_subtitle_yield_enable,
                            formatArgs = wrappedList(apyPercent.toPercentText()),
                        )
                    }
                    ?: TextReference.EMPTY,
            )
            is JointYieldIntent.Disable -> Texts(
                title = requested(
                    operation = operation,
                    ownId = CoreUiR.string.joint_operation_banner_title_yield_disable_own,
                    memberId = CoreUiR.string.joint_operation_banner_title_yield_disable,
                ),
                subtitle = resourceReference(CoreUiR.string.joint_operation_banner_subtitle_yield_disable),
            )
            is JointYieldIntent.Approve,
            is JointYieldIntent.Withdraw,
            -> null
        }
    }

    private fun sending(operation: JointPendingOperation, amountWei: BigInteger, recipient: String): Texts {
        val currency = operation.subject.currency
        val amount = amountWei.toBigDecimal().movePointLeft(currency.decimals).format { crypto(currency) }

        return Texts(
            title = if (operation.isOwn) {
                resourceReference(
                    id = CoreUiR.string.joint_operation_banner_title_own,
                    formatArgs = wrappedList(currency.symbol),
                )
            } else {
                resourceReference(
                    id = CoreUiR.string.joint_operation_banner_title,
                    formatArgs = wrappedList(initiatorOf(operation), currency.symbol),
                )
            },
            subtitle = resourceReference(
                id = CoreUiR.string.joint_operation_banner_subtitle,
                formatArgs = wrappedList(amount.orMaskWithStars(isBalanceHidden), shorten(recipient)),
            ),
        )
    }

    private fun requested(operation: JointPendingOperation, @StringRes ownId: Int, @StringRes memberId: Int) =
        if (operation.isOwn) {
            resourceReference(ownId)
        } else {
            resourceReference(id = memberId, formatArgs = wrappedList(initiatorOf(operation)))
        }

    // The backend sends a percent (4.5), the formatter takes the fraction it means (0.045)
    private fun BigDecimal.toPercentText(): String {
        return movePointLeft(PERCENT_POINT_SHIFT).format { percent(canBeLower = true) }
    }

    private class Texts(val title: TextReference, val subtitle: TextReference)

    /**
     * The roster may not name the initiator yet; their address says who it is without inventing a name. The
     * backend can also report no initiator at all, and an empty actor would render the title as " wants to
     * send Ethereum" — so the banner says a member did it rather than nobody.
     */
    private fun initiatorOf(operation: JointPendingOperation): TextReference {
        val named = operation.initiatorName ?: operation.initiatorAddress?.let(::shorten)

        return named?.let(::stringReference)
            ?: resourceReference(CoreUiR.string.joint_account_invite_members_member)
    }

    private fun shorten(address: String): String {
        if (address.length <= PREFIX_LENGTH + SUFFIX_LENGTH) return address

        return address.take(PREFIX_LENGTH) + ELLIPSIS + address.takeLast(SUFFIX_LENGTH)
    }

    private companion object {
        const val PREFIX_LENGTH = 5
        const val SUFFIX_LENGTH = 4
        const val ELLIPSIS = "..."
        const val PERCENT_POINT_SHIFT = 2
    }
}