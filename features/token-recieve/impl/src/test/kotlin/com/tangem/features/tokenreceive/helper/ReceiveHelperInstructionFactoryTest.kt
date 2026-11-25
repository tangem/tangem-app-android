package com.tangem.features.tokenreceive.helper

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.features.tokenreceive.createCoin
import com.tangem.features.tokenreceive.createToken
import com.tangem.test.core.ProvideTestModels
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.util.Locale

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ReceiveHelperInstructionFactoryTest {

    private val usdt = createToken(Blockchain.Ethereum, Network.StandardType.ERC20)
    private val xrp = createCoin(Blockchain.XRP, extrasType = Network.TransactionExtrasType.DESTINATION_TAG)
    private val defaultLocale = Locale.getDefault()

    @BeforeAll
    fun setLocale() {
        Locale.setDefault(Locale.US)
    }

    @AfterAll
    fun restoreLocale() {
        Locale.setDefault(defaultLocale)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Exchange {

        @Test
        fun `GIVEN ERC20 token WHEN create for Coinbase THEN five steps with token and network args`() {
            // Arrange
            val factory = ReceiveHelperInstructionFactory(currency = usdt, reserveAmount = null)
            val expected = ReceiveHelperInstruction(
                intro = null,
                steps = persistentListOf(
                    ReceiveHelperStep.CopyAddress(
                        title = resourceReference(
                            id = R.string.receive_helper_copy_address_title,
                            formatArgs = wrappedList("Tether (USDT)", "Ethereum (ERC20)"),
                        ),
                    ),
                    ReceiveHelperStep.Text(
                        title = resourceReference(R.string.receive_helper_coinbase_open_title),
                        description = resourceReference(
                            id = R.string.receive_helper_coinbase_open_description,
                            formatArgs = wrappedList("Tether (USDT)"),
                        ),
                    ),
                    ReceiveHelperStep.Text(
                        title = resourceReference(R.string.receive_helper_coinbase_paste_title),
                        description = resourceReference(
                            id = R.string.receive_helper_coinbase_paste_description,
                            formatArgs = wrappedList("Tether (USDT)"),
                        ),
                    ),
                    ReceiveHelperStep.Text(
                        title = resourceReference(
                            id = R.string.receive_helper_coinbase_network_title,
                            formatArgs = wrappedList("Ethereum (ERC20)"),
                        ),
                        description = resourceReference(
                            id = R.string.receive_helper_coinbase_network_description,
                            formatArgs = wrappedList("Ethereum (ERC20)"),
                        ),
                    ),
                    ReceiveHelperStep.Text(
                        title = resourceReference(R.string.receive_helper_coinbase_send_title),
                        description = resourceReference(R.string.receive_helper_coinbase_send_description),
                    ),
                ),
                tip = resourceReference(R.string.receive_helper_other_tip),
            )

            // Act
            val actual = factory.create(ReceiveHelperExchange.Coinbase)

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN XRP coin with reserve WHEN create for Binance THEN memo on network step and reserve on send step`() {
            // Arrange
            val factory = ReceiveHelperInstructionFactory(currency = xrp, reserveAmount = BigDecimal.ONE)

            // Act
            val actual = factory.create(ReceiveHelperExchange.Binance)

            // Assert
            assertThat(actual.steps.drop(3)).containsExactly(
                ReceiveHelperStep.Text(
                    title = resourceReference(R.string.receive_helper_binance_network_title, wrappedList("XRP Ledger")),
                    description = combinedReference(
                        resourceReference(R.string.receive_helper_binance_network_description, wrappedList("XRP Ledger")),
                        stringReference("\n"),
                        resourceReference(R.string.receive_helper_memo_not_needed),
                    ),
                ),
                ReceiveHelperStep.Text(
                    title = resourceReference(R.string.receive_helper_binance_send_title),
                    description = combinedReference(
                        resourceReference(R.string.receive_helper_binance_send_description),
                        stringReference("\n"),
                        resourceReference(R.string.receive_helper_reserve_note, wrappedList("1\u00A0XRP")),
                    ),
                ),
            ).inOrder()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN exchange WHEN create THEN its own keys are used`(model: KeysModel) {
            // Arrange
            val factory = ReceiveHelperInstructionFactory(currency = usdt, reserveAmount = null)

            // Act
            val actual = factory.create(model.exchange)

            // Assert
            assertThat(actual.keyIds()).isEqualTo(model.expectedKeyIds())
        }

        private fun provideTestModels() = listOf(
            KeysModel(ReceiveHelperExchange.Coinbase, slug = "coinbase", hasIntro = false),
            KeysModel(ReceiveHelperExchange.Robinhood, slug = "robinhood", hasIntro = false),
            KeysModel(ReceiveHelperExchange.Kraken, slug = "kraken", hasIntro = false),
            KeysModel(ReceiveHelperExchange.Binance, slug = "binance", hasIntro = false),
            KeysModel(ReceiveHelperExchange.CryptoCom, slug = "cryptocom", hasIntro = true),
            KeysModel(ReceiveHelperExchange.Uphold, slug = "uphold", hasIntro = false),
            KeysModel(ReceiveHelperExchange.Okx, slug = "okx", hasIntro = false),
            KeysModel(ReceiveHelperExchange.Mexc, slug = "mexc", hasIntro = false),
            KeysModel(ReceiveHelperExchange.CoinSpot, slug = "coinspot", hasIntro = false),
            KeysModel(ReceiveHelperExchange.Bybit, slug = "bybit", hasIntro = false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Other {

        @Test
        fun `GIVEN ERC20 token WHEN create for Other THEN three steps with ticker and small amount tip`() {
            // Arrange
            val factory = ReceiveHelperInstructionFactory(currency = usdt, reserveAmount = null)
            val expected = ReceiveHelperInstruction(
                intro = null,
                steps = persistentListOf(
                    ReceiveHelperStep.CopyAddress(
                        title = resourceReference(R.string.receive_helper_other_copy_address_title, wrappedList("USDT")),
                    ),
                    ReceiveHelperStep.Text(
                        title = resourceReference(R.string.receive_helper_other_paste_title),
                        description = resourceReference(
                            id = R.string.receive_helper_other_paste_description,
                            formatArgs = wrappedList("USDT"),
                        ),
                    ),
                    ReceiveHelperStep.Text(
                        title = resourceReference(
                            id = R.string.receive_helper_other_network_title,
                            formatArgs = wrappedList("Ethereum (ERC20)"),
                        ),
                        description = resourceReference(
                            id = R.string.receive_helper_other_network_description,
                            formatArgs = wrappedList("USDT"),
                        ),
                    ),
                ),
                tip = resourceReference(R.string.receive_helper_other_tip),
            )

            // Act
            val actual = factory.create(ReceiveHelperExchange.Other)

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

        @Test
        fun `GIVEN XLM coin with reserve WHEN create for Other THEN memo line and reserve tip`() {
            // Arrange
            val xlm = createCoin(Blockchain.Stellar, extrasType = Network.TransactionExtrasType.MEMO)
            val factory = ReceiveHelperInstructionFactory(currency = xlm, reserveAmount = BigDecimal.ONE)

            // Act
            val actual = factory.create(ReceiveHelperExchange.Other)

            // Assert
            assertThat(actual.steps.last()).isEqualTo(
                ReceiveHelperStep.Text(
                    title = resourceReference(R.string.receive_helper_other_network_title, wrappedList("Stellar")),
                    description = combinedReference(
                        resourceReference(R.string.receive_helper_other_network_description, wrappedList("XLM")),
                        stringReference("\n"),
                        resourceReference(R.string.receive_helper_memo_not_needed),
                    ),
                ),
            )
            assertThat(actual.tip).isEqualTo(
                resourceReference(R.string.receive_helper_other_tip_reserve, wrappedList("1\u00A0XLM")),
            )
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Names {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN currency WHEN helper names THEN token is deduped and network carries its label`(model: NamesModel) {
            // Act
            val actual = model.currency.helperTokenName() to model.currency.helperNetworkName()

            // Assert
            assertThat(actual).isEqualTo(model.expectedToken to model.expectedNetwork)
        }

        private fun provideTestModels() = listOf(
            NamesModel(
                currency = createToken(Blockchain.Ethereum, Network.StandardType.ERC20),
                expectedToken = "Tether (USDT)",
                expectedNetwork = "Ethereum (ERC20)",
            ),
            NamesModel(
                currency = createToken(Blockchain.Ethereum, Network.StandardType.ERC20, name = "USDT0", symbol = "USDT0"),
                expectedToken = "USDT0",
                expectedNetwork = "Ethereum (ERC20)",
            ),
            NamesModel(
                currency = createCoin(Blockchain.Arbitrum, name = "Arbitrum One (ETH)"),
                expectedToken = "Arbitrum One (ETH)",
                expectedNetwork = "Arbitrum One",
            ),
            NamesModel(
                currency = createCoin(Blockchain.Bitcoin),
                expectedToken = "Bitcoin (BTC)",
                expectedNetwork = "Bitcoin",
            ),
        )
    }

    data class KeysModel(val exchange: ReceiveHelperExchange, val slug: String, val hasIntro: Boolean) {

        fun expectedKeyIds(): List<Int?> = listOf(if (hasIntro) stringId("intro") else null) +
            listOf(
                "open_title", "open_description", "paste_title", "paste_description",
                "network_title", "network_description", "send_title", "send_description",
            ).map(::stringId)

        private fun stringId(suffix: String): Int =
            R.string::class.java.getField("receive_helper_${slug}_$suffix").getInt(null)
    }

    data class NamesModel(val currency: CryptoCurrency, val expectedToken: String, val expectedNetwork: String)

    private fun ReceiveHelperInstruction.keyIds(): List<Int?> {
        val texts = steps.drop(1).filterIsInstance<ReceiveHelperStep.Text>()
        return listOf((intro as? TextReference.Res)?.id) +
            texts.flatMap { listOf(it.title.firstResId(), it.description.firstResId()) }
    }

    private fun TextReference.firstResId(): Int = when (this) {
        is TextReference.Res -> id
        is TextReference.Combined -> refs.first().firstResId()
        else -> error("Unexpected reference $this")
    }
}