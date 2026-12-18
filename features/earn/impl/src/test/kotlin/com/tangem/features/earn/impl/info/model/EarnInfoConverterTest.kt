package com.tangem.features.earn.impl.info.model

import android.text.format.DateFormat
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.res.R as CoreR
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_lightning_20
import com.tangem.core.ui.utils.DateTimeFormatters
import com.tangem.core.ui.utils.formatAsDateTime
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.NetworkAddress
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.impl.fake.FakeEarnPosition
import com.tangem.features.earn.impl.fake.FakeEarnProductPreset
import com.tangem.features.earn.impl.fake.createFakeEarnProduct
import com.tangem.features.earn.impl.fake.fakeReadyState
import com.tangem.features.earn.impl.info.EarnInfoActions
import com.tangem.features.earn.impl.info.ui.state.EarnInfoTab
import com.tangem.features.earn.impl.info.ui.state.EarnInfoUM
import com.tangem.features.earn.impl.picker.ui.state.EarnBenefitUM
import com.tangem.features.earn.product.api.product.DefaultEarnProjection
import com.tangem.features.earn.product.api.product.EarnActionItem
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnFreshness
import com.tangem.features.earn.product.api.product.EarnHowItWorks
import com.tangem.features.earn.product.api.product.EarnInfoLayout
import com.tangem.features.earn.product.api.product.EarnLimits
import com.tangem.features.earn.product.api.product.EarnPosition
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.EarnTextBlock
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.EarnAction
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.StringsSigns
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.collections.immutable.persistentListOf
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class EarnInfoConverterTest {

    private val product = createFakeEarnProduct(FakeEarnProductPreset.Lending)
    private val ethereum = MockCryptoCurrencyFactory().ethereum
    private val converter = EarnInfoConverter(actions = EarnInfoActions())

    private val ready = fakeReadyState(FakeEarnProductPreset.Lending, FakeEarnPosition.Known)
    private val position = (ready.position as EarnPositionState.Known).position

    private val calls = mutableListOf<Call>()
    private val callbacks = EarnInfoConverter.Callbacks(
        onActionClick = { calls += Call.Action(it) },
        onBlocked = { calls += Call.Blocked(it) },
        onInfoClick = { calls += Call.Info(it) },
        onLinkClick = { calls += Call.Link(it) },
        onDetailRowClick = { calls += Call.DetailRow(it) },
        onHowItWorksClick = { calls += Call.HowItWorks(it) },
        onClose = { calls += Call.Close },
    )

    @BeforeEach
    fun resetCalls() {
        calls.clear()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Position {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN position None or Unknown WHEN convert THEN null`(model: EarnPositionState) {
            // Arrange
            val state = ready.copy(position = model)

            // Act
            val actual = convert(ready = state)

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN position Known WHEN convert THEN title is product title, subtitle is the Ethereum in Mainnet text, my funds come from the provider and position`() {
            // Act
            val actual = requireNotNull(convert())

            // Assert
            assertThat(actual.title).isEqualTo(product.title)
            assertThat(actual.subtitle).isEqualTo(resourceReference(CoreR.string.lending_position_subtitle))
            assertThat(actual.myFunds.copy(rows = persistentListOf(), onHowItWorksClick = null)).isEqualTo(
                EarnInfoUM.MyFundsUM(
                    provider = product.provider.title,
                    providerIcon = product.provider.icon,
                    description = position.description,
                    rows = persistentListOf(),
                    onHowItWorksClick = null,
                ),
            )
            assertThat(actual.myFunds.rows.map { it.label to it.value })
                .containsExactlyElementsIn(position.rows.map { it.label to it.textOf() })
                .inOrder()
        }

        @Test
        fun `GIVEN Ready with an offer title WHEN convert THEN title is the offer title`() {
            // Arrange
            val offerTitle = stringReference("Offer")

            // Act
            val actual = requireNotNull(convert(ready = ready.copy(title = offerTitle)))

            // Assert
            assertThat(actual.title).isEqualTo(offerTitle)
        }

        @Test
        fun `GIVEN Ready without subtitle and footer notice WHEN convert THEN default subtitle, no notice and no strategy`() {
            // Act
            val actual = requireNotNull(convert())

            // Assert
            assertThat(actual.subtitle).isEqualTo(resourceReference(CoreR.string.lending_position_subtitle))
            assertThat(actual.footerNotice).isNull()
            assertThat(actual.strategyDescription).isNull()
        }

        @Test
        fun `GIVEN Ready with subtitle and footer notice WHEN convert THEN both are shown`() {
            // Arrange
            val subtitle = stringReference("Ethereum in Ethereum")
            val notice = stringReference("Approximate time: 56 min.")

            // Act
            val actual = requireNotNull(convert(ready = ready.copy(subtitle = subtitle, footerNotice = notice)))

            // Assert
            assertThat(actual.subtitle).isEqualTo(subtitle)
            assertThat(actual.footerNotice).isEqualTo(notice)
        }

        @Test
        fun `GIVEN strategy layout WHEN convert THEN one strategy section with the description and details and no tabs`() {
            // Arrange
            val state = ready.copy(infoLayout = EarnInfoLayout.Strategy)

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.tabs).isEmpty()
            assertThat(actual.strategyDescription).isEqualTo(state.description)
            assertThat(actual.details.map { it.label to it.value })
                .containsExactlyElementsIn(state.details.map { it.label to it.textOf() })
                .inOrder()
        }

        @Test
        fun `GIVEN details with info and link WHEN row clicks THEN callbacks receive the row kind, the info and the url`() {
            // Arrange
            val info = EarnRowInfo.Text(title = stringReference("Risk"), text = stringReference("How risky"))
            val rows = listOf(
                EarnRow(stringReference("Risk"), EarnValue.Text(stringReference("Low")), info, EarnRowKind.Risk),
                EarnRow(
                    label = stringReference("Protocol"),
                    value = EarnValue.Link(stringReference("Aave"), "https://aave.com"),
                    kind = EarnRowKind.Protocol,
                ),
            )
            val actual = requireNotNull(convert(ready = ready.copy(details = rows)))

            // Act
            actual.details[0].onInfoClick?.invoke()
            actual.details[1].onValueClick?.invoke()

            // Assert
            assertThat(calls).containsExactly(
                Call.DetailRow(EarnRowKind.Risk),
                Call.Info(info),
                Call.DetailRow(EarnRowKind.Protocol),
                Call.Link("https://aave.com"),
            ).inOrder()
        }

        @Test
        fun `GIVEN ready WHEN onClose THEN callbacks receive close`() {
            // Arrange
            val actual = requireNotNull(convert())

            // Act
            actual.onClose()

            // Assert
            assertThat(calls).containsExactly(Call.Close)
        }

        private fun provideTestModels() = listOf(EarnPositionState.None, EarnPositionState.Unknown)
    }

    @Nested
    inner class Buttons {

        @Test
        fun `GIVEN ready WHEN convert THEN primary has Primary type and the item label`() {
            // Act
            val actual = requireNotNull(convert())

            // Assert
            assertThat(actual.primary.noOpClick()).isEqualTo(
                TangemButtonUM(text = ready.primary.label, variant = TangemButton.Variant.Primary, size = TangemButton.Size.X12, onClick = NoOp),
            )
        }

        @Test
        fun `GIVEN primary with block WHEN convert THEN primary is dimmed and its click reports the block`() {
            // Arrange
            val state = ready.copy(primary = ready.primary.copy(block = PRODUCT_BLOCK))
            val actual = requireNotNull(convert(ready = state))

            // Act
            actual.primary.onClick()

            // Assert
            assertThat(actual.primary.isDimmed).isTrue()
            assertThat(calls).containsExactly(Call.Blocked(PRODUCT_BLOCK))
        }

        @Test
        fun `GIVEN primary without block WHEN primary click THEN callbacks receive the primary action`() {
            // Arrange
            val actual = requireNotNull(convert())

            // Act
            actual.primary.onClick()

            // Assert
            assertThat(calls).containsExactly(Call.Action(ready.primary.action))
        }

        @Test
        fun `GIVEN empty secondary WHEN convert THEN secondary is empty and primary is present`() {
            // Arrange
            val state = ready.copy(secondary = emptyList())

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.secondary).isEmpty()
            assertThat(actual.primary.text).isEqualTo(ready.primary.label)
        }

        @Test
        fun `GIVEN two secondary actions WHEN convert THEN two buttons in product order with Secondary type`() {
            // Arrange
            val withdraw = EarnActionItem(action = Withdraw())
            val deposit = EarnActionItem(action = Deposit(), label = stringReference("Top up"))
            val state = ready.copy(secondary = listOf(withdraw, deposit))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            val expected = listOf(
                TangemButtonUM(text = withdraw.label, variant = TangemButton.Variant.Secondary, size = TangemButton.Size.X12, onClick = NoOp),
                TangemButtonUM(text = deposit.label, variant = TangemButton.Variant.Secondary, size = TangemButton.Size.X12, onClick = NoOp),
            )
            assertThat(actual.secondary.map { it.noOpClick() }).containsExactlyElementsIn(expected).inOrder()
        }
    }

    @Nested
    inner class Rewards {

        @Test
        fun `GIVEN rewards and fresh data WHEN claim is clicked THEN claim is a Primary button that starts the claim action`() {
            // Arrange
            val rewards = requireNotNull(position.rewards)

            // Act
            val actual = requireNotNull(convert()?.rewards)
            actual.claim.onClick()

            // Assert
            val expected = EarnInfoUM.RewardsUM(
                title = resourceReference(
                    CoreR.string.yield_module_rewards_banner_title,
                    wrappedList(fiatText(rewards.amount.multiply(RATE))),
                ),
                description = resourceReference(CoreR.string.yield_module_rewards_banner_subtitle),
                claim = TangemButtonUM(
                    text = rewards.claimAction.label,
                    variant = TangemButton.Variant.Primary,
                    size = TangemButton.Size.X9,
                    onClick = NoOp,
                ),
            )
            assertThat(actual.copy(claim = actual.claim.noOpClick())).isEqualTo(expected)
            assertThat(calls).containsExactly(Call.Action(rewards.claimAction))
        }

        @Test
        fun `GIVEN a stale position WHEN primary, secondary and claim are clicked THEN each reports the out-of-date block`() {
            // Arrange
            val state = readyWith(position.copy(freshness = EarnFreshness(asOf = OLDER, isStale = true)))

            // Act
            val actual = requireNotNull(convert(ready = state))
            actual.primary.onClick()
            actual.secondary.single().onClick()
            requireNotNull(actual.rewards).claim.onClick()

            // Assert
            assertThat(calls).containsExactly(
                Call.Blocked(OUT_OF_DATE_BLOCK),
                Call.Blocked(OUT_OF_DATE_BLOCK),
                Call.Blocked(OUT_OF_DATE_BLOCK),
            )
        }

        @Test
        fun `GIVEN no rewards WHEN convert THEN rewards is null`() {
            // Arrange
            val state = readyWith(position.copy(rewards = null))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.rewards).isNull()
        }
    }

    @Nested
    inner class Freshness {

        @BeforeEach
        fun mockDatePattern() {
            mockkStatic(DateFormat::class)
            every { DateFormat.getBestDateTimePattern(any(), any()) } returns "MMM d, yyyy HH:mm"
        }

        @AfterEach
        fun unmockDatePattern() {
            unmockkStatic(DateFormat::class)
        }

        @Test
        fun `GIVEN stale position WHEN convert THEN last update shows the time of the last known data`() {
            // Arrange
            val asOf = Instant.parse("2026-12-07T10:15:00Z")
            val state = readyWith(position.copy(freshness = EarnFreshness(asOf = asOf, isStale = true)))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            val expected = resourceReference(
                CoreR.string.token_summary_last_update_subtitle,
                wrappedList(asOf.toEpochMilliseconds().formatAsDateTime(DateTimeFormatters.dateTimeMMMdYYYY)),
            )
            assertThat(actual.lastUpdate).isEqualTo(expected)
        }

        @Test
        fun `GIVEN stale product and position without freshness WHEN convert THEN last update uses the product time`() {
            // Arrange
            val asOf = Instant.parse("2026-12-07T10:15:00Z")
            val state = readyWith(position.copy(freshness = null))
                .copy(freshness = EarnFreshness(asOf = asOf, isStale = true))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            val expected = resourceReference(
                CoreR.string.token_summary_last_update_subtitle,
                wrappedList(asOf.toEpochMilliseconds().formatAsDateTime(DateTimeFormatters.dateTimeMMMdYYYY)),
            )
            assertThat(actual.lastUpdate).isEqualTo(expected)
        }

        @Test
        fun `GIVEN fresh data WHEN convert THEN no last update`() {
            // Arrange
            val fresh = EarnFreshness(asOf = Instant.parse("2026-12-07T10:15:00Z"), isStale = false)
            val state = readyWith(position.copy(freshness = fresh)).copy(freshness = fresh)

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.lastUpdate).isNull()
        }

        @Test
        fun `GIVEN stale freshness WHEN convert THEN both buttons are dimmed with the out-of-date reason`() {
            // Arrange
            val state = ready.copy(
                freshness = EarnFreshness(asOf = Instant.parse("2026-11-09T12:00:00Z"), isStale = true),
                primary = ready.primary.copy(block = PRODUCT_BLOCK),
            )

            // Act
            val actual = requireNotNull(convert(ready = state))
            actual.primary.onClick()
            actual.secondary.single().onClick()

            // Assert
            assertThat(actual.primary.isDimmed).isTrue()
            assertThat(actual.secondary.single().isDimmed).isTrue()
            assertThat(calls).containsExactly(Call.Blocked(OUT_OF_DATE_BLOCK), Call.Blocked(OUT_OF_DATE_BLOCK))
        }

        @Test
        fun `GIVEN fresh data WHEN convert THEN the buttons are not dimmed`() {
            // Arrange
            val state = ready.copy(freshness = EarnFreshness(asOf = Instant.parse("2026-11-09T12:00:00Z"), isStale = false))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.primary.isDimmed).isFalse()
            assertThat(actual.secondary.single().isDimmed).isFalse()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StaleSources {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN product and position freshness WHEN convert THEN every action follows the stale source`(
            model: StaleModel,
        ) {
            // Arrange
            val state = ready.copy(
                freshness = model.productFreshness,
                position = EarnPositionState.Known(position.copy(freshness = model.positionFreshness)),
            )

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.staleState()).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StaleModel(
                name = "stale position, fresh product",
                productFreshness = EarnFreshness(asOf = NEWER, isStale = false),
                positionFreshness = EarnFreshness(asOf = OLDER, isStale = true),
                expected = StaleState(isDimmed = true),
            ),
            StaleModel(
                name = "stale product, fresh position",
                productFreshness = EarnFreshness(asOf = OLDER, isStale = true),
                positionFreshness = EarnFreshness(asOf = NEWER, isStale = false),
                expected = StaleState(isDimmed = true),
            ),
            StaleModel(
                name = "stale product and stale position",
                productFreshness = EarnFreshness(asOf = NEWER, isStale = true),
                positionFreshness = EarnFreshness(asOf = OLDER, isStale = true),
                expected = StaleState(isDimmed = true),
            ),
            StaleModel(
                name = "stale position, no product freshness",
                productFreshness = null,
                positionFreshness = EarnFreshness(asOf = OLDER, isStale = true),
                expected = StaleState(isDimmed = true),
            ),
            StaleModel(
                name = "both fresh",
                productFreshness = EarnFreshness(asOf = NEWER, isStale = false),
                positionFreshness = EarnFreshness(asOf = OLDER, isStale = false),
                expected = StaleState(isDimmed = false),
            ),
            StaleModel(
                name = "no freshness",
                productFreshness = null,
                positionFreshness = null,
                expected = StaleState(isDimmed = false),
            ),
        )
    }

    @Nested
    inner class Balance {

        @Test
        fun `GIVEN fiat rate null WHEN convert THEN balanceFiat is the dash`() {
            // Act
            val actual = requireNotNull(convert(status = status(fiatRate = null)))

            // Assert
            assertThat(actual.balanceFiat).isEqualTo(stringReference(StringsSigns.DASH_SIGN))
        }

        @Test
        fun `GIVEN zero balance WHEN convert THEN crypto shows zero and fiat is the formatted zero fiat`() {
            // Arrange
            val state = readyWith(position.copy(cryptoAmount = BigDecimal.ZERO))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.balanceCrypto).isEqualTo(stringReference(cryptoText(BigDecimal.ZERO)))
            assertThat(actual.balanceFiat).isEqualTo(stringReference(fiatText(BigDecimal.ZERO)))
        }

        @Test
        fun `GIVEN balance and rate WHEN convert THEN crypto is the position amount and fiat is converted by the rate`() {
            // Act
            val actual = requireNotNull(convert())

            // Assert
            assertThat(actual.balanceCrypto).isEqualTo(stringReference(cryptoText(position.cryptoAmount)))
            assertThat(actual.balanceFiat).isEqualTo(stringReference(fiatText(position.cryptoAmount.multiply(RATE))))
        }

        @Test
        fun `GIVEN earned and rate WHEN convert THEN earned shows its fiat value`() {
            // Arrange
            val state = readyWith(position.copy(earned = BigDecimal("0.01"), isEarnedShown = true))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            val expected = resourceReference(
                CoreR.string.earn_vault_earned,
                wrappedList(fiatText(BigDecimal("0.01").multiply(RATE))),
            )
            assertThat(actual.earned).isEqualTo(expected)
        }

        @Test
        fun `GIVEN earned and no rate WHEN convert THEN earned shows its crypto value`() {
            // Arrange
            val state = readyWith(position.copy(earned = BigDecimal("0.01"), isEarnedShown = true))

            // Act
            val actual = requireNotNull(convert(ready = state, status = status(fiatRate = null)))

            // Assert
            val expected = resourceReference(CoreR.string.earn_vault_earned, wrappedList(cryptoText(BigDecimal("0.01"))))
            assertThat(actual.earned).isEqualTo(expected)
        }

        @Test
        fun `GIVEN earned the product does not show WHEN convert THEN no earned`() {
            // Arrange
            val state = readyWith(position.copy(earned = BigDecimal("0.01"), isEarnedShown = false))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.earned).isNull()
        }

        @Test
        fun `GIVEN no earned WHEN convert THEN no earned`() {
            // Arrange
            val state = readyWith(position.copy(earned = null))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.earned).isNull()
        }

        @Test
        fun `GIVEN earned and hidden balance WHEN convert THEN earned is masked`() {
            // Arrange
            val state = readyWith(position.copy(earned = BigDecimal("0.01"), isEarnedShown = true))

            // Act
            val actual = requireNotNull(convert(ready = state, isBalanceHidden = true))

            // Assert
            assertThat(actual.earned).isEqualTo(resourceReference(CoreR.string.earn_vault_earned, wrappedList("***")))
        }

        @Test
        fun `GIVEN hidden balance WHEN convert THEN balance and rewards amounts are masked`() {
            // Act
            val actual = requireNotNull(convert(isBalanceHidden = true))

            // Assert
            assertThat(listOf(actual.balanceFiat, actual.balanceCrypto, actual.rewards?.title))
                .containsExactly(
                    stringReference("***"),
                    stringReference("***"),
                    resourceReference(CoreR.string.yield_module_rewards_banner_title, wrappedList("***")),
                )
                .inOrder()
        }

        @Test
        fun `GIVEN negative earned amount row WHEN convert THEN the row text starts with minus`() {
            // Arrange
            val earned = BigDecimal("-0.01")
            val positionRows = listOf(EarnRow(stringReference("Earned"), EarnValue.Amount(earned)))
            val state = readyWith(position.copy(rows = positionRows))

            // Act
            val actual = requireNotNull(convert(ready = state, isBalanceHidden = false))

            // Assert
            val text = actual.myFunds.rows.single().value
            assertThat(text).isEqualTo(stringReference(cryptoText(earned)))
            assertThat(cryptoText(earned)).startsWith("-")
        }

        @Test
        fun `GIVEN negative position amount WHEN convert THEN fiat balance starts with minus`() {
            // Arrange
            val amount = BigDecimal("-0.01")
            val state = readyWith(position.copy(cryptoAmount = amount))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.balanceFiat).isEqualTo(stringReference(fiatText(amount.multiply(RATE))))
            assertThat(fiatText(amount.multiply(RATE))).startsWith("-")
        }

        @Test
        fun `GIVEN hidden balance WHEN convert THEN only the amounts of my funds are masked`() {
            // Arrange
            val positionRows = listOf(
                EarnRow(stringReference("Total balance"), EarnValue.Amount(BigDecimal("1.482"))),
                EarnRow(stringReference("Status"), EarnValue.Text(stringReference("Active"))),
                EarnRow(stringReference("Position"), EarnValue.Link(stringReference("0xABC"), "https://scan.io/0xABC")),
            )
            val state = readyWith(position.copy(rows = positionRows))

            // Act
            val actual = requireNotNull(convert(ready = state, isBalanceHidden = true))

            // Assert
            assertThat(actual.myFunds.rows.map { it.value })
                .containsExactly(stringReference("***"), stringReference("Active"), stringReference("0xABC"))
                .inOrder()
        }

        @Test
        fun `GIVEN shown balance WHEN convert THEN an amount row is formatted like the header balance`() {
            // Arrange
            val amount = BigDecimal("1.482")
            val positionRows = listOf(EarnRow(stringReference("Total balance"), EarnValue.Amount(amount)))
            val state = readyWith(position.copy(cryptoAmount = amount, rows = positionRows))

            // Act
            val actual = requireNotNull(convert(ready = state, isBalanceHidden = false))

            // Assert
            assertThat(actual.myFunds.rows.single().value).isEqualTo(actual.balanceCrypto)
            assertThat(actual.balanceCrypto).isEqualTo(stringReference(cryptoText(amount)))
        }

        @Test
        fun `GIVEN hidden balance and an amount in the details WHEN convert THEN the amount is shown`() {
            // Arrange
            val minimum = BigDecimal("0.01")
            val detailRows = listOf(EarnRow(stringReference("Minimum deposit"), EarnValue.Amount(minimum)))
            val state = readyWith(position).copy(details = detailRows)

            // Act
            val actual = requireNotNull(convert(ready = state, isBalanceHidden = true))

            // Assert
            assertThat(actual.details.single().value).isEqualTo(stringReference(cryptoText(minimum)))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Tabs {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN benefits and details presence WHEN convert THEN tabs and benefits follow it`(model: TabsModel) {
            // Arrange
            val state = ready.copy(
                benefits = ready.benefits.takeIf { model.hasBenefits }.orEmpty(),
                details = ready.details.takeIf { model.hasDetails }.orEmpty(),
            )

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.tabs).containsExactlyElementsIn(model.expectedTabs).inOrder()
            assertThat(actual.benefits.isEmpty()).isEqualTo(!model.hasBenefits)
            assertThat(actual.details.isEmpty()).isEqualTo(!model.hasDetails)
        }

        @Test
        fun `GIVEN benefits WHEN convert THEN benefits are benefit UMs of the text blocks with their icons`() {
            // Act
            val actual = requireNotNull(convert())

            // Assert
            val expected = ready.benefits.map { block ->
                EarnBenefitUM(icon = block.icon, title = block.title, description = block.description)
            }
            assertThat(actual.benefits).containsExactlyElementsIn(expected).inOrder()
        }

        @Test
        fun `GIVEN benefits with and without an icon WHEN convert THEN each benefit keeps its icon (null stays null)`() {
            // Arrange
            val icon = TangemIconUM.Icon(Icons.ic_lightning_20)
            val withIcon = EarnTextBlock(stringReference("No lock-ups."), stringReference("Anytime"), icon)
            val withoutIcon = EarnTextBlock(stringReference("Withdraw anytime."), stringReference("On demand"))
            val state = ready.copy(benefits = listOf(withIcon, withoutIcon))

            // Act
            val actual = requireNotNull(convert(ready = state))

            // Assert
            assertThat(actual.benefits).containsExactly(
                EarnBenefitUM(icon = icon, title = withIcon.title, description = withIcon.description),
                EarnBenefitUM(icon = null, title = withoutIcon.title, description = withoutIcon.description),
            ).inOrder()
        }

        private fun provideTestModels() = listOf(
            TabsModel(
                hasBenefits = true,
                hasDetails = true,
                expectedTabs = listOf(EarnInfoTab.MyFunds, EarnInfoTab.Benefits, EarnInfoTab.Details),
            ),
            TabsModel(
                hasBenefits = false,
                hasDetails = true,
                expectedTabs = listOf(EarnInfoTab.MyFunds, EarnInfoTab.Details),
            ),
            TabsModel(
                hasBenefits = true,
                hasDetails = false,
                expectedTabs = listOf(EarnInfoTab.MyFunds, EarnInfoTab.Benefits),
            ),
            TabsModel(hasBenefits = false, hasDetails = false, expectedTabs = listOf(EarnInfoTab.MyFunds)),
        )
    }

    @Nested
    inner class HowItWorks {

        @Test
        fun `GIVEN empty apyPeriods, no howItWorks, no rewards, null freshness WHEN convert THEN UM is built and onHowItWorksClick is null`() {
            // Arrange
            val state = readyWith(position.copy(rewards = null)).copy(
                apyPeriods = emptyList(),
                freshness = null,
            )

            // Act
            val actual = convert(ready = state, product = withHowItWorks(null))

            // Assert
            assertThat(actual).isNotNull()
            assertThat(actual?.myFunds?.onHowItWorksClick).isNull()
            assertThat(actual?.rewards).isNull()
        }

        @Test
        fun `GIVEN howItWorks WHEN onHowItWorksClick THEN callbacks onHowItWorksClick receives it`() {
            // Arrange
            val howItWorks = EarnHowItWorks(
                title = stringReference("How it works"),
                entries = listOf(EarnTextBlock(stringReference("Supply"), stringReference("Your ETH is supplied"))),
            )
            val actual = requireNotNull(convert(product = withHowItWorks(howItWorks)))

            // Act
            actual.myFunds.onHowItWorksClick?.invoke()

            // Assert
            assertThat(calls).containsExactly(Call.HowItWorks(howItWorks))
        }

        @Test
        fun `GIVEN ready with own howItWorks WHEN onHowItWorksClick THEN callbacks receive the ready one`() {
            // Arrange
            val own = EarnHowItWorks(
                title = stringReference("Offer: how it works"),
                entries = listOf(EarnTextBlock(stringReference("Deposit"), stringReference("Your ETH is deposited"))),
            )
            val ofProduct = EarnHowItWorks(
                title = stringReference("How it works"),
                entries = listOf(EarnTextBlock(stringReference("Supply"), stringReference("Your ETH is supplied"))),
            )
            val actual = requireNotNull(
                convert(ready = ready.copy(howItWorks = own), product = withHowItWorks(ofProduct)),
            )

            // Act
            actual.myFunds.onHowItWorksClick?.invoke()

            // Assert
            assertThat(calls).containsExactly(Call.HowItWorks(own))
        }

        @Test
        fun `GIVEN howItWorks with empty entries WHEN convert THEN myFunds onHowItWorksClick is null`() {
            // Arrange
            val howItWorks = EarnHowItWorks(title = stringReference("How it works"), entries = emptyList())

            // Act
            val actual = requireNotNull(convert(product = withHowItWorks(howItWorks)))

            // Assert
            assertThat(actual.myFunds.onHowItWorksClick).isNull()
        }
    }

    @Nested
    inner class PooledStaking {

        @Test
        fun `GIVEN the real pooled staking state shape WHEN convert THEN my funds has no rows, no secondary, all three tabs`() {
            // Arrange
            val stakingAction = StakingAction(label = stringReference("Manage"))
            val benefit = EarnTextBlock(
                title = stringReference("Yield from Ethereum itself."),
                description = stringReference("You earn from securing the network, not from lending."),
            )
            val riskInfo = EarnRowInfo.Items(
                title = stringReference("Risk information"),
                items = listOf(EarnTextBlock(stringReference("Low risk"), stringReference("High liquidity"))),
            )
            val withdrawalsInfo = EarnRowInfo.Text(
                title = stringReference("Withdrawals"),
                text = stringReference(
                    "Withdrawals take up to 5 days, because Ethereum releases staked ETH through an exit queue.",
                ),
            )
            val feeInfo = EarnRowInfo.Text(
                title = stringReference("Performance fee"),
                text = stringReference("10% of the yield you earn. It is not charged on the amount you deposit."),
            )
            val details = listOf(
                EarnRow(stringReference("Risk"), EarnValue.Text(stringReference("Low")), riskInfo),
                EarnRow(stringReference("Validator"), EarnValue.Text(stringReference("P2P"))),
                EarnRow(stringReference("Withdrawals"), EarnValue.Text(stringReference("Up to 5 days")), withdrawalsInfo),
                EarnRow(stringReference("Performance fee"), EarnValue.Text(stringReference("10% of yield")), feeInfo),
            )
            val pooledStaking = EarnProductState.Ready(
                rate = EarnProductRate(fraction = BigDecimal("0.03"), type = EarnRateType.APY),
                description = stringReference("Earn variable yield on ETH by staking with P2P."),
                projection = DefaultEarnProjection(netRate = BigDecimal("0.027")),
                benefits = listOf(benefit),
                details = details,
                limits = EarnLimits(minDeposit = BigDecimal("0.01"), remainingCap = null),
                apyPeriods = emptyList(),
                primary = EarnActionItem(stakingAction),
                freshness = null,
                position = EarnPositionState.Known(
                    EarnPosition(
                        cryptoAmount = BigDecimal("0.5"),
                        earned = BigDecimal("0.01"),
                        description = null,
                        rows = emptyList(),
                        rewards = null,
                        freshness = null,
                    ),
                ),
            )

            // Act
            val actual = requireNotNull(convert(ready = pooledStaking, product = withHowItWorks(null)))

            // Assert
            assertThat(actual.myFunds).isEqualTo(
                EarnInfoUM.MyFundsUM(
                    provider = product.provider.title,
                    providerIcon = product.provider.icon,
                    description = null,
                    rows = persistentListOf(),
                    onHowItWorksClick = null,
                ),
            )
            assertThat(actual.balanceCrypto).isEqualTo(stringReference(cryptoText(BigDecimal("0.5"))))
            assertThat(actual.rewards).isNull()
            assertThat(actual.secondary).isEmpty()
            assertThat(actual.tabs)
                .containsExactly(EarnInfoTab.MyFunds, EarnInfoTab.Benefits, EarnInfoTab.Details)
                .inOrder()
            assertThat(actual.benefits)
                .containsExactly(
                    EarnBenefitUM(icon = benefit.icon, title = benefit.title, description = benefit.description),
                )
            assertThat(actual.details.map { Triple(it.label, it.value, it.onInfoClick != null) })
                .containsExactly(
                    Triple(stringReference("Risk"), stringReference("Low"), true),
                    Triple(stringReference("Validator"), stringReference("P2P"), false),
                    Triple(stringReference("Withdrawals"), stringReference("Up to 5 days"), true),
                    Triple(stringReference("Performance fee"), stringReference("10% of yield"), true),
                )
                .inOrder()
            assertThat(actual.primary.noOpClick()).isEqualTo(
                TangemButtonUM(text = stakingAction.label, variant = TangemButton.Variant.Primary, size = TangemButton.Size.X12, onClick = NoOp),
            )
        }
    }

    private fun withHowItWorks(content: EarnHowItWorks?): EarnProduct = object : EarnProduct by product {
        override val howItWorks: EarnHowItWorks? = content
    }

    private fun convert(
        ready: EarnProductState.Ready = this.ready,
        product: EarnProduct = this.product,
        status: CryptoCurrencyStatus = status(),
        isBalanceHidden: Boolean = false,
    ): EarnInfoUM? = converter.convert(
        product = product,
        status = status,
        appCurrency = AppCurrency.Default,
        isBalanceHidden = isBalanceHidden,
        ready = ready,
        callbacks = callbacks,
    )

    private fun readyWith(position: EarnPosition) = ready.copy(position = EarnPositionState.Known(position))

    private fun status(fiatRate: BigDecimal? = RATE) = CryptoCurrencyStatus(
        currency = ethereum,
        value = CryptoCurrencyStatus.Custom(
            amount = BigDecimal.ONE,
            fiatAmount = null,
            fiatRate = fiatRate,
            priceChange = null,
            hasCurrentNetworkTransactions = false,
            pendingTransactions = emptySet(),
            networkAddress = NetworkAddress.Single(
                NetworkAddress.Address(value = "0xUser", type = NetworkAddress.Address.Type.Primary),
            ),
            sources = CryptoCurrencyStatus.Sources(),
        ),
    )

    private fun cryptoText(amount: BigDecimal): String = amount.format { crypto(ethereum) }

    private fun fiatText(amount: BigDecimal): String =
        amount.format { fiat(fiatCurrencyCode = AppCurrency.Default.code, fiatCurrencySymbol = AppCurrency.Default.symbol) }

    private fun EarnRow.textOf(): TextReference = when (val rowValue = value) {
        is EarnValue.Text -> rowValue.text
        is EarnValue.Link -> rowValue.text
        is EarnValue.Amount -> stringReference(cryptoText(rowValue.value))
        is EarnValue.YearlyFiatEarnings -> stringReference(rowValue.value.toPlainString())
    }

    private fun TangemButtonUM.noOpClick() = copy(onClick = NoOp)

    private fun EarnInfoUM.staleState() = StaleState(
        isPrimaryDimmed = primary.isDimmed,
        isSecondaryDimmed = secondary.single().isDimmed,
        isClaimDimmed = requireNotNull(rewards).claim.isDimmed,
    )

    internal data class StaleModel(
        val name: String,
        val productFreshness: EarnFreshness?,
        val positionFreshness: EarnFreshness?,
        val expected: StaleState,
    ) {
        override fun toString(): String = name
    }

    internal data class StaleState(
        val isPrimaryDimmed: Boolean,
        val isSecondaryDimmed: Boolean,
        val isClaimDimmed: Boolean,
    ) {
        constructor(isDimmed: Boolean) : this(isDimmed, isDimmed, isDimmed)
    }

    internal data class TabsModel(
        val hasBenefits: Boolean,
        val hasDetails: Boolean,
        val expectedTabs: List<EarnInfoTab>,
    )

    internal data class StakingAction(override val label: TextReference) : EarnAction {
        override val id: String = "staking"
    }

    internal sealed interface Call {
        data class Action(val action: EarnAction) : Call
        data class Blocked(val block: EarnBlock) : Call
        data class Info(val info: EarnRowInfo) : Call
        data class Link(val url: String) : Call
        data class DetailRow(val row: EarnRowKind?) : Call
        data class HowItWorks(val howItWorks: EarnHowItWorks) : Call
        data object Close : Call
    }

    private companion object {

        val NoOp: () -> Unit = {}
        val RATE = BigDecimal("2000")
        val OLDER: Instant = Instant.parse("2026-11-09T10:00:00Z")
        val NEWER: Instant = Instant.parse("2026-11-09T12:00:00Z")
        val PRODUCT_BLOCK = EarnBlock(reason = stringReference("blocked"))
        val OUT_OF_DATE_BLOCK = EarnBlock(
            reason = resourceReference(CoreR.string.token_button_unavailability_reason_out_of_date_balance),
        )
    }
}