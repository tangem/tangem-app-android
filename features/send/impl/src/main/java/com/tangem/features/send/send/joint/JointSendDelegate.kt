package com.tangem.features.send.send.joint

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.flatMap
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointOperationIntent
import com.tangem.domain.jointaccount.model.JointTransferIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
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
import com.tangem.features.send.api.subcomponents.destination.entity.DestinationUM
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigDecimal
import javax.inject.Inject

/** What the send flow needs from the joint account domain: the account itself, its fee coin and the fee estimate */
@Suppress("LongParameterList")
internal class JointSendDelegate @Inject constructor(
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val gasBuilder: SafeTxGasBuilder,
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

    /** The estimate reuses the [SafeTxGasBuilder] the creation path signs with, so both see the same figure */
    suspend fun loadFee(
        userWalletId: UserWalletId,
        currencyStatus: CryptoCurrencyStatus,
        amountUM: AmountState,
        destinationUM: DestinationUM,
    ): Either<GetFeeError, TransactionFee> = either {
        val network = currencyStatus.currency.network
        val feeCall = createFeeCall(
            userWalletId = userWalletId,
            currencyStatus = currencyStatus,
            amountUM = amountUM,
            destinationUM = destinationUM,
        ).bind()

        buildCoinSafeTx(userWalletId = userWalletId, network = network, feeCall = feeCall)
            .map(JointSendFeeConverter(network = network)::convert)
            .bind()
    }

    /**
     * The Smart Gas token [feeCurrencyStatus] names, or the coin when it names the coin. With nothing picked the coin
     * pays unless the Safe's coin balance falls short of the fee; then the account's Smart Gas token with the largest
     * balance that covers it does. The coin figure is always kept as the native fee, which the fee-token list
     * compares with the coin balance.
     */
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
        val currency = currencyStatus.currency
        val feeCall = createFeeCall(
            userWalletId = userWalletId,
            currencyStatus = currencyStatus,
            amountUM = amountUM,
            destinationUM = destinationUM,
        ).bind()
        val coinSafeTx = buildCoinSafeTx(userWalletId = userWalletId, network = currency.network, feeCall = feeCall)
            .bind()
        val nativeFee = JointSendFeeConverter(network = currency.network).convert(coinSafeTx)
        val coinFee = TransactionFeeExtended(
            transactionFee = nativeFee,
            feeTokenId = feeCoinStatus.currency.id,
            nativeFee = nativeFee,
        )

        val quote = TokenQuote(
            userWalletId = userWalletId,
            call = feeCall.call,
            coinSafeTx = coinSafeTx,
            nativeFee = nativeFee,
        )
        if (feeCurrencyStatus != null) {
            if (feeCurrencyStatus.currency !is CryptoCurrency.Token) return@either coinFee
            return@either quoteInToken(quote = quote, tokenStatus = feeCurrencyStatus).bind()
        }

        val coinBalance = feeCoinStatus.value.amount.orZero()
        if (coinBalance >= nativeFee.normal.amount.value.orZero()) return@either coinFee

        findSmartGasTokenFee(account = account, network = currency.network, quote = quote) ?: coinFee
    }

    private suspend fun findSmartGasTokenFee(
        account: Account.Joint,
        network: Network,
        quote: TokenQuote,
    ): TransactionFeeExtended? {
        val tokens = account.cryptoCurrencies
            .filter { it is CryptoCurrency.Token && it.network == network && it.id.rawCurrencyId != null }
        if (tokens.isEmpty()) return null

        val statusesByAccount = getAccountCurrencyStatusUseCase
            .invokeSync(userWalletId = quote.userWalletId, currencies = tokens)
            .getOrNull()
            .orEmpty()

        return statusesByAccount.entries
            .firstOrNull { (portfolio, _) -> portfolio.accountId == account.accountId }
            ?.value
            .orEmpty()
            .filter { it.value.amount.orZero() > BigDecimal.ZERO }
            .sortedByDescending { it.value.amount.orZero() }
            .firstNotNullOfOrNull { tokenStatus ->
                quoteInToken(quote = quote, tokenStatus = tokenStatus).getOrNull()
            }
    }

    private suspend fun quoteInToken(
        quote: TokenQuote,
        tokenStatus: CryptoCurrencyStatus,
    ): Either<GetFeeError, TransactionFeeExtended> = either {
        val feeToken = tokenStatus.currency as CryptoCurrency.Token
        val network = feeToken.network
        val gasToken = resolveGasToken(network = network, feeToken = feeToken)
            .onLeft { TangemLogger.e("Unable to price the joint fee in ${feeToken.symbol}", it) }
            .mapLeft(GetFeeError.GaslessError::DataError)
            .bind()

        val tokenSafeTx = buildTokenSafeTx(quote = quote, gasToken = gasToken, tokenStatus = tokenStatus).bind()
        val tokenFee = JointSendFeeConverter(network = network, feeToken = feeToken, gasToken = gasToken)
            .convert(tokenSafeTx)

        val feeTokenBalance = tokenStatus.value.amount.orZero()
        ensure(feeTokenBalance >= tokenFee.normal.amount.value.orZero()) { GetFeeError.GaslessError.NotEnoughFunds }

        TransactionFeeExtended(transactionFee = tokenFee, feeTokenId = feeToken.id, nativeFee = quote.nativeFee)
    }

    private suspend fun buildTokenSafeTx(
        quote: TokenQuote,
        gasToken: SafeGasToken,
        tokenStatus: CryptoCurrencyStatus,
    ): Either<GetFeeError, SafeTx> = either {
        if (gasToken !is SafeGasToken.Token || tokenStatus.value.yieldSupply == null) {
            // The same reading the builder would price in the token: its coin price already carries the margin
            return@either quote.coinSafeTx.copy(
                gasPrice = gasToken.gasPriceInTokenCurrency(coinGasPrice = quote.coinSafeTx.gasPrice),
                gasToken = gasToken.address,
            )
        }

        // The fee is withdrawn from the Yield Module by one more call, and its gas is part of the fee
        val network = tokenStatus.currency.network
        val moduleAddress = readYieldModuleAddress(quote.userWalletId, network)
            .mapLeft(GetFeeError.GaslessError::DataError)
            .bind()

        gasBuilder
            .buildWithFeeWithdraw(
                userWalletId = quote.userWalletId,
                network = network,
                calls = listOf(quote.call),
                gasToken = gasToken,
                moduleAddress = moduleAddress,
            )
            .mapLeft(GetFeeError.GaslessError::DataError)
            .bind()
    }

    private suspend fun readYieldModuleAddress(
        userWalletId: UserWalletId,
        network: Network,
    ): Either<Throwable, String> {
        return networkReader.getYieldModuleAddress(userWalletId = userWalletId, network = network)
    }

    /** What pricing the fee in a token starts from: the call the operation carries and its fee in the coin */
    private class TokenQuote(
        val userWalletId: UserWalletId,
        val call: SafeInnerCall,
        val coinSafeTx: SafeTx,
        val nativeFee: TransactionFee,
    )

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
        val gasToken = resolveGasToken(network = network, feeToken = feeToken)
            .mapLeft(JointOperationCreateError::Failed)
            .bind()
        // A fee token in Yield Mode is held by the module, so the operation withdraws the fee from it
        val isFeeTokenInYieldMode = feeTokenStatus != null && feeToken != null &&
            feeTokenStatus.value.yieldSupply != null
        val feeModuleAddress = if (isFeeTokenInYieldMode) {
            readYieldModuleAddress(userWalletId, network).mapLeft(JointOperationCreateError::Failed).bind()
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

    private suspend fun buildCoinSafeTx(
        userWalletId: UserWalletId,
        network: Network,
        feeCall: FeeCall,
    ): Either<GetFeeError, SafeTx> = gasBuilder
        .build(
            userWalletId = userWalletId,
            network = network,
            call = feeCall.call,
            gasToken = SafeGasToken.Coin,
            isGasSimulated = feeCall.isGasSimulated,
        )
        .mapLeft(GetFeeError::DataError)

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

    private suspend fun resolveGasToken(
        network: Network,
        feeToken: CryptoCurrency.Token?,
    ): Either<Throwable, SafeGasToken> {
        if (feeToken == null) return Either.Right(SafeGasToken.Coin)

        return gasTokenResolver.resolve(
            network = network,
            address = feeToken.contractAddress,
            rawCurrencyId = feeToken.id.rawCurrencyId,
        ).flatMap { gasToken ->
            gasToken?.let { Either.Right(it) }
                ?: Either.Left(IllegalStateException("Not a Smart Gas token: ${feeToken.contractAddress}"))
        }
    }
}