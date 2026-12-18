package com.tangem.domain.transaction.usecase.joint

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.blockchain.common.transaction.TransactionFee
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.SafeTxGasBuilder
import com.tangem.domain.jointaccount.gas.resolveFeeToken
import com.tangem.domain.jointaccount.model.SafeGasToken
import com.tangem.domain.jointaccount.model.SafeInnerCall
import com.tangem.domain.jointaccount.model.SafeTx
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.utils.extensions.orZero
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal

/**
 * The fee the Safe of [Account.Joint] refunds for an operation carrying the given calls. The estimate reuses the
 * [SafeTxGasBuilder] the creation path signs with, so both see the same figure.
 */
class EstimateJointOperationFeeUseCase(
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val gasBuilder: SafeTxGasBuilder,
    private val networkReader: JointNetworkReader,
    private val gasTokenResolver: JointGasTokenResolver,
) {

    /** @param isGasSimulated as in [SafeTxGasBuilder.buildCalls] */
    suspend fun inCoin(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
        isGasSimulated: Boolean,
    ): Either<GetFeeError, TransactionFee> {
        return buildCoinSafeTx(
            userWalletId = userWalletId,
            network = network,
            calls = calls,
            isGasSimulated = isGasSimulated,
        ).map(JointOperationFeeConverter(network = network)::convert)
    }

    /**
     * The fee in the currency the user picked: the Smart Gas token [pickedFeeCurrencyStatus] names, or the coin when
     * it names the coin. With nothing picked the coin pays unless the Safe's coin balance falls short of the fee;
     * then the account's Smart Gas token with the largest balance that covers it does. The coin figure is always
     * kept as the native fee, which the fee-token list compares with the coin balance.
     *
     * @param isGasSimulated as in [SafeTxGasBuilder.buildCalls]
     * @param yieldSwitch set when the operation turns Yield Mode of a token on or off: that token then pays the fee
     * by the rule the switch names
     */
    @Suppress("LongParameterList")
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        account: Account.Joint,
        network: Network,
        calls: List<SafeInnerCall>,
        isGasSimulated: Boolean,
        feeCoinStatus: CryptoCurrencyStatus,
        pickedFeeCurrencyStatus: CryptoCurrencyStatus?,
        yieldSwitch: JointYieldSwitchFee? = null,
    ): Either<GetFeeError, TransactionFeeExtended> = either {
        val priced = priced(
            userWalletId = userWalletId,
            account = account,
            network = network,
            calls = calls,
            isGasSimulated = isGasSimulated,
            feeCoinStatus = feeCoinStatus,
            pickedFeeCurrencyStatus = pickedFeeCurrencyStatus,
            yieldSwitch = yieldSwitch,
        ).bind()
        ensure(priced.isCovered) { GetFeeError.GaslessError.NotEnoughFunds }

        priced.fee
    }

    /**
     * As [invoke], but a picked token short of its fee is still priced, so the fee can be shown next to the reason
     * it cannot be paid.
     */
    @Suppress("LongParameterList")
    suspend fun priced(
        userWalletId: UserWalletId,
        account: Account.Joint,
        network: Network,
        calls: List<SafeInnerCall>,
        isGasSimulated: Boolean,
        feeCoinStatus: CryptoCurrencyStatus,
        pickedFeeCurrencyStatus: CryptoCurrencyStatus?,
        yieldSwitch: JointYieldSwitchFee? = null,
    ): Either<GetFeeError, PricedFee> = either {
        val coinSafeTx = buildCoinSafeTx(
            userWalletId = userWalletId,
            network = network,
            calls = calls,
            isGasSimulated = isGasSimulated,
        ).bind()
        val nativeFee = JointOperationFeeConverter(network = network).convert(coinSafeTx)
        val coinFee = TransactionFeeExtended(
            transactionFee = nativeFee,
            feeTokenId = feeCoinStatus.currency.id,
            nativeFee = nativeFee,
        )

        val quote = TokenQuote(
            userWalletId = userWalletId,
            calls = calls,
            coinSafeTx = coinSafeTx,
            nativeFee = nativeFee,
            yieldSwitch = yieldSwitch,
        )
        // Whether the coin covers its fee is weighed by the screen, against the balance it shows
        val pricedInCoin = PricedFee(fee = coinFee, isCovered = true)
        if (pickedFeeCurrencyStatus != null) {
            if (pickedFeeCurrencyStatus.currency !is CryptoCurrency.Token) return@either pricedInCoin
            return@either quoteInToken(quote = quote, tokenStatus = pickedFeeCurrencyStatus).bind()
        }

        val coinBalance = feeCoinStatus.value.amount.orZero()
        if (coinBalance >= nativeFee.normal.amount.value.orZero()) return@either pricedInCoin

        findSmartGasTokenFee(account = account, network = network, quote = quote) ?: pricedInCoin
    }

    private suspend fun findSmartGasTokenFee(account: Account.Joint, network: Network, quote: TokenQuote): PricedFee? {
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
                quoteInToken(quote = quote, tokenStatus = tokenStatus).getOrNull()?.takeIf(PricedFee::isCovered)
            }
    }

    private suspend fun quoteInToken(
        quote: TokenQuote,
        tokenStatus: CryptoCurrencyStatus,
    ): Either<GetFeeError, PricedFee> = either {
        val feeToken = tokenStatus.currency as CryptoCurrency.Token
        val network = feeToken.network
        val gasToken = gasTokenResolver.resolveFeeToken(network = network, feeToken = feeToken)
            .onLeft { TangemLogger.e("Unable to price the joint fee in ${feeToken.symbol}", it) }
            .mapLeft(GetFeeError.GaslessError::DataError)
            .bind()

        val tokenSafeTx = buildTokenSafeTx(quote = quote, gasToken = gasToken, tokenStatus = tokenStatus).bind()
        val tokenFee = JointOperationFeeConverter(network = network, feeToken = feeToken, gasToken = gasToken)
            .convert(tokenSafeTx)

        val feeAmount = tokenFee.normal.amount.value.orZero()
        // A token entering Yield Mode must keep at least one minimal unit to be supplied after the fee
        val reserved = if (quote.switchRule(feeToken) == YieldModuleSameTokenRule.Enter) {
            BigDecimal.ONE.movePointLeft(feeToken.decimals)
        } else {
            BigDecimal.ZERO
        }

        PricedFee(
            fee = TransactionFeeExtended(
                transactionFee = tokenFee,
                feeTokenId = feeToken.id,
                nativeFee = quote.nativeFee,
            ),
            isCovered = tokenStatus.value.amount.orZero() >= feeAmount + reserved,
        )
    }

    private suspend fun buildTokenSafeTx(
        quote: TokenQuote,
        gasToken: SafeGasToken,
        tokenStatus: CryptoCurrencyStatus,
    ): Either<GetFeeError, SafeTx> = either {
        // A token leaving Yield Mode is back on the account by the time the Safe pays, so nothing is withdrawn for it
        val isReturnedByOperation = quote.switchRule(tokenStatus.currency) == YieldModuleSameTokenRule.Exit
        if (gasToken !is SafeGasToken.Token || tokenStatus.value.yieldSupply == null || isReturnedByOperation) {
            // The same reading the builder would price in the token: its coin price already carries the margin
            return@either quote.coinSafeTx.copy(
                gasPrice = gasToken.gasPriceInTokenCurrency(coinGasPrice = quote.coinSafeTx.gasPrice),
                gasToken = gasToken.address,
            )
        }

        // The fee is withdrawn from the Yield Module by one more call, and its gas is part of the fee
        val network = tokenStatus.currency.network
        val moduleAddress = networkReader
            .getYieldModuleAddress(userWalletId = quote.userWalletId, network = network)
            .mapLeft(GetFeeError.GaslessError::DataError)
            .bind()

        gasBuilder
            .buildWithFeeWithdraw(
                userWalletId = quote.userWalletId,
                network = network,
                calls = quote.calls,
                gasToken = gasToken,
                moduleAddress = moduleAddress,
            )
            .mapLeft(GetFeeError.GaslessError::DataError)
            .bind()
    }

    private suspend fun buildCoinSafeTx(
        userWalletId: UserWalletId,
        network: Network,
        calls: List<SafeInnerCall>,
        isGasSimulated: Boolean,
    ): Either<GetFeeError, SafeTx> = gasBuilder
        .buildCalls(
            userWalletId = userWalletId,
            network = network,
            calls = calls,
            gasToken = SafeGasToken.Coin,
            isGasSimulated = isGasSimulated,
        )
        .mapLeft(GetFeeError::DataError)

    /** What pricing the fee in a token starts from: the calls the operation carries and its fee in the coin */
    private class TokenQuote(
        val userWalletId: UserWalletId,
        val calls: List<SafeInnerCall>,
        val coinSafeTx: SafeTx,
        val nativeFee: TransactionFee,
        val yieldSwitch: JointYieldSwitchFee?,
    ) {

        fun switchRule(feeCurrency: CryptoCurrency): YieldModuleSameTokenRule? {
            return yieldSwitch?.rule?.takeIf { yieldSwitch.tokenId == feeCurrency.id }
        }
    }
}

/**
 * A fee and whether the currency it is priced in can pay it
 *
 * @property isCovered `false` only for a token: its balance falls short of [fee]
 */
data class PricedFee(val fee: TransactionFeeExtended, val isCovered: Boolean)

/**
 * The token whose Yield Mode an operation turns on or off, and how it may pay the fee of that operation
 *
 * @property rule as for a personal account: [YieldModuleSameTokenRule.Enter] leaves a part to be supplied,
 * [YieldModuleSameTokenRule.Exit] pays from what the operation itself returns to the account
 */
data class JointYieldSwitchFee(val tokenId: CryptoCurrency.ID, val rule: YieldModuleSameTokenRule)