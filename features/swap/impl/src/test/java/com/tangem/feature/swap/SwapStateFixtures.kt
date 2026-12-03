package com.tangem.feature.swap

import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.PreparedSwapConfigState
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.PermissionDataState
import com.tangem.feature.swap.domain.models.ui.PriceImpact
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.domain.models.ui.TokenSwapInfo
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createToken
import io.mockk.mockk
import java.math.BigDecimal

internal fun createHotWallet(walletId: UserWalletId = UserWalletId(stringValue = "0123456789ABCDEF")): UserWallet.Hot =
    UserWallet.Hot(
        name = "Hot",
        walletId = walletId,
        hotWalletId = mockk(relaxed = true),
        wallets = null,
        isBackedUp = true,
    )

internal fun createSwapCurrencyStatus(
    currency: CryptoCurrency = createCoin(),
    wallet: UserWallet = createHotWallet(),
    value: CryptoCurrencyStatus.Value = CryptoCurrencyStatus.Loading,
): SwapCurrencyStatus = SwapCurrencyStatus(
    userWallet = wallet,
    status = CryptoCurrencyStatus(currency = currency, value = value),
    account = Account.Personal.createMainAccount(wallet.walletId),
)

internal fun createTokenSwapInfo(
    amount: String = "1.0",
    status: SwapCurrencyStatus = createSwapCurrencyStatus(),
): TokenSwapInfo = TokenSwapInfo(
    tokenAmount = SwapAmount(value = BigDecimal(amount), decimals = status.currency.decimals),
    amountFiat = BigDecimal.ZERO,
    swapCurrencyStatus = status,
)

@Suppress("LongParameterList")
internal fun createQuotesLoadedState(
    provider: SwapProvider,
    fromAmount: String = "1.0",
    from: SwapCurrencyStatus = createSwapCurrencyStatus(),
    to: SwapCurrencyStatus = createSwapCurrencyStatus(currency = createToken()),
    balanceStatus: SwapBalanceStatus = SwapBalanceStatus.Sufficient,
    permissionState: PermissionDataState = PermissionDataState.Empty,
    swapDataModel: SwapDataModel? = null,
): SwapState.QuotesLoadedState = SwapState.QuotesLoadedState(
    fromTokenInfo = createTokenSwapInfo(amount = fromAmount, status = from),
    toTokenInfo = createTokenSwapInfo(amount = "0.5", status = to),
    swapProvider = provider,
    priceImpact = PriceImpact.Empty,
    preparedSwapConfigState = PreparedSwapConfigState(balanceStatus = balanceStatus, hasOutgoingTransaction = false),
    permissionState = permissionState,
    swapDataModel = swapDataModel,
    minAdaValue = null,
)