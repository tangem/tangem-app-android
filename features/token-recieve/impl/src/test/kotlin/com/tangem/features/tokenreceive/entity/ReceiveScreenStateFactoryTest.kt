package com.tangem.features.tokenreceive.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.res.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.assets.il_exchange_binance
import com.tangem.core.ui.res.generated.assets.il_exchange_bybit
import com.tangem.core.ui.res.generated.assets.il_exchange_coinbase
import com.tangem.core.ui.res.generated.assets.il_exchange_coinspot
import com.tangem.core.ui.res.generated.assets.il_exchange_crypto
import com.tangem.core.ui.res.generated.assets.il_exchange_kraken
import com.tangem.core.ui.res.generated.assets.il_exchange_mexc
import com.tangem.core.ui.res.generated.assets.il_exchange_okx
import com.tangem.core.ui.res.generated.assets.il_exchange_robinhood
import com.tangem.core.ui.res.generated.assets.il_exchange_uphold
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.domain.models.Asset
import com.tangem.domain.models.TokenReceiveType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.features.tokenreceive.createCoin
import com.tangem.features.tokenreceive.createToken
import com.tangem.features.tokenreceive.helper.ui.state.ReceiveHelperExchangeIconUM
import com.tangem.features.tokenreceive.ui.state.HowToReceiveUM
import com.tangem.features.tokenreceive.ui.state.ReceiveScreenUM
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class ReceiveScreenStateFactoryTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HowToReceive {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN asset and helper flag WHEN create THEN how to receive row shown only for currencies`(
            model: ReceiveHelperModel,
        ) {
            // Arrange
            val onHowToReceiveClick = {}
            val factory = createFactory(
                currency = createCoin(Blockchain.Bitcoin),
                asset = model.asset,
                shouldShowReceiveHelper = model.shouldShowReceiveHelper,
            )

            // Act
            val actual = factory.createScreen(addresses = emptyList(), onHowToReceiveClick = onHowToReceiveClick)

            // Assert
            assertThat(actual.howToReceive).isEqualTo(
                HowToReceiveUM(
                    icons = persistentListOf(
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_coinbase),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_robinhood),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_kraken),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_binance),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_crypto),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_uphold),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_okx),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_mexc),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_coinspot),
                        ReceiveHelperExchangeIconUM.Logo(Icons.il_exchange_bybit),
                    ),
                    onClick = onHowToReceiveClick,
                ).takeIf { model.isShown },
            )
        }

        private fun provideTestModels() = listOf(
            ReceiveHelperModel(asset = Asset.Currency, shouldShowReceiveHelper = true, isShown = true),
            ReceiveHelperModel(asset = Asset.NFT, shouldShowReceiveHelper = true, isShown = false),
            ReceiveHelperModel(asset = Asset.Currency, shouldShowReceiveHelper = false, isShown = false),
        )
    }

    data class ReceiveHelperModel(val asset: Asset, val shouldShowReceiveHelper: Boolean, val isShown: Boolean)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Texts {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN asset WHEN create THEN title subtitle notice and extras hint follow the receive rules`(
            model: TextsModel,
        ) {
            // Arrange
            val factory = createFactory(
                currency = model.currency,
                asset = model.asset,
                type = model.type,
                tokenName = model.tokenName,
            )

            // Act
            val actual = factory.createScreen(addresses = listOf(defaultAddress))

            // Assert
            assertThat(actual.texts()).isEqualTo(model.expected)
        }

        private fun provideTestModels(): List<TextsModel> {
            val usdt = createToken(Blockchain.Ethereum, Network.StandardType.ERC20)
            val eth = createCoin(Blockchain.Ethereum)
            val optimism = createCoin(Blockchain.Optimism)
            val xrp = createCoin(Blockchain.XRP, extrasType = Network.TransactionExtrasType.DESTINATION_TAG)
            val xlm = createCoin(Blockchain.Stellar, extrasType = Network.TransactionExtrasType.MEMO)
            val solana = createCoin(Blockchain.Solana)
            return listOf(
                TextsModel(
                    currency = usdt,
                    tokenName = "USDT",
                    expected = ScreenTexts(
                        title = stringReference("Tether • USDT"),
                        subtitle = subtitle(usdt, label = "ERC20"),
                        networkNotice = notice("USDT", usdt, label = "ERC20"),
                        extrasHint = ReceiveExtrasHint.None,
                    ),
                ),
                TextsModel(
                    currency = eth,
                    tokenName = "ETH",
                    expected = ScreenTexts(
                        title = stringReference("${eth.name} • ETH"),
                        subtitle = subtitle(eth, label = null),
                        networkNotice = notice("ETH", eth, label = null),
                        extrasHint = ReceiveExtrasHint.None,
                    ),
                ),
                TextsModel(
                    currency = optimism,
                    tokenName = "ETH",
                    expected = ScreenTexts(
                        title = stringReference("${optimism.name} • ${optimism.symbol}"),
                        subtitle = subtitle(optimism, label = "Optimism"),
                        networkNotice = notice("ETH", optimism, label = "Optimism"),
                        extrasHint = ReceiveExtrasHint.None,
                    ),
                ),
                TextsModel(
                    currency = xrp,
                    tokenName = "XRP",
                    expected = ScreenTexts(
                        title = stringReference("${xrp.name} • ${xrp.symbol}"),
                        subtitle = subtitle(xrp, label = null),
                        networkNotice = notice("XRP", xrp, label = null),
                        extrasHint = ReceiveExtrasHint.NoTag,
                    ),
                ),
                TextsModel(
                    currency = xlm,
                    tokenName = "XLM",
                    expected = ScreenTexts(
                        title = stringReference("${xlm.name} • ${xlm.symbol}"),
                        subtitle = subtitle(xlm, label = null),
                        networkNotice = notice("XLM", xlm, label = null),
                        extrasHint = ReceiveExtrasHint.NoMemo,
                    ),
                ),
                TextsModel(
                    currency = solana,
                    asset = Asset.NFT,
                    tokenName = "NFT",
                    expected = ScreenTexts(
                        title = resourceReference(R.string.nft_receive_title),
                        subtitle = subtitle(solana, label = null),
                        networkNotice = notice("NFT", solana, label = null),
                        extrasHint = ReceiveExtrasHint.None,
                    ),
                ),
                TextsModel(
                    currency = usdt,
                    type = TokenReceiveType.Custom(
                        tokenIconUrl = "",
                        tokenName = "USDC",
                        fallbackTint = 0,
                        fallbackBackground = 0,
                    ),
                    tokenName = "USDC",
                    expected = ScreenTexts(
                        title = stringReference("USDC"),
                        subtitle = subtitle(usdt, label = "ERC20"),
                        networkNotice = notice("USDC", usdt, label = "ERC20"),
                        extrasHint = ReceiveExtrasHint.None,
                    ),
                ),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Addresses {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN receive addresses WHEN create THEN one labelled card per primary address`(model: CardsModel) {
            // Arrange
            val factory = createFactory(currency = createCoin(Blockchain.Bitcoin))

            // Act
            val actual = factory.createScreen(addresses = model.addresses)

            // Assert
            assertThat(actual.addresses.map { Card(it.value, it.label, it.isDynamic, it.ensName) })
                .containsExactlyElementsIn(model.expected)
                .inOrder()
        }

        private fun provideTestModels(): List<CardsModel> = listOf(
            CardsModel(addresses = emptyList(), expected = emptyList()),
            CardsModel(
                addresses = listOf(ens, defaultAddress),
                expected = listOf(Card(defaultAddress.value, label = null, isDynamic = false, ensName = ens.value)),
            ),
            CardsModel(
                addresses = listOf(defaultAddress, legacy),
                expected = listOf(
                    Card(
                        value = defaultAddress.value,
                        label = resourceReference(
                            id = R.string.domain_receive_assets_network_name_address,
                            formatArgs = wrappedList("Bitcoin"),
                        ),
                        isDynamic = false,
                        ensName = null,
                    ),
                    Card(legacy.value, label = legacyDisplayName, isDynamic = false, ensName = null),
                ),
            ),
            CardsModel(
                addresses = listOf(ens, dynamic),
                expected = listOf(
                    Card(
                        value = dynamic.value,
                        label = resourceReference(R.string.dynamic_addresses),
                        isDynamic = true,
                        ensName = null,
                    ),
                ),
            ),
        )

        @Test
        fun `GIVEN default and legacy WHEN copy a card the selected address and ens THEN each goes to its callback`() {
            // Arrange
            val factory = createFactory(currency = createCoin(Blockchain.Bitcoin))
            val copied = mutableListOf<ReceiveAddress>()
            var selectedCopies = 0

            // Act
            val actual = factory.createScreen(
                addresses = listOf(ens, defaultAddress, legacy),
                onCopyAddressClick = copied::add,
                onCopySelectedAddressClick = { selectedCopies++ },
                onCopyEnsClick = copied::add,
            )
            actual.addresses.last().onCopyClick()
            actual.onCopyAddressClick()
            actual.onCopyEnsClick()

            // Assert
            assertThat(copied).containsExactly(legacy, ens).inOrder()
            assertThat(selectedCopies).isEqualTo(1)
        }

        @Test
        fun `GIVEN no ens address WHEN copy ens THEN nothing is copied`() {
            // Arrange
            val factory = createFactory(currency = createCoin(Blockchain.Ethereum))
            val copied = mutableListOf<ReceiveAddress>()

            // Act
            val actual = factory.createScreen(addresses = listOf(defaultAddress), onCopyEnsClick = copied::add)
            actual.onCopyEnsClick()

            // Assert
            assertThat(copied).isEmpty()
        }
    }

    data class CardsModel(val addresses: List<ReceiveAddress>, val expected: List<Card>)

    data class Card(val value: String, val label: TextReference?, val isDynamic: Boolean, val ensName: String?)

    data class TextsModel(
        val currency: CryptoCurrency,
        val tokenName: String,
        val expected: ScreenTexts,
        val asset: Asset = Asset.Currency,
        val type: TokenReceiveType = TokenReceiveType.Default,
    )

    data class ScreenTexts(
        val title: TextReference,
        val subtitle: TextReference,
        val networkNotice: TextReference,
        val extrasHint: ReceiveExtrasHint,
    )

    private val defaultAddress = ReceiveAddress(
        value = "0x3987734c3379A3E2e3eF21c3C8090Cc7aBCD6260",
        type = ReceiveAddress.Type.Primary.Default(displayName = stringReference("Default")),
    )

    private val ens = ReceiveAddress(value = "cryptomonster.eth", type = ReceiveAddress.Type.Ens)

    private val legacyDisplayName = resourceReference(
        id = R.string.domain_receive_assets_legacy_address,
        formatArgs = wrappedList("Bitcoin"),
    )

    private val legacy = ReceiveAddress(
        value = "1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2",
        type = ReceiveAddress.Type.Primary.Legacy(displayName = legacyDisplayName),
    )

    private val dynamic = ReceiveAddress(
        value = "bc1qdynamic",
        type = ReceiveAddress.Type.Primary.Dynamic(displayName = stringReference("Dynamic")),
    )

    private fun ReceiveScreenStateFactory.createScreen(
        addresses: List<ReceiveAddress>,
        onCopyAddressClick: (ReceiveAddress) -> Unit = {},
        onCopySelectedAddressClick: () -> Unit = {},
        onCopyEnsClick: (ReceiveAddress) -> Unit = {},
        onHowToReceiveClick: () -> Unit = {},
    ): ReceiveScreenUM = create(
        addresses = addresses,
        onCopyAddressClick = onCopyAddressClick,
        onCopySelectedAddressClick = onCopySelectedAddressClick,
        onCopyEnsClick = onCopyEnsClick,
        onAddressPageChange = {},
        onHowToReceiveClick = onHowToReceiveClick,
    )

    private fun ReceiveScreenUM.texts() = ScreenTexts(
        title = title,
        subtitle = subtitle,
        networkNotice = networkNotice,
        extrasHint = extrasHint,
    )

    private fun subtitle(currency: CryptoCurrency, label: String?): TextReference = if (label != null) {
        resourceReference(R.string.receive_network_subtitle, wrappedList(currency.network.name, label))
    } else {
        resourceReference(R.string.domain_receive_assets_onboarding_network_name, wrappedList(currency.network.name))
    }

    private fun notice(tokenName: String, currency: CryptoCurrency, label: String?): TextReference =
        if (label != null) {
            resourceReference(
                id = R.string.receive_send_only_on_network_with_label,
                formatArgs = wrappedList(tokenName, currency.network.name, label),
            )
        } else {
            resourceReference(R.string.receive_send_only_on_network, wrappedList(tokenName, currency.network.name))
        }

    private fun createFactory(
        currency: CryptoCurrency,
        asset: Asset = Asset.Currency,
        type: TokenReceiveType = TokenReceiveType.Default,
        tokenName: String = currency.symbol,
        shouldShowReceiveHelper: Boolean = true,
    ) = ReceiveScreenStateFactory(
        cryptoCurrency = currency,
        asset = asset,
        type = type,
        tokenName = tokenName,
        shouldShowMemoDisclaimer = true,
        shouldShowReceiveHelper = shouldShowReceiveHelper,
        iconState = CurrencyIconState.Loading,
        warnings = persistentListOf(),
    )
}