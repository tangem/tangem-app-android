package com.tangem.features.txhistory.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressProviderType
import com.tangem.domain.express.models.ExpressTransactionAsset
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapSupportInfoConverterTest {

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val ethereum = currencyFactory.ethereum
    private val bitcoin = currencyFactory.bitcoin
    private val tronUsdt = currencyFactory.createToken(
        blockchain = Blockchain.Tron,
        contractAddress = "0xTO_CONTRACT",
        symbol = "USDT",
    )
    private val ethereumUsdt = currencyFactory.createToken(
        blockchain = Blockchain.Ethereum,
        contractAddress = "0xUSDT_CONTRACT",
        symbol = "USDT",
    )

    private val converter = SwapSupportInfoConverter()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN swap WHEN convert THEN builds the swap id and one line of key value pairs per group`(model: ConvertModel) {
        // Act
        val actual = converter.convert(model.swap)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        ConvertModel(
            name = "CEX, native coin to token, every value present",
            swap = exchangeTransaction(
                provider = provider(id = "provider-x", type = ExpressProviderType.CEX),
                providerId = "provider-x",
                status = ExpressExchangeStatus.Finished,
                externalTxId = "ext-987654",
                fromAsset = asset(currency = ethereum, networkId = "ethereum", contract = "0", decimals = 18),
                toAsset = asset(currency = tronUsdt, networkId = "tron", contract = "0xTO_CONTRACT", decimals = 6),
                fromAmount = BigDecimal("1.500000000000000000"),
                toAmount = BigDecimal("2400.120000"),
                toActualAmount = BigDecimal("2398.900000"),
                payinHash = "0xPAYIN_HASH",
                payoutHash = "0xPAYOUT_HASH",
                payoutAddress = "0xPAYOUT_ADDRESS",
                refundAddress = "0xREFUND_ADDRESS",
                createdAt = "2026-11-10T14:21:00Z",
            ),
            expected = SupportChatSwapInfo(
                swapId = "swap-1",
                details = "Provider: provider-x; Status: finished; External TX ID: ext-987654; " +
                    "Created at: 2026-11-10T14:21:00Z",
                route = "From: ETH / ethereum / native; To: USDT / tron / 0xTO_CONTRACT",
                amounts = "From amount: 1.5 (decimals 18); To amount: 2400.12 (decimals 6); Actual amount: 2398.9",
                hashes = "Payin hash: 0xPAYIN_HASH; Payout hash: 0xPAYOUT_HASH",
                addresses = "Payout address: 0xPAYOUT_ADDRESS; Refund address: 0xREFUND_ADDRESS",
            ),
        ),
        ConvertModel(
            name = "DEX in flight, token to native coin, provider-side values not there yet",
            swap = exchangeTransaction(
                provider = provider(id = "dex-y", type = ExpressProviderType.DEX),
                providerId = "dex-y",
                status = ExpressExchangeStatus.Exchanging,
                externalTxId = null,
                fromAsset = asset(
                    currency = ethereumUsdt,
                    networkId = "ethereum",
                    contract = "0xUSDT_CONTRACT",
                    decimals = 6,
                ),
                toAsset = asset(currency = bitcoin, networkId = "bitcoin", contract = "0", decimals = 8),
                fromAmount = BigDecimal("100"),
                toAmount = BigDecimal("0.00150000"),
                toActualAmount = null,
                payinHash = "0xPAYIN",
                payoutHash = null,
                payoutAddress = "bc1-payout",
                refundAddress = null,
                createdAt = "2026-11-10T14:21:00.789Z",
            ),
            expected = SupportChatSwapInfo(
                swapId = "swap-1",
                details = "Provider: dex-y; Status: exchanging; External TX ID: -; Created at: 2026-11-10T14:21:00Z",
                route = "From: USDT / ethereum / 0xUSDT_CONTRACT; To: BTC / bitcoin / native",
                amounts = "From amount: 100 (decimals 6); To amount: 0.0015 (decimals 8); Actual amount: -",
                hashes = "Payin hash: 0xPAYIN; Payout hash: -",
                addresses = "Payout address: bc1-payout; Refund address: -",
            ),
        ),
        ConvertModel(
            name = "unresolved provider and assets, blank values",
            swap = exchangeTransaction(
                provider = null,
                providerId = "",
                status = ExpressExchangeStatus.Failed,
                externalTxId = "",
                fromAsset = asset(currency = null, networkId = "ethereum", contract = "0xUNKNOWN", decimals = 18),
                toAsset = asset(currency = null, networkId = "", contract = "", decimals = 8),
                fromAmount = BigDecimal("0.25"),
                toAmount = BigDecimal.ZERO,
                toActualAmount = null,
                payinHash = " ",
                payoutHash = null,
                payoutAddress = "",
                refundAddress = "0xREFUND",
                createdAt = "2026-01-02T03:04:05Z",
            ),
            expected = SupportChatSwapInfo(
                swapId = "swap-1",
                details = "Provider: -; Status: failed; External TX ID: -; Created at: 2026-01-02T03:04:05Z",
                route = "From: - / ethereum / 0xUNKNOWN; To: - / - / native",
                amounts = "From amount: 0.25 (decimals 18); To amount: 0 (decimals 8); Actual amount: -",
                hashes = "Payin hash: -; Payout hash: -",
                addresses = "Payout address: -; Refund address: 0xREFUND",
            ),
        ),
        ConvertModel(
            name = "CEX finished, refund address missing",
            swap = exchangeTransaction(
                provider = provider(id = "provider-x", type = ExpressProviderType.CEX),
                providerId = "provider-x",
                status = ExpressExchangeStatus.Finished,
                externalTxId = "ext-1",
                fromAsset = asset(currency = ethereum, networkId = "ethereum", contract = "0", decimals = 18),
                toAsset = asset(currency = tronUsdt, networkId = "tron", contract = "0xTO_CONTRACT", decimals = 6),
                fromAmount = BigDecimal("1.5"),
                toAmount = BigDecimal("2400.12"),
                toActualAmount = BigDecimal("2398.90"),
                payinHash = "0xPAYIN_HASH",
                payoutHash = "0xPAYOUT_HASH",
                payoutAddress = "0xPAYOUT_ADDRESS",
                refundAddress = null,
                createdAt = "2026-11-10T14:21:00Z",
            ),
            expected = SupportChatSwapInfo(
                swapId = "swap-1",
                details = "Provider: provider-x; Status: finished; External TX ID: ext-1; " +
                    "Created at: 2026-11-10T14:21:00Z",
                route = "From: ETH / ethereum / native; To: USDT / tron / 0xTO_CONTRACT",
                amounts = "From amount: 1.5 (decimals 18); To amount: 2400.12 (decimals 6); Actual amount: 2398.9",
                hashes = "Payin hash: 0xPAYIN_HASH; Payout hash: 0xPAYOUT_HASH",
                addresses = "Payout address: 0xPAYOUT_ADDRESS; Refund address: -",
            ),
        ),
        ConvertModel(
            name = "provider record not resolved, provider id reported",
            swap = exchangeTransaction(
                provider = null,
                providerId = "unknown-provider",
                status = ExpressExchangeStatus.Waiting,
                externalTxId = null,
                fromAsset = asset(currency = ethereum, networkId = "ethereum", contract = "0", decimals = 18),
                toAsset = asset(currency = bitcoin, networkId = "bitcoin", contract = "0", decimals = 8),
                fromAmount = BigDecimal("2"),
                toAmount = BigDecimal("0.1"),
                toActualAmount = null,
                payinHash = null,
                payoutHash = null,
                payoutAddress = "bc1-payout",
                refundAddress = null,
                createdAt = "2026-03-04T05:06:07Z",
            ),
            expected = SupportChatSwapInfo(
                swapId = "swap-1",
                details = "Provider: unknown-provider; Status: waiting; External TX ID: -; " +
                    "Created at: 2026-03-04T05:06:07Z",
                route = "From: ETH / ethereum / native; To: BTC / bitcoin / native",
                amounts = "From amount: 2 (decimals 18); To amount: 0.1 (decimals 8); Actual amount: -",
                hashes = "Payin hash: -; Payout hash: -",
                addresses = "Payout address: bc1-payout; Refund address: -",
            ),
        ),
        ConvertModel(
            name = "long contract addresses, route cut to the Usedesk field limit",
            swap = exchangeTransaction(
                provider = provider(id = "provider-x", type = ExpressProviderType.CEX),
                providerId = "provider-x",
                status = ExpressExchangeStatus.Finished,
                externalTxId = null,
                fromAsset = asset(currency = tronUsdt, networkId = "tron", contract = LONG_CONTRACT, decimals = 6),
                toAsset = asset(currency = tronUsdt, networkId = "tron", contract = LONG_CONTRACT, decimals = 6),
                fromAmount = BigDecimal("1"),
                toAmount = BigDecimal("1"),
                toActualAmount = null,
                payinHash = null,
                payoutHash = null,
                payoutAddress = "bc1-payout",
                refundAddress = null,
                createdAt = "2026-03-04T05:06:07Z",
            ),
            expected = SupportChatSwapInfo(
                swapId = "swap-1",
                details = "Provider: provider-x; Status: finished; External TX ID: -; " +
                    "Created at: 2026-03-04T05:06:07Z",
                route = "From: USDT / tron / $LONG_CONTRACT; To: USDT / tron / $LONG_CONTRACT".take(255),
                amounts = "From amount: 1 (decimals 6); To amount: 1 (decimals 6); Actual amount: -",
                hashes = "Payin hash: -; Payout hash: -",
                addresses = "Payout address: bc1-payout; Refund address: -",
            ),
        ),
    )

    @Suppress("LongParameterList")
    private fun exchangeTransaction(
        provider: ExpressProvider?,
        providerId: String,
        status: ExpressExchangeStatus,
        externalTxId: String?,
        fromAsset: ExpressTransactionAsset,
        toAsset: ExpressTransactionAsset,
        fromAmount: BigDecimal,
        toAmount: BigDecimal,
        toActualAmount: BigDecimal?,
        payinHash: String?,
        payoutHash: String?,
        payoutAddress: String,
        refundAddress: String?,
        createdAt: String,
    ) = ExchangeTransaction(
        txId = "swap-1",
        status = status,
        createdAtMillis = Instant.parse(createdAt).toEpochMilli(),
        provider = provider,
        providerId = providerId,
        payinHash = payinHash,
        payoutHash = payoutHash,
        fromAddress = "from-address",
        payoutAddress = payoutAddress,
        refundAddress = refundAddress,
        fromAsset = fromAsset,
        toAsset = toAsset,
        externalTxUrl = null,
        externalTxId = externalTxId,
        payinAddress = "payin-address",
        updatedAtMillis = 0L,
        refundAssetId = null,
        refundCurrency = null,
        fromAmount = fromAmount,
        toAmount = toAmount,
        toActualAmount = toActualAmount,
    )

    private fun asset(currency: CryptoCurrency?, networkId: String, contract: String, decimals: Int) =
        ExpressTransactionAsset(
            id = ExpressAsset.ID(networkId = networkId, contractAddress = contract),
            amount = null,
            decimals = decimals,
            cryptoCurrency = currency,
        )

    private fun provider(id: String, type: ExpressProviderType) = ExpressProvider(
        providerId = id,
        name = id,
        type = type,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        slippage = null,
    )

    data class ConvertModel(val name: String, val swap: ExchangeTransaction, val expected: SupportChatSwapInfo) {
        override fun toString(): String = name
    }

    private companion object {
        val LONG_CONTRACT = "0x" + "A".repeat(200)
    }
}