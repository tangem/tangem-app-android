package com.tangem.features.txhistory.joint.requests.converter

import com.tangem.core.res.R
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.ContentSubtitle
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.core.ui.res.generated.icons.ic_chart_line_vertical_20
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.txhistory.converter.toSubtitle
import com.tangem.features.txhistory.joint.requests.model.JointCosignRequest
import com.tangem.features.txhistory.model.ResolvedOwner
import com.tangem.utils.StringsSigns
import com.tangem.utils.converter.Converter
import java.math.BigDecimal
import java.math.BigInteger
import com.tangem.core.ui.R as CoreUiR

internal class JointCosignRequestConverter(
    private val currency: CryptoCurrency,
    private val onClick: (operationId: String) -> Unit,
) : Converter<JointCosignRequest, TransactionItemUM> {

    override fun convert(value: JointCosignRequest): TransactionItemUM = when (value) {
        is JointCosignRequest.Transfer -> transfer(request = value)
        is JointCosignRequest.Yield -> yield(request = value)
    }

    private fun transfer(request: JointCosignRequest.Transfer): TransactionItemUM = sending(
        request = request,
        amountWei = request.transfer.intent.amountWei,
        recipient = request.recipient,
        onClick = { onClick(request.operation.operationId) },
    )

    // A repeated approve and a lone withdraw have no sheet, so such a row opens nothing
    private fun yield(request: JointCosignRequest.Yield): TransactionItemUM = when (val intent = request.yield.intent) {
        is JointYieldIntent.Send -> sending(
            request = request,
            amountWei = intent.amountWei,
            recipient = request.recipient,
            onClick = { onClick(request.operation.operationId) },
        )
        is JointYieldIntent.Enable -> yieldMode(
            request = request,
            title = resourceReference(R.string.transaction_history_enabling_yield_mode),
            direction = ContentSubtitle.Direction.TO,
            onClick = { onClick(request.operation.operationId) },
        )
        is JointYieldIntent.Disable -> yieldMode(
            request = request,
            title = resourceReference(R.string.transaction_history_disabling_yield_mode),
            direction = ContentSubtitle.Direction.FROM,
            onClick = { onClick(request.operation.operationId) },
        )
        is JointYieldIntent.Approve -> yieldMode(
            request = request.copy(balance = null),
            title = resourceReference(R.string.common_approving),
            direction = ContentSubtitle.Direction.TO,
        )
        // Never listed on its own: it only closes an operation whose fee is paid with a token in Yield Mode
        is JointYieldIntent.Withdraw -> yieldMode(
            request = request.copy(balance = null),
            title = resourceReference(R.string.common_withdrawing),
            direction = ContentSubtitle.Direction.FROM,
        )
    }

    private fun sending(
        request: JointCosignRequest,
        amountWei: BigInteger,
        recipient: ResolvedOwner?,
        onClick: () -> Unit,
    ) = TransactionItemUM.Content(
        txHash = request.operation.operationId,
        amount = StringsSigns.MINUS + amountWei.toBigDecimal().movePointLeft(currency.decimals).formatted(),
        currencySymbol = currency.symbol,
        status = request.status(),
        icon = TxIcon.Vector(Icons.ic_arrow_up_20),
        title = resourceReference(R.string.common_sending),
        subtitle = recipient?.toSubtitle(direction = ContentSubtitle.Direction.TO)
            ?: ContentSubtitle.Plain(TextReference.EMPTY),
        onClick = onClick,
    )

    // The whole balance goes to the provider or comes back from it, so the row carries it without a sign
    private fun yieldMode(
        request: JointCosignRequest.Yield,
        title: TextReference,
        direction: ContentSubtitle.Direction,
        onClick: () -> Unit = {},
    ) = TransactionItemUM.Content(
        txHash = request.operation.operationId,
        amount = request.balance?.formatted(),
        currencySymbol = currency.symbol,
        status = request.status(),
        icon = TxIcon.Vector(Icons.ic_chart_line_vertical_20),
        title = title,
        subtitle = ContentSubtitle.Provider(
            direction = direction,
            name = resourceReference(R.string.yield_module_provider),
            iconResId = CoreUiR.drawable.img_aave_22,
        ),
        onClick = onClick,
    )

    private fun JointCosignRequest.status(): TransactionItemUM.Content.Status {
        return if (operation.status == JointOperation.Status.AWAITING_SIGNATURES) {
            TransactionItemUM.Content.Status.PendingSignature
        } else {
            TransactionItemUM.Content.Status.Unconfirmed
        }
    }

    private fun BigDecimal.formatted(): String {
        return format { crypto(symbol = "", decimals = currency.displayDecimals) }.trim()
    }
}