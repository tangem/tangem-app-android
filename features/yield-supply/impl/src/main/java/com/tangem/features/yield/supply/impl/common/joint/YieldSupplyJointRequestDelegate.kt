package com.tangem.features.yield.supply.impl.common.joint

import arrow.core.Either
import arrow.core.left
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.arkivanov.decompose.router.slot.dismiss
import com.tangem.common.ui.blockaid.BlockaidSheetUM
import com.tangem.common.ui.cosign.CosignRequestBannerUM
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase.SubmitResult
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.jointaccount.blockaid.JointBlockaidSheetKind
import com.tangem.features.yield.supply.impl.R
import com.tangem.features.yield.supply.impl.common.YieldSupplyAlertFactory
import com.tangem.features.yield.supply.impl.common.toPickedFeeCurrencyError
import com.tangem.features.yield.supply.impl.subcomponents.notifications.YieldSupplyNotificationsUpdateTrigger
import com.tangem.features.yield.supply.impl.subcomponents.notifications.entity.YieldSupplyNotificationData
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.BigInteger
import javax.inject.Inject

/**
 * The part of a Yield Mode sheet that differs for a token of a joint account, which the models of the sheets that
 * turn the mode on and off hand over to it. A joint account does not send the transaction itself: it creates a
 * request the other members sign. So the delegate gives the sheet the banner with the signatures it takes, the fee
 * of the request, and creates the request when the button is tapped — with the Blockaid sheet and the alerts.
 */
