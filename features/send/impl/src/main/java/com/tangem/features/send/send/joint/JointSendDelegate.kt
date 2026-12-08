package com.tangem.features.send.send.joint

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.resolveFeeToken
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointTransferPayloadCodec
import com.tangem.domain.jointaccount.safe.JointYieldIntentFactory
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.joint.EstimateJointOperationFeeUseCase
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import javax.inject.Inject

/** What the send flow needs from the joint account domain: the account itself, its fee coin and the fee estimate */
@Suppress("LongParameterList")
internal class JointSendDelegate @Inject constructor(
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val estimateJointOperationFeeUseCase: EstimateJointOperationFeeUseCase,
    private val createJointOperationUseCase: CreateJointOperationUseCase,
    private val payloadCodec: JointTransferPayloadCodec,
    private val networkReader: JointNetworkReader,
    private val gasTokenResolver: JointGasTokenResolver,
    private val yieldIntentFactory: JointYieldIntentFactory,
    private val yieldCodec: JointYieldPayloadCodec,
) {

    suspend fun findJointAccount(userWalletId: UserWalletId, account: Account.Joint): JointAccount? {
        return jointAccountListSupplier(userWalletId = userWalletId)
            .firstOrNull()
            .orEmpty()
            .firstOrNull { it.cryptoAccountId.equals(account.accountId.value, ignoreCase = true) }
    }

    /** An unreadable chain is taken as deployed: no note beats a setup fee that is not charged */
    suspend fun isSafeDeployed(userWalletId: UserWalletId, network: Network): Boolean {
        return networkReader.isSafeDeployed(userWalletId = userWalletId, network = network).getOrElse { true }
    }

    /**
     * The Safe pays the fee in the network's coin unless a Smart Gas token is picked. The regular fee-paid lookup
     * resolves the coin among personal accounts, so for a joint token the account's own coin is taken; without it
     * the fee has no fiat part.
     */
    suspend fun resolveFeeCurrencyStatus(
        userWalletId: UserWalletId,
        account: Account.Joint,
        status: CryptoCurrencyStatus,
    ): CryptoCurrencyStatus? {
        if (status.currency is CryptoCurrency.Coin) return status

        val coin = account.cryptoCurrencies
            .firstOrNull { it is CryptoCurrency.Coin && it.network == status.currency.network }
            ?: return null

        return getAccountCurrencyStatusUseCase
            .invokeSync(userWalletId = userWalletId, currency = coin)
            .getOrNull()
            ?.status
    }

    suspend fun loadFee(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
        amountUM: AmountState,
        destinationUM: DestinationUM,
    ): Either<GetFeeError, TransactionFee> = either {
        val feeCall = createFeeCall(
            userWalletId = userWalletId,
            currencyStatus = currencyStatus,
            amountUM = amountUM,
            destinationUM = destinationUM,
        ).bind()

        estimateJointOperationFeeUseCase
            .inCoin(
                userWalletId = userWalletId,
                network = currencyStatus.currency.network,
                calls = listOf(feeCall.call),
                isGasSimulated = feeCall.isGasSimulated,
            )
            .bind()
    }

    /** @param feeCurrencyStatus the fee currency the user picked, `null` to let the estimate choose */
    @Suppress("LongParameterList")
    suspend fun loadFeeExtended(
        userWalletId: UserWalletId,
        account: Account.Joint,
        currencyStatus: CryptoCurrencyStatus,
        feeCoinStatus: CryptoCurrencyStatus,
        feeCurrencyStatus: CryptoCurrencyStatus?,
        amountUM: AmountState,
        destinationUM: DestinationUM,
    ): Either<GetFeeError, TransactionFeeExtended> = either {
        val feeCall = createFeeCall(
            userWalletId = userWalletId,
            currencyStatus = currencyStatus,
            amountUM = amountUM,
            destinationUM = destinationUM,
        ).bind()

        estimateJointOperationFeeUseCase(
            userWalletId = userWalletId,
            account = account,
            network = currencyStatus.currency.network,
            calls = listOf(feeCall.call),
            isGasSimulated = feeCall.isGasSimulated,
            feeCoinStatus = feeCoinStatus,
            pickedFeeCurrencyStatus = feeCurrencyStatus,
        ).bind()
    }

    suspend fun prepareOperation(
        account: Account.Joint,
        currencyStatus: CryptoCurrencyStatus,
        amount: BigDecimal,
        destinationUM: DestinationUM,
        feeTokenStatus: CryptoCurrencyStatus?,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> = either {
        val userWalletId = account.accountId.userWalletId
        val feeToken = feeTokenStatus?.currency as? CryptoCurrency.Token
        val currency = currencyStatus.currency
        val network = currency.network
        val transfer = ensureNotNull(JointTransferIntentFactory.create(amount, destinationUM, currency)) {
            JointOperationCreateError.InvalidPayload
        }
        val intent = createIntent(userWalletId, currencyStatus, transfer).bind()
        val gasToken = gasTokenResolver.resolveFeeToken(network = network, feeToken = feeToken)
            .mapLeft(JointOperationCreateError::Failed)
            .bind()
        // A fee token in Yield Mode is held by the module, so the operation withdraws the fee from it
        val isFeeTokenInYieldMode = feeTokenStatus != null && feeToken != null &&
            feeTokenStatus.value.yieldSupply != null
        val feeModuleAddress = if (isFeeTokenInYieldMode) {
            networkReader.getYieldModuleAddress(userWalletId = userWalletId, network = network)
                .mapLeft(JointOperationCreateError::Failed)
                .bind()
        } else {
            null
        }

        when (intent) {
            is JointOperationIntent.Transfer -> createJointOperationUseCase.prepare(
                account = account,
                network = network,
                intent = intent.transfer,
                gasToken = gasToken,
                feeModuleAddress = feeModuleAddress,
            )
            is JointOperationIntent.Yield -> createJointOperationUseCase.prepareYield(
                account = account,
                network = network,
                intent = intent.yield,
                gasToken = gasToken,
                feeModuleAddress = feeModuleAddress,
            )
        }.bind()
    }

    private suspend fun createFeeCall(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
        amountUM: AmountState,
        destinationUM: DestinationUM,
    ): Either<GetFeeError, FeeCall> = either {
        val currency = currencyStatus.currency
        val transfer = ensureNotNull(JointTransferIntentFactory.create(amountUM, destinationUM, currency)) {
            GetFeeError.DataError(IllegalStateException("The joint transfer form is incomplete"))
        }
        val intent = createIntent(userWalletId, currencyStatus, transfer)
            .mapLeft { GetFeeError.DataError(IllegalStateException("The Yield Module address is not read")) }
            .bind()
        val call = when (intent) {
            is JointOperationIntent.Transfer -> payloadCodec.encode(intent.transfer)
            is JointOperationIntent.Yield -> yieldCodec.encode(intent.yield)?.singleOrNull()
        }

        ensureNotNull(call) { GetFeeError.DataError(IllegalStateException("The joint transfer cannot be encoded")) }

        FeeCall(call = call, isGasSimulated = intent is JointOperationIntent.Yield)
    }

    /** @property isGasSimulated a call of the Yield Module is priced by the simulation, as the operation will be */
    private class FeeCall(val call: SafeInnerCall, val isGasSimulated: Boolean)

    // As in a personal send: a token with a Yield Mode status leaves through its module, which holds what the
    // provider has, so a plain ERC-20 transfer would only reach the part left on the account
    private suspend fun createIntent(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
        transfer: JointTransferIntent,
    ): Either<JointOperationCreateError, JointOperationIntent> {
        val token = currencyStatus.currency as? CryptoCurrency.Token
        if (token == null || transfer !is JointTransferIntent.Erc20 || currencyStatus.value.yieldSupply == null) {
            return Either.Right(JointOperationIntent.Transfer(transfer = transfer))
        }

        return yieldIntentFactory
            .send(
                userWalletId = userWalletId,
                token = token,
                recipient = transfer.recipient,
                amountWei = transfer.amountWei,
            )
            .map { JointOperationIntent.Yield(yield = it) }
    }

    suspend fun submitOperation(
        prepared: PreparedJointOperation.Creation,
    ): Either<JointOperationCreateError, CreateJointOperationUseCase.SubmitResult> {
        return createJointOperationUseCase.submit(prepared = prepared)
    }
}