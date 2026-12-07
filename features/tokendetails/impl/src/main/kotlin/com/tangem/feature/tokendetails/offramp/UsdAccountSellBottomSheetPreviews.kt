package com.tangem.feature.tokendetails.offramp

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

@Preview(name = "Sell options", widthDp = 402, heightDp = 874)
@Composable
private fun SellOptionsPreview() {
    SellSheetPreview(titleTokenName = "Ethereum") {
        UsdAccountSellOptions(badge = UsdAccountSellBadge.Active, onBankTransfer = {}, onMoonpay = {})
    }
}

@Preview(name = "Activate USD Account", widthDp = 402, heightDp = 874)
@Composable
private fun SellActivationPreview() {
    SellSheetPreview {
        UsdAccountSellActivation(isColdWallet = true, onActivate = {}, onTerms = {})
    }
}

@Preview(name = "Swap to USD Account", widthDp = 402, heightDp = 874)
@Composable
private fun SellSwapPreview() {
    SellTransferPreview(source = ethereum, isSend = false)
}

@Preview(name = "Send to USD Account", widthDp = 402, heightDp = 874)
@Composable
private fun SellSendPreview() {
    SellTransferPreview(source = polygonUsdc, isSend = true)
}

@Composable
private fun SellTransferPreview(source: CryptoCurrency, isSend: Boolean) {
    SellSheetPreview {
        UsdAccountSellTransfer(
            source = source,
            state = UsdAccountSellTransferUM(destination = polygonUsdc, isSend = isSend, isTransferEnabled = true),
            onAccount = {},
            onTransfer = {},
        )
    }
}

@Composable
private fun SellSheetPreview(titleTokenName: String? = null, content: @Composable () -> Unit) {
    TangemThemePreviewRedesign(alwaysShowBottomSheets = true) {
        UsdAccountSellBottomSheet(titleTokenName = titleTokenName, onBack = {}, onClose = {}, content = content)
    }
}

private val ethereum = CryptoCurrency.Coin(
    id = CryptoCurrency.ID.fromValue("coin⟨ETHEREUM⟩ethereum"),
    network = previewNetwork(id = "ethereum", name = "Ethereum", symbol = "ETH"),
    name = "Ethereum",
    symbol = "ETH",
    decimals = 18,
    iconUrl = null,
    isCustom = false,
)

private const val POLYGON_USDC_CONTRACT = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"

private val polygonUsdc = CryptoCurrency.Token(
    id = CryptoCurrency.ID.fromValue("token⟨POLYGON⟩usd-coin⚓$POLYGON_USDC_CONTRACT"),
    network = previewNetwork(id = "polygon", name = "Polygon", symbol = "POL"),
    name = "USDC",
    symbol = "USDC",
    decimals = 6,
    iconUrl = null,
    isCustom = false,
    contractAddress = POLYGON_USDC_CONTRACT,
)

private fun previewNetwork(id: String, name: String, symbol: String): Network = Network(
    id = Network.ID(value = id, derivationPath = Network.DerivationPath.None),
    name = name,
    currencySymbol = symbol,
    derivationPath = Network.DerivationPath.None,
    isTestnet = false,
    standardType = Network.StandardType.ERC20,
    hasFiatFeeRate = false,
    canHandleTokens = true,
    transactionExtrasType = Network.TransactionExtrasType.NONE,
    nameResolvingType = Network.NameResolvingType.NONE,
)