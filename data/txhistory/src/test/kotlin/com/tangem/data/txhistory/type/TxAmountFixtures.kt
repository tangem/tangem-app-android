package com.tangem.data.txhistory.type

import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.txhistory.models.type.TxAmount
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxStatus
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import io.mockk.coEvery
import io.mockk.mockk
import java.math.BigDecimal

private val currencyFactory = CryptoCurrencyFactory(excludedBlockchains = ExcludedBlockchains())

private val defaultCoin: CryptoCurrency.Coin by lazy { MockCryptoCurrencyFactory().ethereum }

private const val DEFAULT_CONTRACT = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"

internal fun coinAmount(
    coin: CryptoCurrency.Coin = defaultCoin,
    value: BigDecimal? = BigDecimal.ONE,
) = TxAmount(currency = coin, value = value)

/** The token as the detector builds it for what only a transaction names: no backend id, no icon */
@Suppress("LongParameterList")
internal fun customToken(
    network: Network = defaultCoin.network,
    contractAddress: String = DEFAULT_CONTRACT,
    symbol: String = "TKN",
    decimals: Int = 6,
    name: String = symbol,
): CryptoCurrency.Token = currencyFactory.createToken(
    network = network,
    rawId = null,
    name = name,
    symbol = symbol,
    decimals = decimals,
    contractAddress = contractAddress,
)

/** The token as the app caches it for a network: it has the id of the backend and an icon */
@Suppress("LongParameterList")
internal fun cachedToken(
    network: Network = defaultCoin.network,
    id: String = "token",
    contractAddress: String = DEFAULT_CONTRACT,
    symbol: String = "TKN",
    decimals: Int = 6,
    name: String = symbol,
): CryptoCurrency.Token = currencyFactory.createToken(
    network = network,
    rawId = CryptoCurrency.RawID(id),
    name = name,
    symbol = symbol,
    decimals = decimals,
    contractAddress = contractAddress,
)

internal fun tokenAmount(
    token: CryptoCurrency.Token = customToken(),
    value: BigDecimal? = BigDecimal.ONE,
) = TxAmount(currency = token, value = value)

@Suppress("LongParameterList")
internal fun tokenAmount(
    network: Network,
    contractAddress: String = DEFAULT_CONTRACT,
    symbol: String = "TKN",
    decimals: Int = 6,
    name: String = symbol,
    value: BigDecimal? = BigDecimal.ONE,
) = tokenAmount(customToken(network, contractAddress, symbol, decimals, name), value)

internal fun transferType(
    amount: TxAmount = coinAmount(),
    isOutgoing: Boolean = true,
    counterparty: String? = null,
    yieldWithdrawal: TxType.Yield.Withdraw? = null,
) = TxType.Transfer(
    amount = amount,
    isOutgoing = isOutgoing,
    counterparty = counterparty,
    yieldWithdrawal = yieldWithdrawal,
)

internal fun result(
    type: TxType,
    feeType: TxFeeType = TxFeeType.None,
    status: TxStatus = TxStatus.Confirmed,
) = TxTypeResult(type = type, feeType = feeType, status = status)

/** What a test about the type and the fee of a transaction compares: the status is another fact */
internal val TxTypeResult.typeAndFee: Pair<TxType, TxFeeType> get() = type to feeType

internal fun currencyResolver(
    coin: CryptoCurrency.Coin = defaultCoin,
    cachedTokens: Set<CryptoCurrency.Token> = emptySet(),
    requestToken: (String) -> Unit = {},
    isCaseSensitive: Boolean = false,
) = CurrencyResolver(
    coin = coin,
    knownTokens = cachedTokens,
    requestToken = requestToken,
    factory = currencyFactory,
    isCaseSensitive = isCaseSensitive,
)

internal fun stakeType(amount: TxAmount? = null, validatorAddress: String? = null, reward: TxAmount? = null) =
    TxType.Staking.Stake(amount = amount, validatorAddress = validatorAddress, reward = reward)

internal fun unstakeType(amount: TxAmount? = null, validatorAddress: String? = null) =
    TxType.Staking.Unstake(amount = amount, validatorAddress = validatorAddress)

internal fun stakeWithdrawType(amount: TxAmount? = null, validatorAddress: String? = null) =
    TxType.Staking.Withdraw(amount = amount, validatorAddress = validatorAddress)

internal fun restakeType(amount: TxAmount? = null, validatorAddress: String? = null) =
    TxType.Staking.Restake(amount = amount, validatorAddress = validatorAddress)

internal fun claimRewardsType(amount: TxAmount? = null) = TxType.Staking.ClaimRewards(amount = amount)

internal fun voteType(votes: List<TxType.Staking.Vote.Ballot> = emptyList()) = TxType.Staking.Vote(votes = votes)

internal fun incentiveClaimType(reward: TxAmount? = null) = TxType.IncentiveClaim(reward = reward)

internal fun accountActivationType(
    received: TxAmount = coinAmount(),
    sender: String? = null,
    reserve: TxAmount? = null,
) = TxType.AccountActivation(received = received, sender = sender, reserve = reserve)

internal fun yieldDepositType(
    tokenContract: String? = null,
    amount: TxAmount? = null,
    moduleAddress: String? = null,
) = TxType.Yield.Deposit(tokenContract = tokenContract, amount = amount, moduleAddress = moduleAddress)

internal fun yieldTopUpType(amount: TxAmount? = null, moduleAddress: String? = null) =
    TxType.Yield.TopUp(amount = amount, moduleAddress = moduleAddress)

internal fun yieldExitType(
    tokenContract: String? = null,
    amount: TxAmount? = null,
    moduleAddress: String? = null,
) = TxType.Yield.Exit(tokenContract = tokenContract, amount = amount, moduleAddress = moduleAddress)

internal fun yieldWithdrawType(
    tokenContract: String? = null,
    requestedAmount: BigDecimal? = null,
    amount: TxAmount? = null,
    moduleAddress: String? = null,
) = TxType.Yield.Withdraw(
    tokenContract = tokenContract,
    requestedAmount = requestedAmount,
    amount = amount,
    moduleAddress = moduleAddress,
)

internal fun networkReserveProvider(reserve: BigDecimal? = null): NetworkReserveProvider = mockk {
    coEvery { reserveOf(any(), any()) } returns reserve
}