internal class YieldSupplyJointRequestDelegate @Inject constructor(
    private val operations: YieldSupplyJointOperations,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val notificationsUpdateTrigger: YieldSupplyNotificationsUpdateTrigger,
    private val alertFactory: YieldSupplyAlertFactory,
) {

    /** The sheet that asks about a request Blockaid did not find safe; it carries the request it asks about */
    val blockaidNavigation = SlotNavigation<BlockaidSheet>()

    fun isRequired(currency: CryptoCurrency): Boolean = currency.isJoint

    /** How many signatures the switch takes; `null` when the account [token] is held in is not found */
    fun banner(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        switch: YieldSupplyJointSwitch,
    ): Flow<CosignRequestBannerUM?> = flow {
        val owner = operations.findOwner(userWalletId = userWalletId, token = token)
        emit(owner?.let { createBanner(owner = it, switch = switch) })
    }

    /**
     * The fee of the request, or the error the sheet shows instead
     *
     * @param maxNetworkFee the most the processor may charge for one supply, in the smallest units of the token
     * @param pickedFeeCurrencyStatus the fee currency the user picked, `null` to let the estimate choose
     * @param isRebuilt the fee is loaded because the request of the previous one no longer fitted the Yield Mode state
     */
    suspend fun loadFee(
        userWalletId: UserWalletId,
        switch: YieldSupplyJointSwitch,
        tokenStatus: CryptoCurrencyStatus,
        maxNetworkFee: BigInteger,
        pickedFeeCurrencyStatus: CryptoCurrencyStatus?,
        isRebuilt: Boolean = false,
    ): Either<GetFeeError, YieldSupplyJointFee> {
        return estimate(
            userWalletId = userWalletId,
            switch = switch,
            tokenStatus = tokenStatus,
            maxNetworkFee = maxNetworkFee,
            pickedFeeCurrencyStatus = pickedFeeCurrencyStatus,
        )
            .map { fee -> YieldSupplyJointFee(fee = fee, maxNetworkFee = maxNetworkFee, isRebuilt = isRebuilt) }
            .onLeft { TangemLogger.e("Unable to estimate the fee of the joint Yield Mode request: $it") }
            .mapLeft { if (pickedFeeCurrencyStatus != null) it.toPickedFeeCurrencyError() else it }
    }

    /** Tells the notifications of the sheet about the [fee], or why there is none */
    suspend fun notifyAboutFee(fee: Either<GetFeeError, YieldSupplyJointFee>, isProcessorFeeHigh: Boolean = false) {
        notificationsUpdateTrigger.triggerUpdate(
            data = YieldSupplyNotificationData(
                feeValue = fee.getOrNull()?.feeValue,
                feeError = fee.fold(
                    ifLeft = { it },
                    ifRight = { GetFeeError.GaslessError.NotEnoughFunds.takeUnless { _ -> it.isCovered } },
                ),
                shouldShowHighFeeNotification = fee.isRight() && isProcessorFeeHigh,
            ),
        )
    }

    private suspend fun estimate(
        userWalletId: UserWalletId,
        switch: YieldSupplyJointSwitch,
        tokenStatus: CryptoCurrencyStatus,
        maxNetworkFee: BigInteger,
        pickedFeeCurrencyStatus: CryptoCurrencyStatus?,
    ): Either<GetFeeError, YieldSupplyJointOperations.Fee> {
        val owner = (tokenStatus.currency as? CryptoCurrency.Token)
            ?.let { operations.findOwner(userWalletId = userWalletId, token = it) }
            ?: return GetFeeError.DataError(IllegalStateException("The joint account is not found")).left()

        return operations.loadFee(
            switch = switch,
            owner = owner,
            tokenStatus = tokenStatus,
            maxNetworkFee = maxNetworkFee,
            pickedFeeCurrencyStatus = pickedFeeCurrencyStatus,
        )
    }

    /**
     * The request is built over the state of the moment, with the cap and the fee currency [fee] was estimated with.
     *




     * rebuilt once more, an alert explains the failure
     */
    @Suppress("LongParameterList")
    fun create(
        scope: CoroutineScope,
        userWallet: UserWallet,
        switch: YieldSupplyJointSwitch,
        tokenStatus: CryptoCurrencyStatus,
        fee: YieldSupplyJointFee,
        onCreated: () -> Unit,
        onNotCreated: () -> Unit,
        onStateMoved: () -> Unit,
    ) {
        val attempt = Attempt(
            scope = scope,
            userWallet = userWallet,
            currency = tokenStatus.currency,
            onCreated = onCreated,
            onNotCreated = onNotCreated,
            onStateMoved = onStateMoved.takeUnless { fee.isRebuilt },
        )
        scope.launch {
            val token = tokenStatus.currency as? CryptoCurrency.Token
            val owner = token?.let { operations.findOwner(userWalletId = userWallet.walletId, token = it) }
            if (owner == null || !ensureWalletLinkedUseCase(userWallet)) {
                onNotCreated()
                return@launch
            }

            operations
                .prepare(
                    switch = switch,
                    owner = owner,
                    tokenStatus = tokenStatus,
                    maxNetworkFee = fee.maxNetworkFee,
                    feeCurrencyStatus = fee.feeCurrencyStatus,
                )
                .fold(
                    ifLeft = { error ->
                        if (error is JointOperationCreateError.AlreadyCreated) {
                            onCreated()
                        } else {
                            showError(attempt = attempt, error = error)
                        }
                    },
                    ifRight = { prepared -> onPrepared(attempt = attempt, prepared = prepared) },
                )
        }
    }

    fun blockaidSheetUM(sheet: BlockaidSheet): BlockaidSheetUM {
        val close = { closeBlockaidSheet(sheet) }
        return when (sheet.kind) {
            JointBlockaidSheetKind.RISKY -> BlockaidSheetUM.risky(
                primaryButton = BlockaidSheetUM.ButtonUM(
                    text = resourceReference(R.string.joint_blockaid_create_anyway),
                    hasTangemIcon = sheet.attempt.userWallet is UserWallet.Cold,
                    onClick = { onCreateAnywayClick(sheet) },
                ),
                secondaryButton = BlockaidSheetUM.ButtonUM(
                    text = resourceReference(R.string.common_cancel),
                    onClick = close,
                ),
                onClose = close,
            )
            JointBlockaidSheetKind.MALICIOUS -> BlockaidSheetUM.malicious(
                primaryButton = BlockaidSheetUM.ButtonUM(
                    text = resourceReference(R.string.common_got_it),
                    onClick = close,
                ),
                onClose = close,
            )
        }
    }

    private suspend fun onPrepared(attempt: Attempt, prepared: PreparedJointOperation.Creation) {
        when (val kind = JointBlockaidSheetKind.of(prepared.verdict)) {
            null -> submit(attempt = attempt, prepared = prepared)
            JointBlockaidSheetKind.RISKY,
            JointBlockaidSheetKind.MALICIOUS,
            -> blockaidNavigation.activate(BlockaidSheet(kind = kind, attempt = attempt, prepared = prepared))
        }
    }

    private suspend fun submit(attempt: Attempt, prepared: PreparedJointOperation.Creation) {
        operations.submit(prepared = prepared).fold(
            ifLeft = { error -> showError(attempt = attempt, error = error) },
            ifRight = { result ->
                when (result) {
                    SubmitResult.Created -> attempt.onCreated()
                    is SubmitResult.Rebuilt -> onPrepared(attempt = attempt, prepared = result.prepared)
                }
            },
        )
    }

    private fun onCreateAnywayClick(sheet: BlockaidSheet) {
        val prepared = sheet.prepared ?: return
        blockaidNavigation.dismiss()
        sheet.attempt.scope.launch { submit(attempt = sheet.attempt, prepared = prepared) }
    }

    private fun closeBlockaidSheet(sheet: BlockaidSheet) {
        blockaidNavigation.dismiss()
        sheet.attempt.onNotCreated()
    }

    private fun showError(attempt: Attempt, error: JointOperationCreateError) {
        if (error is JointOperationCreateError.Malicious) {
            // Closing the sheet is what tells the attempt that nothing is created
            blockaidNavigation.activate(
                BlockaidSheet(kind = JointBlockaidSheetKind.MALICIOUS, attempt = attempt, prepared = null),
            )
            return
        }

        attempt.onNotCreated()
        when (error) {
            is JointOperationCreateError.UserCancelled,
            is JointOperationCreateError.AlreadyCreated,
            is JointOperationCreateError.Malicious,
            -> Unit
            is JointOperationCreateError.SlotBusy -> alertFactory.getJointRequestNoticeState(
                titleRes = R.string.joint_account_send_operation_in_progress_title,
                messageRes = R.string.joint_account_send_operation_in_progress_subtitle,
            )
            is JointOperationCreateError.AccountNotReady -> alertFactory.getJointRequestNoticeState(
                titleRes = R.string.joint_account_send_not_activated_title,
                messageRes = R.string.joint_account_send_not_activated_subtitle,
            )
            is JointOperationCreateError.NetworkStateMoved,
            is JointOperationCreateError.RefundReceiverMoved,
            -> alertFactory.getJointRequestNoticeState(
                titleRes = R.string.joint_account_send_network_changed_title,
                messageRes = R.string.joint_account_send_network_changed_subtitle,
            )
            is JointOperationCreateError.YieldStateMoved -> attempt.onStateMoved?.invoke() ?: run {
                TangemLogger.e("Unable to create the rebuilt joint Yield Mode request: $error")
                alertFactory.getGenericErrorState(onFailedTxEmailClick = { onSupportClick(attempt, error.toString()) })
            }
            is JointOperationCreateError.CompositionMismatch -> {
                TangemLogger.e("Unable to create the joint Yield Mode request: $error")
                alertFactory.getJointRequestBlockedState(onSupportClick = { onSupportClick(attempt, error.toString()) })
            }
            is JointOperationCreateError.Failed -> {
                TangemLogger.e("Unable to create the joint Yield Mode request", error.cause)
                alertFactory.getGenericErrorState(
                    onFailedTxEmailClick = { onSupportClick(attempt, error.cause.localizedMessage.orEmpty()) },
                )
            }
            is JointOperationCreateError.InvalidPayload,
            is JointOperationCreateError.YieldStateReached,
            -> {
                TangemLogger.e("Unable to create the joint Yield Mode request: $error")
                alertFactory.getGenericErrorState(onFailedTxEmailClick = { onSupportClick(attempt, error.toString()) })
            }
        }
    }

    private fun onSupportClick(attempt: Attempt, errorMessage: String) {
        attempt.scope.launch {
            alertFactory.onFailedTxEmailClick(
                userWallet = attempt.userWallet,
                cryptoCurrency = attempt.currency,
                errorMessage = errorMessage,
            )
        }
    }

    private fun createBanner(
        owner: YieldSupplyJointOperations.Owner,
        switch: YieldSupplyJointSwitch,
    ): CosignRequestBannerUM {
        val threshold = owner.jointAccount.threshold
        val descriptionRes = when (switch) {
            YieldSupplyJointSwitch.Enable -> R.string.yield_module_joint_signatures_description
            YieldSupplyJointSwitch.Disable -> R.string.yield_module_joint_signatures_disable_description
        }
        return CosignRequestBannerUM(
            title = pluralReference(
                id = R.plurals.joint_account_send_signatures_required_banner,
                count = threshold,
                formatArgs = wrappedList(threshold),
            ),
            subtitle = resourceReference(
                id = descriptionRes,
                formatArgs = wrappedList(threshold.toString(), owner.jointAccount.membersCount.toString()),
            ),
        )
    }

    /** @property prepared the request that is submitted if the user confirms; `null` when there is nothing to */
    class BlockaidSheet internal constructor(
        val kind: JointBlockaidSheetKind,
        internal val attempt: Attempt,
        internal val prepared: PreparedJointOperation.Creation?,
    )

    /**
     * One tap on the button of the sheet: who creates the request, and where the outcome is reported
     *
     * @property onStateMoved `null` when the request was rebuilt already, so it is not rebuilt once more
     */
    internal class Attempt(
        val scope: CoroutineScope,
        val userWallet: UserWallet,
        val currency: CryptoCurrency,
        val onCreated: () -> Unit,
        val onNotCreated: () -> Unit,
        val onStateMoved: (() -> Unit)?,
    )
}

/**
 * The fee a request of a joint account is shown with
 *

 * @property isRebuilt the request of the fee shown before no longer fitted the Yield Mode state of the token
 */
internal class YieldSupplyJointFee(
    private val fee: YieldSupplyJointOperations.Fee,
    val maxNetworkFee: BigInteger,
    val isRebuilt: Boolean = false,
) {
    val extended: TransactionFeeExtended get() = fee.fee
    val feeCurrencyStatus: CryptoCurrencyStatus get() = fee.feeCurrencyStatus
    val feeCoinStatus: CryptoCurrencyStatus get() = fee.feeCoinStatus

    /** `false` when the fee is priced in a token whose balance falls short of it: such a fee is shown, not paid */
    val isCovered: Boolean get() = fee.isCovered
    val feeValue: BigDecimal
        get() {
            val amount = extended.transactionFee.normal.amount
            return amount.value.orZero()
        }

    /** The fee as the sheet keeps a fee a token pays; `null` when the coin of the network pays */
    val tokenFee: TransactionFeeExtended? get() = fee.fee.takeIf { feeCurrencyStatus.currency is CryptoCurrency.Token }
}