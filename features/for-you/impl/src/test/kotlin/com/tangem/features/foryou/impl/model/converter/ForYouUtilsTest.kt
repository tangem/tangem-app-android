package com.tangem.features.foryou.impl.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchainsdk.compatibility.ETHEREUM_COIN_ID
import com.tangem.blockchainsdk.compatibility.l2BlockchainsCoinIds
import com.tangem.core.ui.ds.badge.TangemBadgeColor
import com.tangem.core.ui.ds.badge.TangemBadgeSize
import com.tangem.core.ui.ds.badge.TangemBadgeType
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.account.models.AccountStatusList
import com.tangem.domain.markets.CoinIndicators
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.foryou.impl.R
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class ForYouUtilsTest {

    @Nested
    inner class ForYouGroupKey {

        @Test
        fun `GIVEN currency WHEN forYouGroupKey THEN returns the raw currency id`() {
            // Arrange
            val status = createStatus(createCurrency(rawCurrencyId = "bitcoin", idValue = "coin-btc-bitcoin"))

            // Act
            val result = status.forYouGroupKey()

            // Assert
            assertThat(result).isEqualTo("bitcoin")
        }

        @Test
        fun `GIVEN the same raw currency id on different networks WHEN forYouGroupKey THEN keys match`() {
            // Arrange — one asset held on two chains has two distinct currency ids but a shared raw id, and
            // collapsing it into a single portfolio-review row is the whole reason the key is the raw id
            val onEthereum = createStatus(createCurrency(rawCurrencyId = "usd-coin", idValue = "token-usdc-eth"))
            val onSolana = createStatus(createCurrency(rawCurrencyId = "usd-coin", idValue = "token-usdc-sol"))

            // Act
            val ethereumKey = onEthereum.forYouGroupKey()
            val solanaKey = onSolana.forYouGroupKey()

            // Assert
            assertThat(ethereumKey).isEqualTo(solanaKey)
        }

        @Test
        fun `GIVEN different raw currency ids WHEN forYouGroupKey THEN keys differ`() {
            // Arrange — two assets that share nothing but a ticker prefix must stay in separate groups
            val btc = createStatus(createCurrency(rawCurrencyId = "bitcoin", idValue = "coin-btc-bitcoin"))
            val eth = createStatus(createCurrency(rawCurrencyId = "ethereum", idValue = "coin-eth-ethereum"))

            // Act
            val keys = listOf(btc.forYouGroupKey(), eth.forYouGroupKey())

            // Assert
            assertThat(keys).containsExactly("bitcoin", "ethereum").inOrder()
        }

        @Test
        fun `GIVEN custom token with no raw id WHEN forYouGroupKey THEN falls back to the currency id value`() {
            // Arrange — a custom token has no backend raw id, so it can only stand for itself
            val status = createStatus(createCurrency(rawCurrencyId = null, idValue = "custom-token-id"))

            // Act
            val result = status.forYouGroupKey()

            // Assert
            assertThat(result).isEqualTo("custom-token-id")
        }

        @Test
        fun `GIVEN an L2 raw currency id WHEN forYouGroupKey THEN it folds onto the Ethereum coin id`() {
            // Arrange — ETH bridged to an L2 is the same holding as mainnet ETH to the user, and the ids are
            // taken from the production lists so this tracks the L2 roster instead of restating it
            val onL2 = createStatus(createCurrency(rawCurrencyId = l2BlockchainsCoinIds.first(), idValue = "coin-l2"))
            val onMainnet = createStatus(createCurrency(rawCurrencyId = ETHEREUM_COIN_ID, idValue = "coin-eth"))

            // Act
            val l2Key = onL2.forYouGroupKey()

            // Assert
            assertThat(l2Key).isEqualTo(ETHEREUM_COIN_ID)
            assertThat(l2Key).isEqualTo(onMainnet.forYouGroupKey())
        }

        private fun createCurrency(rawCurrencyId: String?, idValue: String): CryptoCurrency {
            val currencyId: CryptoCurrency.ID = mockk {
                every { value } returns idValue
                every { this@mockk.rawCurrencyId } returns rawCurrencyId?.let { CryptoCurrency.RawID(it) }
            }
            return mockk { every { id } returns currencyId }
        }

        private fun createStatus(currency: CryptoCurrency): CryptoCurrencyStatus = CryptoCurrencyStatus(
            currency = currency,
            value = CryptoCurrencyStatus.Loading,
        )
    }

    @Nested
    inner class ForYouEarnAssetKey {

        @Test
        fun `GIVEN currency with raw id WHEN forYouEarnAssetKey THEN key is raw id to network raw id`() {
            // Arrange
            val currency = createCurrency(rawCurrencyId = "usd-coin", currencyId = "token-usdc", networkRawId = "ETH")

            // Act
            val result = currency.forYouEarnAssetKey()

            // Assert
            assertThat(result).isEqualTo("usd-coin" to "ETH")
        }

        @Test
        fun `GIVEN custom token with no raw id WHEN forYouEarnAssetKey THEN falls back to currency id value`() {
            // Arrange
            val currency = createCurrency(rawCurrencyId = null, currencyId = "custom-token-id", networkRawId = "ETH")

            // Act
            val result = currency.forYouEarnAssetKey()

            // Assert
            assertThat(result).isEqualTo("custom-token-id" to "ETH")
        }

        @Test
        fun `GIVEN same asset on different networks WHEN forYouEarnAssetKey THEN keys differ`() {
            // Arrange
            val onEthereum = createCurrency(rawCurrencyId = "usd-coin", currencyId = "usdc-eth", networkRawId = "ETH")
            val onSolana = createCurrency(rawCurrencyId = "usd-coin", currencyId = "usdc-sol", networkRawId = "SOL")

            // Act & Assert
            assertThat(onEthereum.forYouEarnAssetKey()).isNotEqualTo(onSolana.forYouEarnAssetKey())
        }

        private fun createCurrency(
            rawCurrencyId: String?,
            currencyId: String,
            networkRawId: String,
        ): CryptoCurrency {
            val id: CryptoCurrency.ID = mockk {
                every { this@mockk.rawCurrencyId } returns rawCurrencyId?.let { CryptoCurrency.RawID(it) }
                every { value } returns currencyId
            }
            val network: Network = mockk {
                every { rawId } returns networkRawId
            }
            return mockk {
                every { this@mockk.id } returns id
                every { this@mockk.network } returns network
            }
        }
    }

    @Nested
    inner class ToForYouPercent {

        @Test
        fun `GIVEN null amount WHEN toForYouPercent THEN returns null`() {
            // Arrange
            val amount: BigDecimal? = null

            // Act
            val result = amount.toForYouPercent(BigDecimal("100"))

            // Assert
            assertThat(result).isNull()
        }

        @Test
        fun `GIVEN zero total WHEN toForYouPercent THEN returns null`() {
            // Arrange
            val amount = BigDecimal("10")

            // Act
            val result = amount.toForYouPercent(BigDecimal.ZERO)

            // Assert
            assertThat(result).isNull()
        }

        @Test
        fun `GIVEN zero amount WHEN toForYouPercent THEN returns null`() {
            // Arrange
            val amount = BigDecimal.ZERO

            // Act
            val result = amount.toForYouPercent(BigDecimal("100"))

            // Assert
            assertThat(result).isNull()
        }

        @Test
        fun `GIVEN non-zero amount and total WHEN toForYouPercent THEN returns the share as a ratio`() {
            // Arrange — 50.00 / 200 = 0.25 as a ratio
            val amount = BigDecimal("50.00")

            // Act
            val result = amount.toForYouPercent(BigDecimal("200"))

            // Assert
            assertThat(result).isEqualToIgnoringScale(BigDecimal("0.25"))
        }

        @Test
        fun `GIVEN a share requiring rounding WHEN toForYouPercent THEN applies HALF_UP rounding`() {
            // Arrange — 1.0000 / 3 = 0.3333... rounds HALF_UP at the pinned share scale
            val amount = BigDecimal("1.0000")

            // Act
            val result = amount.toForYouPercent(BigDecimal("3"))

            // Assert
            assertThat(result).isEqualTo(BigDecimal("0.33333333"))
        }

        @Test
        fun `GIVEN a low-scale amount WHEN toForYouPercent THEN the share is not quantised to it`() {
            // Arrange — the amount carries only two decimals; the share must not inherit that scale, or
            // the donut's slice weights would be quantised to whole percents.
            val amount = BigDecimal("1234.56")

            // Act
            val result = amount.toForYouPercent(BigDecimal("10000"))

            // Assert
            assertThat(result).isEqualTo(BigDecimal("0.12345600"))
        }

        @Test
        fun `GIVEN a dust amount WHEN toForYouPercent THEN the share keeps its sign`() {
            // Arrange — 0.00005% of the portfolio: far below what the display can render, but the share has to
            // stay positive so `percent(canBeLower = true)` can tell it apart from an empty holding.
            val amount = BigDecimal("0.005")

            // Act
            val result = amount.toForYouPercent(BigDecimal("10000"))

            // Assert
            assertThat(result?.signum()).isEqualTo(1)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ForYouSentimentBadge {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN readings WHEN forYouSentimentBadge THEN badge matches the net signal score`(model: BadgeModel) {
            // Act
            val result = forYouSentimentBadge(
                coinIndicators = model.coinIndicators,
                timeframe = model.timeframe,
                isOutlookStatesEnabled = false,
            )

            // Assert
            if (model.expected == null) {
                assertThat(result).isNull()
            } else {
                assertThat(result).isNotNull()
                assertThat(result!!.text).isEqualTo(model.expected.first)
                assertThat(result.color).isEqualTo(model.expected.second)
            }
        }

        private fun provideTestModels() = listOf(
            // No entry for the symbol at all → no badge
            BadgeModel(coinIndicators = null, expected = null),
            // Entry present but without a single reading → nothing to interpret → no badge
            BadgeModel(coinIndicators = createIndicators(), expected = null),
            // Every reading unavailable (stablecoin, or no fresh data) → no badge rather than a misleading "Neutral"
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.NOT_AVAILABLE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.NOT_AVAILABLE),
                    createReading(CoinIndicators.Reading.Type.MA_CROSS, Signal.NOT_AVAILABLE),
                ),
                expected = null,
            ),
            // One INSUFFICIENT_DATA reading among unavailable ones is still data → badge stays, scoring 0
            // → Neutral, matching the summary's "Neutral outlook"
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.INSUFFICIENT_DATA, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.NOT_AVAILABLE),
                    createReading(CoinIndicators.Reading.Type.MA_CROSS, Signal.NOT_AVAILABLE),
                ),
                expected = resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue,
            ),
            // Hiding is decided over every reading, not the selected timeframe: a WEEK signal keeps the
            // badge for DAY, where the only reading is unavailable → score 0 → Neutral
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.NOT_AVAILABLE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.WEEK),
                ),
                expected = resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue,
            ),
            // 3 loaded → band 0, so even a net score of +1 is already decisive → Positive
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MACD, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.NEGATIVE),
                ),
                expected = resourceReference(R.string.common_positive) to TangemBadgeColor.Green,
            ),
            // …and a net score of -1 on the same 3-wide scale likewise → Negative
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MACD, Signal.NEGATIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MA_CROSS, Signal.NEGATIVE),
                ),
                expected = resourceReference(R.string.common_negative) to TangemBadgeColor.Red,
            ),
            // A unanimous 3-wide scale is Positive too — the badge follows the sign, not the margin
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MACD, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.POSITIVE),
                ),
                expected = resourceReference(R.string.common_positive) to TangemBadgeColor.Green,
            ),
            // Three negatives likewise → Negative
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.NEGATIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MACD, Signal.NEGATIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MA_CROSS, Signal.NEGATIVE),
                ),
                expected = resourceReference(R.string.common_negative) to TangemBadgeColor.Red,
            ),
            // Balanced score → Neutral
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.MACD, Signal.NEGATIVE, Timeframe.DAY),
                ),
                expected = resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue,
            ),
            // All-neutral actionable signals → Neutral (unlike non-actionable, they do produce a badge)
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.GALAXY_SCORE, Signal.NEUTRAL),
                ),
                expected = resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue,
            ),
            // The only reading belongs to another timeframe → nothing scores for DAY → Neutral
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.WEEK),
                ),
                expected = resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue,
            ),
            // WEEK selection picks the WEEK reading of RSI, not the DAY one
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE, Timeframe.DAY),
                    createReading(CoinIndicators.Reading.Type.RSI, Signal.NEGATIVE, Timeframe.WEEK),
                ),
                timeframe = Timeframe.WEEK,
                expected = resourceReference(R.string.common_negative) to TangemBadgeColor.Red,
            ),
            // Social indicators are keyed by timeframe too: the MONTH reading scores for a MONTH selection
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.POSITIVE, Timeframe.MONTH),
                ),
                timeframe = Timeframe.MONTH,
                expected = resourceReference(R.string.common_positive) to TangemBadgeColor.Green,
            ),
            // …and no longer count outside it: a DAY-only SENTIMENT reading scores nothing for MONTH
            BadgeModel(
                coinIndicators = createIndicators(
                    createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.POSITIVE, Timeframe.DAY),
                ),
                timeframe = Timeframe.MONTH,
                expected = resourceReference(R.string.common_neutral) to TangemBadgeColor.Blue,
            ),
        )

        @Test
        fun `GIVEN actionable readings WHEN forYouSentimentBadge THEN badge keeps the row title style`() {
            // Arrange
            val indicators = createIndicators(createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.POSITIVE))

            // Act
            val result = forYouSentimentBadge(
                coinIndicators = indicators,
                timeframe = Timeframe.DAY,
                isOutlookStatesEnabled = false,
            )

            // Assert
            assertThat(result).isNotNull()
            assertThat(result!!.size).isEqualTo(TangemBadgeSize.X4)
            assertThat(result.type).isEqualTo(TangemBadgeType.Tinted)
        }

        @Test
        fun `GIVEN two loaded indicators and states enabled WHEN forYouSentimentBadge THEN no badge`() {
            // Arrange
            val indicators = twoLoadedIndicators()

            // Act
            val result = forYouSentimentBadge(
                coinIndicators = indicators,
                timeframe = Timeframe.DAY,
                isOutlookStatesEnabled = true,
            )

            // Assert
            assertThat(result).isNull()
        }

        @Test
        fun `GIVEN two loaded indicators and states disabled WHEN forYouSentimentBadge THEN badge is kept`() {
            // Arrange
            val indicators = twoLoadedIndicators()

            // Act
            val result = forYouSentimentBadge(
                coinIndicators = indicators,
                timeframe = Timeframe.DAY,
                isOutlookStatesEnabled = false,
            )

            // Assert
            assertThat(result).isNotNull()
        }

        @Test
        fun `GIVEN three loaded indicators and states enabled WHEN forYouSentimentBadge THEN badge is shown`() {
            // Arrange
            val indicators = createIndicators(
                createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE),
                createReading(CoinIndicators.Reading.Type.MACD, Signal.NEGATIVE),
                createReading(CoinIndicators.Reading.Type.SENTIMENT, Signal.NEUTRAL),
            )

            // Act
            val result = forYouSentimentBadge(
                coinIndicators = indicators,
                timeframe = Timeframe.DAY,
                isOutlookStatesEnabled = true,
            )

            // Assert
            assertThat(result?.text).isEqualTo(resourceReference(R.string.common_neutral))
        }

        private fun twoLoadedIndicators() = createIndicators(
            createReading(CoinIndicators.Reading.Type.RSI, Signal.POSITIVE),
            createReading(CoinIndicators.Reading.Type.MACD, Signal.POSITIVE),
        )
    }

    @Nested
    inner class AvailableAccountIds {

        @Test
        fun `GIVEN wallet with non-portfolio accounts WHEN availableAccountIds THEN only crypto portfolios returned`() {
            // Arrange — the selector renders a row only for crypto portfolios, so only their ids may be offered
            val portfolio = MockAccounts.createAccount(derivationIndex = 1)
            val statuses = mapOf(
                WALLET_ID to createAccountStatusList(
                    cryptoPortfolioStatus(portfolio),
                    paymentStatus(),
                    predictionStatus(),
                ),
            )

            // Act
            val actual = statuses.availableAccountIds()

            // Assert
            assertThat(actual).containsExactly(portfolio.accountId)
        }

        @Test
        fun `GIVEN several wallets WHEN availableAccountIds THEN portfolios of every wallet are collected`() {
            // Arrange
            val onFirst = MockAccounts.createAccount(derivationIndex = 1, userWalletId = WALLET_ID)
            val onSecond = MockAccounts.createAccount(derivationIndex = 1, userWalletId = OTHER_WALLET_ID)
            val statuses = mapOf(
                WALLET_ID to createAccountStatusList(cryptoPortfolioStatus(onFirst)),
                OTHER_WALLET_ID to createAccountStatusList(cryptoPortfolioStatus(onSecond), predictionStatus()),
            )

            // Act
            val actual = statuses.availableAccountIds()

            // Assert
            assertThat(actual).containsExactly(onFirst.accountId, onSecond.accountId)
        }

        @Test
        fun `GIVEN only non-portfolio accounts WHEN availableAccountIds THEN result is empty`() {
            // Arrange — nothing selectable, so the caller must not seed a selection at all
            val statuses = mapOf(WALLET_ID to createAccountStatusList(paymentStatus(), predictionStatus()))

            // Act
            val actual = statuses.availableAccountIds()

            // Assert
            assertThat(actual).isEmpty()
        }

        private fun createAccountStatusList(vararg statuses: AccountStatus): AccountStatusList = mockk {
            every { accountStatuses } returns statuses.toList()
        }

        private fun cryptoPortfolioStatus(account: Account.Personal): AccountStatus.Personal = mockk {
            every { this@mockk.account } returns account
            every { accountId } returns account.accountId
        }

        private fun paymentStatus(): AccountStatus.Payment = mockk {
            every { account } returns mockk<Account.Payment> { every { accountId } returns mockk() }
        }

        private fun predictionStatus(): AccountStatus.Prediction = mockk {
            every { account } returns mockk<Account.Prediction> { every { accountId } returns mockk() }
        }
    }

    @Nested
    inner class ForYouPeriodFromId {

        @Test
        fun `GIVEN known segment id WHEN fromId THEN returns the matching period`() {
            // Act & Assert
            assertThat(ForYouPeriod.fromId("1")).isEqualTo(ForYouPeriod.Week)
            assertThat(ForYouPeriod.fromId("2")).isEqualTo(ForYouPeriod.Month)
        }

        @Test
        fun `GIVEN unknown or null id WHEN fromId THEN falls back to Day`() {
            // Act & Assert
            assertThat(ForYouPeriod.fromId("42")).isEqualTo(ForYouPeriod.Day)
            assertThat(ForYouPeriod.fromId(null)).isEqualTo(ForYouPeriod.Day)
        }
    }

    @Nested
    inner class ForYouPeriodEntries {

        @Test
        fun `GIVEN ForYouPeriod entries THEN each maps to its segment id title and timeframe`() {
            // Pins the enum's segment ids (portable to TokenSummaryModel), titles and timeframes.
            // Act
            val mapping = ForYouPeriod.entries.map { Triple(it.id, it.title, it.timeframe) }

            // Assert
            assertThat(mapping).containsExactly(
                Triple("0", resourceReference(R.string.common_day), CoinIndicators.Reading.Timeframe.DAY),
                Triple("1", resourceReference(R.string.common_week), CoinIndicators.Reading.Timeframe.WEEK),
                Triple("2", resourceReference(R.string.common_month), CoinIndicators.Reading.Timeframe.MONTH),
            ).inOrder()
        }
    }

    internal data class BadgeModel(
        val coinIndicators: CoinIndicators?,
        val timeframe: CoinIndicators.Reading.Timeframe = CoinIndicators.Reading.Timeframe.DAY,
        val expected: Pair<TextReference, TangemBadgeColor>?,
    )

    private fun createIndicators(vararg readings: CoinIndicators.Reading): CoinIndicators = CoinIndicators(
        symbol = "BTC",
        readings = readings.toList(),
    )

    private fun createReading(
        type: CoinIndicators.Reading.Type,
        signal: CoinIndicators.Reading.Signal,
        timeframe: CoinIndicators.Reading.Timeframe = CoinIndicators.Reading.Timeframe.DAY,
    ): CoinIndicators.Reading = CoinIndicators.Reading(
        type = type,
        name = type.name,
        timeframe = timeframe,
        value = null,
        signal = signal,
        updatedAt = null,
    )

    private companion object {
        /** UserWalletId parses its value as hex, so the ids must be valid hex strings. */
        val WALLET_ID = UserWalletId("01")
        val OTHER_WALLET_ID = UserWalletId("02")
    }
}

private typealias Signal = CoinIndicators.Reading.Signal
private typealias Timeframe = CoinIndicators.Reading.Timeframe