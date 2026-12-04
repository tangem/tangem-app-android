package com.tangem.features.tangempay.withdraw.bank.model

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.address.EstimationFeeAddressFactory
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.moneyaccount.utils.MoneyAccountStatusOperations.getCryptoCurrencyStatus
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.CreateTransferTransactionUseCase
import com.tangem.domain.transaction.usecase.gasless.CreateAndSendGaslessTransactionUseCase
import com.tangem.domain.transaction.usecase.gasless.GetFeeForTokenUseCase
import com.tangem.domain.utils.convertToSdkAmount
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import javax.inject.Inject

internal class MoneyAccountTransfer @Inject constructor(
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val moneyAccountStatusSupplier: MoneyAccountStatusSupplier,
    private val createTransferTransactionUseCase: CreateTransferTransactionUseCase,
    private val getFeeForTokenUseCase: GetFeeForTokenUseCase,
    private val createAndSendGaslessTransactionUseCase: CreateAndSendGaslessTransactionUseCase,
) {

    private val estimationFeeAddressFactory = EstimationFeeAddressFactory()

    suspend fun estimateFee(userWalletId: UserWalletId, token: CryptoCurrency.Token): Either<GetFeeError, BigDecimal> =
        either {
            val source = source(userWalletId, token).bind()
            val value = source.status.value
            val balance = ensureNotNull(value.amount) { GetFeeError.UnknownError }
            val estimationAddress = estimationFeeAddressFactory.makeAddress(token.network.toBlockchain())
            quote(source = source, amount = balance, destination = estimationAddress).bind()
                .feeAmount
                .roundedUpToCents()
        }

    suspend fun send(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        amount: BigDecimal,
        destination: String,
        maxNetworkFee: BigDecimal,
        executorNonce: BigInteger? = null,
        onSigned: suspend (GaslessSignedMessage) -> Unit = {},
    ): Either<MoneyAccountTransferError, String> = either {
        val source = source(userWalletId, token).getOrElse { notSent(step = "account lookup", cause = it) }
        if (source.isOwnAddress(destination)) {
            notSent(step = "destination check", cause = "it is the account's own address")
        }
        val quote = quote(source = source, amount = amount, destination = destination)
            .getOrElse { notSent(step = "network fee", cause = it) }
        if (quote.feeAmount > maxNetworkFee) {
            TangemLogger.withTag(TAG).i("Money account transfer held, network fee ${quote.feeAmount} > $maxNetworkFee")
            raise(MoneyAccountTransferError.NetworkFeeIncreased(quote.feeAmount.roundedUpToCents()))
        }
        val balance = source.status.value.amount ?: notSent(step = "balance lookup", cause = "no amount")
        val total = amount + quote.feeAmount
        if (total > balance) notSent(step = "balance check", cause = "$total > $balance")
        val feeTransaction = createTransferTransactionUseCase(
            amount = amount.convertToSdkAmount(source.status),
            fee = quote.fee.transactionFee.normal,
            memo = null,
            destination = destination,
            userWalletId = userWalletId,
            network = token.network,
        ).getOrElse { notSent(step = "transaction build", cause = it) }
        val txHash = createAndSendGaslessTransactionUseCase.sendTracked(
            userWallet = source.userWallet,
            transactionData = feeTransaction,
            fee = quote.fee,
            executorNonce = executorNonce,
            onSigned = onSigned,
        ).getOrElse { failure -> raise(failure.toTransferError()) }
        TangemLogger.withTag(TAG).i("Money account transfer sent: $txHash", shouldSanitize = false)
        txHash
    }

    private suspend fun source(userWalletId: UserWalletId, token: CryptoCurrency.Token): Either<GetFeeError, Source> =
        either {
            val userWallet = getUserWalletUseCase(userWalletId).mapLeft { GetFeeError.UnknownError }.bind()
            val status = ensureNotNull(
                moneyAccountStatusSupplier.getSyncOrNull(userWalletId).getCryptoCurrencyStatus(token).getOrNull(),
            ) { GetFeeError.UnknownError }
            Source(userWalletId = userWalletId, userWallet = userWallet, token = token, status = status)
        }

    private suspend fun quote(source: Source, amount: BigDecimal, destination: String): Either<GetFeeError, Quote> =
        either {
            val transaction = createTransferTransactionUseCase(
                amount = amount.convertToSdkAmount(source.status),
                memo = null,
                destination = destination,
                userWalletId = source.userWalletId,
                network = source.token.network,
            ).mapLeft(GetFeeError::DataError).bind()
            val fee = getFeeForTokenUseCase(
                userWallet = source.userWallet,
                token = source.token,
                transactionData = transaction,
                sentAmount = amount,
            ).bind()
            val feeAmount = ensureNotNull(fee.transactionFee.normal.amount.value) { GetFeeError.UnknownError }
            Quote(fee = fee, feeAmount = feeAmount)
        }

    private fun Raise<MoneyAccountTransferError>.notSent(step: String, cause: Any): Nothing {
        TangemLogger.withTag(TAG).e("Money account transfer not sent, $step failed: $cause")
        raise(MoneyAccountTransferError.NotSent)
    }

    private fun GaslessSendFailure.toTransferError(): MoneyAccountTransferError {
        TangemLogger.withTag(TAG).e("Money account transfer failed: $this")
        return when (this) {
            GaslessSendFailure.Cancelled -> MoneyAccountTransferError.Cancelled
            is GaslessSendFailure.NotSent -> MoneyAccountTransferError.NotSent
            is GaslessSendFailure.OutcomeUnknown -> MoneyAccountTransferError.OutcomeUnknown
        }
    }

    private class Source(
        val userWalletId: UserWalletId,
        val userWallet: UserWallet,
        val token: CryptoCurrency.Token,
        val status: CryptoCurrencyStatus,
    ) {
        fun isOwnAddress(address: String): Boolean = status.value.networkAddress?.availableAddresses.orEmpty()
            .any { own -> own.value.equals(address, ignoreCase = true) }
    }

    private class Quote(val fee: TransactionFeeExtended, val feeAmount: BigDecimal)

    private fun BigDecimal.roundedUpToCents(): BigDecimal = setScale(CENTS_SCALE, RoundingMode.CEILING)
}

internal sealed interface MoneyAccountTransferError {

    data object Cancelled : MoneyAccountTransferError

    data object NotSent : MoneyAccountTransferError

    data object OutcomeUnknown : MoneyAccountTransferError

    data class NetworkFeeIncreased(val networkFee: BigDecimal) : MoneyAccountTransferError
}

private const val TAG = "MoneyAccountTransfer"
private const val CENTS_SCALE = 2