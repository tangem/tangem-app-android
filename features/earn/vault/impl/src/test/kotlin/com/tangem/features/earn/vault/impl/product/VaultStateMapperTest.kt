package com.tangem.features.earn.vault.impl.product

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.models.earn.EarnVaultRisk
import com.tangem.domain.models.StatusSource
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.DefaultEarnProjection
import com.tangem.features.earn.product.api.product.EarnActionItem
import com.tangem.features.earn.product.api.product.EarnBlock
import com.tangem.features.earn.product.api.product.EarnFreshness
import com.tangem.features.earn.product.api.product.EarnInfoLayout
import com.tangem.features.earn.product.api.product.EarnLimits
import com.tangem.features.earn.product.api.product.EarnPosition
import com.tangem.features.earn.product.api.product.EarnPositionState
import com.tangem.features.earn.product.api.product.EarnProductState
import com.tangem.features.earn.product.api.product.EarnProjection
import com.tangem.features.earn.product.api.product.EarnRisk
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnRowInfo
import com.tangem.features.earn.product.api.product.EarnRowKind
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.product.api.product.detailsRow
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.vault.impl.apy.VaultApyPeriods
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.datetime.Instant
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal class VaultStateMapperTest {

    private val mapper = VaultStateMapper(timeProvider = { NOW.toEpochMilliseconds() })

    @BeforeEach
    fun mockDurationFormat() {
        mockkObject(VaultDurationFormat)
        listOf(2.hours, 1.hours, 56.minutes, 55.minutes + 1.seconds, 30.seconds).forEach { duration ->
            every { VaultDurationFormat.format(duration) } returns duration.toString()
        }
    }

    @AfterEach
    fun unmockDurationFormat() {
        unmockkObject(VaultDurationFormat)
    }

    @Nested
    inner class Availability {

        @Test
        fun `GIVEN no market state WHEN map THEN unavailable`() {
            // Act
            val actual = mapper.map(state = null)

            // Assert
            assertThat(actual).isEqualTo(EarnProductState.Unavailable)
        }

        @Test
        fun `GIVEN position is loading WHEN map THEN loading`() {
            // Arrange
            val state = VaultTestFactory.createMarketState(market = baseMarket(), position = VaultPositionState.Loading)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(EarnProductState.Loading)
        }
    }

    @Nested
    inner class Market {

        @Test
        fun `GIVEN base market without position WHEN map THEN full ready state`() {
            // Arrange
            val market = baseMarket()
            val state = VaultTestFactory.createMarketState(market = market, position = VaultPositionState.None)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady())
        }

        @Test
        fun `GIVEN no published apy WHEN map THEN rate and projection are null`() {
            // Arrange
            val market = baseMarket(currentApy = null, projectionApy = null)
            val state = VaultTestFactory.createMarketState(market = market)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady(rate = null, projection = null))
        }

        @Test
        fun `GIVEN management fee WHEN map THEN management fee row is shown`() {
            // Arrange
            val market = baseMarket(managementFee = BigDecimal("0.01"))
            val state = VaultTestFactory.createMarketState(market = market)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady(managementFee = "1%"))
        }

        @Test
        fun `GIVEN unknown risk and no audit report WHEN map THEN both rows are hidden`() {
            // Arrange
            val market = baseMarket(risk = EarnVaultRisk.UNKNOWN, auditReportUrl = "")
            val state = VaultTestFactory.createMarketState(market = market)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady(risk = null, auditReportUrl = null))
        }

        @Test
        fun `GIVEN zero withdrawal period WHEN map THEN withdrawals are usually instant`() {
            // Arrange
            val market = baseMarket(withdrawalPeriod = Duration.ZERO)
            val state = VaultTestFactory.createMarketState(market = market)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady(isInstantWithdrawal = true))
        }

        @Test
        fun `GIVEN stale market WHEN map THEN freshness is stale`() {
            // Arrange
            val market = baseMarket(isStale = true)
            val state = VaultTestFactory.createMarketState(market = market)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(freshness = EarnFreshness(asOf = MARKET_AS_OF, isStale = true)),
            )
        }
    }

    @Nested
    inner class Actions {

        @Test
        fun `GIVEN deposits disabled WHEN map THEN deposit is blocked`() {
            // Arrange
            val market = baseMarket(isDepositsEnabled = false)
            val state = VaultTestFactory.createMarketState(market = market)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = startEarning(block = EarnBlock(DEPOSITS_PAUSED)),
                ),
            )
        }

        @Test
        fun `GIVEN pending transaction and position WHEN map THEN deposit and withdraw are blocked`() {
            // Arrange
            val market = baseMarket()
            val position = basePosition()
            val state = VaultTestFactory.createMarketState(
                market = market,
                position = VaultPositionState.Loaded(position),
                hasPendingTx = true,
            )

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(block = PENDING_BLOCK),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true), PENDING_BLOCK)),
                    position = expectedPosition(position),
                ),
            )
        }

        @Test
        fun `GIVEN withdrawals disabled WHEN map THEN withdraw is blocked`() {
            // Arrange
            val market = baseMarket(isWithdrawalsEnabled = false)
            val position = basePosition()
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(
                        EarnActionItem(
                            action = Withdraw(isGaslessAllowed = true),
                            block = EarnBlock(WITHDRAWALS_PAUSED),
                        ),
                    ),
                    position = expectedPosition(position),
                ),
            )
        }

        @Test
        fun `GIVEN units locked in the future WHEN map THEN withdraw is blocked until the unlock`() {
            // Arrange
            val market = baseMarket()
            val lockedUntil = NOW + 2.hours
            val position = basePosition(unitsLockedUntil = lockedUntil)
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(
                        EarnActionItem(
                            action = Withdraw(isGaslessAllowed = true),
                            block = EarnBlock(
                                reason = UNITS_LOCKED,
                                until = lockedUntil,
                            ),
                        ),
                    ),
                    position = expectedPosition(position),
                    footerNotice = timeLeft("2h"),
                ),
            )
        }

        @Test
        fun `GIVEN deposit lock not counted by the backend yet WHEN map THEN withdraw is blocked until it ends`() {
            // Arrange
            val market = baseMarket()
            val lockedUntil = NOW + 2.hours
            val position = basePosition(unitsLockedUntil = NOW - 3.hours)
            val state = loadedState(market, position).copy(depositLockedUntil = lockedUntil)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(
                        EarnActionItem(
                            action = Withdraw(isGaslessAllowed = true),
                            block = EarnBlock(reason = UNITS_LOCKED, until = lockedUntil),
                        ),
                    ),
                    position = expectedPosition(position),
                    footerNotice = timeLeft("2h"),
                ),
            )
        }

        @Test
        fun `GIVEN units lock in the past WHEN map THEN withdraw is available`() {
            // Arrange
            val market = baseMarket()
            val position = basePosition(unitsLockedUntil = NOW - 2.hours)
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    position = expectedPosition(position),
                ),
            )
        }
    }

    @Nested
    inner class Position {

        @Test
        fun `GIVEN pending withdrawal only WHEN map THEN position counts it and withdraw is blocked`() {
            // Arrange
            val market = baseMarket()
            val position = basePosition(balance = BigDecimal.ZERO, pendingWithdraw = BigDecimal("0.1"))
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            val queued = BigDecimal("0.1").format { crypto("WETH", state.currency.decimals) }
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(
                        EarnActionItem(
                            action = Withdraw(isGaslessAllowed = true),
                            block = EarnBlock(
                                resourceReference(
                                    id = R.string.earn_withdrawal_result_in_progress,
                                    formatArgs = wrappedList("≈ $queued"),
                                ),
                            ),
                        ),
                    ),
                    position = expectedPosition(
                        position = position,
                        totalBalance = BigDecimal("0.1"),
                    ),
                ),
            )
        }

        @Test
        fun `GIVEN balance and pending withdrawal WHEN map THEN total includes the pending withdrawal and withdraw is open`() {
            // Arrange
            val market = baseMarket()
            val position = basePosition(balance = BigDecimal("1.5"), pendingWithdraw = BigDecimal("0.1"))
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    position = expectedPosition(
                        position = position,
                        totalBalance = BigDecimal("1.6"),
                    ),
                ),
            )
        }

        @Test
        fun `GIVEN empty loaded position WHEN map THEN no position`() {
            // Arrange
            val market = baseMarket()
            val position = basePosition(balance = BigDecimal.ZERO)
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady())
        }

        @ParameterizedTest
        @CsvSource(
            "-0.01, -0.01",
            "-0.000000000000001, -0.000000000000001",
            "-0.000000000000000999, 0",
            "-0.000000000000000001, 0",
        )
        fun `GIVEN negative earned WHEN map THEN sign kept and rounding dust shown as zero`(
            earned: String,
            expected: String,
        ) {
            // Arrange
            val market = baseMarket()
            val position = basePosition(earned = BigDecimal(earned))
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    position = expectedPosition(position, earned = BigDecimal(expected)),
                ),
            )
        }

        @Test
        fun `GIVEN only earned is stale WHEN map THEN earned is hidden`() {
            // Arrange
            val market = baseMarket()
            val position = basePosition(isStale = false, isEarnedStale = true)
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    position = expectedPosition(position, earned = null),
                ),
            )
        }

        @Test
        fun `GIVEN stale position older than market WHEN map THEN freshness takes the older and stale`() {
            // Arrange
            val market = baseMarket()
            val positionAsOf = MARKET_AS_OF - 1.hours
            val position = basePosition(asOf = positionAsOf, isStale = true, earned = BigDecimal("0.2"))
            val state = loadedState(market, position)
            val freshness = EarnFreshness(asOf = positionAsOf, isStale = true)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    freshness = freshness,
                    position = expectedPosition(position, earned = BigDecimal("0.2"), freshness = freshness),
                ),
            )
        }

        @Test
        fun `GIVEN stale empty position WHEN map THEN no position and freshness is stale`() {
            // Arrange
            val market = baseMarket()
            val positionAsOf = MARKET_AS_OF - 1.hours
            val position = basePosition(balance = BigDecimal.ZERO, asOf = positionAsOf, isStale = true)
            val state = loadedState(market, position)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(freshness = EarnFreshness(asOf = positionAsOf, isStale = true)),
            )
        }

        @ParameterizedTest
        @EnumSource(StatusSource::class)
        fun `GIVEN snapshot source WHEN map THEN only a failed refresh is stale`(source: StatusSource) {
            // Arrange
            val position = basePosition()
            val state = VaultTestFactory.createMarketState(
                market = baseMarket(),
                position = VaultPositionState.Loaded(position),
                source = source,
            )
            val freshness = EarnFreshness(asOf = MARKET_AS_OF, isStale = source == StatusSource.ONLY_CACHE)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    freshness = freshness,
                    position = expectedPosition(position, freshness = freshness),
                ),
            )
        }

        @Test
        fun `GIVEN unknown position with last known one WHEN map THEN last known position shown as stale`() {
            // Arrange
            val position = basePosition()
            val state = VaultTestFactory.createMarketState(
                market = baseMarket(),
                position = VaultPositionState.Unknown(last = position),
            )
            val freshness = EarnFreshness(asOf = MARKET_AS_OF, isStale = true)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    secondary = listOf(EarnActionItem(Withdraw(isGaslessAllowed = true))),
                    freshness = freshness,
                    position = expectedPosition(position, freshness = freshness),
                ),
            )
        }

        @Test
        fun `GIVEN unknown position without last known one WHEN map THEN position is unknown and stale`() {
            // Arrange
            val state = VaultTestFactory.createMarketState(
                market = baseMarket(),
                position = VaultPositionState.Unknown(last = null),
            )

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(
                expectedReady(
                    primary = addFunds(),
                    freshness = EarnFreshness(asOf = MARKET_AS_OF, isStale = true),
                    position = EarnPositionState.Unknown,
                ),
            )
        }
    }

    @Nested
    inner class Header {

        @Test
        fun `GIVEN market name starts with the token symbol WHEN map THEN title drops it and ends with Vault`() {
            // Arrange
            val market = baseMarket().copy(name = "ETH Enhanced Yield")
            val state = VaultTestFactory.createMarketState(market = market, position = VaultPositionState.None)

            // Act
            val actual = mapper.map(state = state)

            // Assert
            assertThat(actual).isEqualTo(expectedReady(title = "Enhanced Yield"))
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LockNotice {

        @ParameterizedTest
        @MethodSource("provideRemainingModels")
        fun `GIVEN active lock WHEN lockNoticeOf THEN lock and time left are shown`(model: RemainingModel) {
            // Arrange
            val state = loadedState(
                market = baseMarket(unitLock = 1.hours),
                position = basePosition(unitsLockedUntil = NOW + model.remaining),
            )

            // Act
            val actual = lockNoticeOf(state, NOW)

            // Assert
            assertThat(actual).isEqualTo(
                combinedReference(
                    resourceReference(R.string.earn_vault_lock_notice, wrappedList("1h")),
                    stringReference("\n"),
                    timeLeft(model.timeLeft),
                ),
            )
        }

        @Test
        fun `GIVEN active lock and no unit lock duration WHEN lockNoticeOf THEN only time left is shown`() {
            // Arrange
            val state = loadedState(baseMarket(), basePosition(unitsLockedUntil = NOW + 56.minutes))

            // Act
            val actual = lockNoticeOf(state, NOW)

            // Assert
            assertThat(actual).isEqualTo(timeLeft("56m"))
        }

        @ParameterizedTest
        @MethodSource("provideNoNoticeStates")
        fun `GIVEN lock is not the withdraw block WHEN lockNoticeOf THEN no notice`(state: VaultMarketState) {
            // Act
            val actual = lockNoticeOf(state, NOW)

            // Assert
            assertThat(actual).isNull()
        }

        private fun provideRemainingModels() = listOf(
            RemainingModel(remaining = 56.minutes, timeLeft = "56m"),
            RemainingModel(remaining = 55.minutes + 1.seconds, timeLeft = "55m 1s"),
            RemainingModel(remaining = 30.seconds, timeLeft = "30s"),
            RemainingModel(remaining = 60.minutes, timeLeft = "1h"),
        )

        private fun provideNoNoticeStates(): List<VaultMarketState> {
            val locked = basePosition(unitsLockedUntil = NOW + 56.minutes)
            return listOf(
                VaultTestFactory.createMarketState(
                    market = baseMarket(unitLock = 1.hours),
                    position = VaultPositionState.Loaded(locked),
                    hasPendingTx = true,
                ),
                loadedState(baseMarket(unitLock = 1.hours, isWithdrawalsEnabled = false), locked),
                loadedState(baseMarket(unitLock = 1.hours), basePosition(unitsLockedUntil = NOW - 1.minutes)),
                loadedState(baseMarket(unitLock = 1.hours), basePosition(unitsLockedUntil = null)),
            )
        }
    }

    data class RemainingModel(val remaining: Duration, val timeLeft: String)

    private fun baseMarket(
        currentApy: BigDecimal? = BigDecimal("0.045"),
        projectionApy: BigDecimal? = BigDecimal("0.04"),
        withdrawalPeriod: Duration = 48.hours,
        managementFee: BigDecimal = BigDecimal.ZERO,
        risk: EarnVaultRisk = EarnVaultRisk.MEDIUM,
        auditReportUrl: String = AUDIT_URL,
        isDepositsEnabled: Boolean = true,
        isWithdrawalsEnabled: Boolean = true,
        isStale: Boolean = false,
        unitLock: Duration = Duration.ZERO,
    ) = MockEarnVault.createMarket(
        currentApy = currentApy,
        projectionApy = projectionApy,
        performanceFee = BigDecimal("0.1"),
        managementFee = managementFee,
        risk = risk,
        description = DESCRIPTION,
        auditReportUrl = auditReportUrl,
        withdrawalPeriod = withdrawalPeriod,
        isDepositsEnabled = isDepositsEnabled,
        isWithdrawalsEnabled = isWithdrawalsEnabled,
        asOf = MARKET_AS_OF,
        isStale = isStale,
        unitLock = unitLock,
    )

    private fun basePosition(
        balance: BigDecimal = BigDecimal.ONE,
        pendingWithdraw: BigDecimal = BigDecimal.ZERO,
        earned: BigDecimal = BigDecimal("0.01"),
        unitsLockedUntil: Instant? = null,
        asOf: Instant = MARKET_AS_OF,
        isStale: Boolean = false,
        isEarnedStale: Boolean = isStale,
    ) = VaultTestFactory.createPosition(
        balance = balance,
        pendingWithdraw = pendingWithdraw,
        earned = earned,
        unitsLockedUntil = unitsLockedUntil,
        asOf = asOf,
        isStale = isStale,
        isEarnedStale = isEarnedStale,
    )

    @Suppress("LongParameterList")
    private fun expectedReady(
        rate: EarnProductRate? = EarnProductRate(fraction = BigDecimal("0.05"), type = EarnRateType.APY),
        projection: EarnProjection? = DefaultEarnProjection(BigDecimal("0.04")),
        risk: EarnRisk? = EarnRisk.Medium,
        managementFee: String? = null,
        auditReportUrl: String? = AUDIT_URL,
        isInstantWithdrawal: Boolean = false,
        primary: EarnActionItem = startEarning(),
        secondary: List<EarnActionItem> = emptyList(),
        freshness: EarnFreshness = EarnFreshness(asOf = MARKET_AS_OF, isStale = false),
        position: EarnPositionState = EarnPositionState.None,
        title: String = "gteth",
        footerNotice: TextReference? = null,
    ) = EarnProductState.Ready(
        rate = rate,
        description = stringReference(DESCRIPTION),
        projection = projection,
        benefits = emptyList(),
        details = expectedDetails(risk, managementFee, auditReportUrl, isInstantWithdrawal),
        limits = EarnLimits(minDeposit = BigDecimal.ZERO, remainingCap = null),
        apyPeriods = VaultApyPeriods.All,
        primary = primary,
        secondary = secondary,
        freshness = freshness,
        position = position,
        title = resourceReference(R.string.earn_vault_info_title, wrappedList(title)),
        subtitle = resourceReference(R.string.earn_vault_info_subtitle, wrappedList("Ethereum", "Mainnet")),
        footerNotice = footerNotice,
        infoLayout = EarnInfoLayout.Strategy,
    )

    private fun expectedDetails(
        risk: EarnRisk?,
        managementFee: String?,
        auditReportUrl: String?,
        isInstantWithdrawal: Boolean,
    ): List<EarnRow> {
        val withdrawals = resourceReference(R.string.earn_product_details_withdrawals)
        val managementFeeLabel = resourceReference(R.string.earn_product_details_management_fee)
        val performanceFee = resourceReference(R.string.earn_product_details_performance_fee)
        return listOfNotNull(
            risk?.detailsRow(),
            EarnRow(
                label = resourceReference(R.string.earn_product_details_curator),
                value = EarnValue.Link(text = stringReference("Curator"), url = "https://curator"),
                kind = EarnRowKind.Protocol,
            ),
            if (isInstantWithdrawal) {
                EarnRow(
                    label = withdrawals,
                    value = EarnValue.Text(USUALLY_INSTANT),
                    kind = EarnRowKind.Withdrawals,
                )
            } else {
                EarnRow(
                    label = withdrawals,
                    value = EarnValue.Text(
                        pluralReference(R.plurals.earn_vault_withdrawals_expected_within, 48, wrappedList(48)),
                    ),
                    info = EarnRowInfo.Text(title = withdrawals, text = WITHDRAWALS_INFO),
                    kind = EarnRowKind.Withdrawals,
                )
            },
            managementFee?.let { fee ->
                EarnRow(
                    label = managementFeeLabel,
                    value = EarnValue.Text(
                        resourceReference(R.string.earn_vault_management_fee_value, wrappedList(fee)),
                    ),
                    info = EarnRowInfo.Text(
                        title = managementFeeLabel,
                        text = resourceReference(R.string.earn_vault_management_fee_info, wrappedList(fee)),
                    ),
                )
            },
            EarnRow(
                label = performanceFee,
                value = EarnValue.Text(
                    resourceReference(R.string.earn_product_details_performance_fee_value, wrappedList("10%")),
                ),
                info = EarnRowInfo.Text(
                    title = performanceFee,
                    text = resourceReference(R.string.earn_product_details_performance_fee_info, wrappedList("10%")),
                ),
                kind = EarnRowKind.PerformanceFee,
            ),
            auditReportUrl?.let { url ->
                EarnRow(
                    label = resourceReference(R.string.earn_product_details_audits),
                    value = EarnValue.Link(text = resourceReference(R.string.earn_product_details_reports), url = url),
                    kind = EarnRowKind.Audits,
                )
            },
        )
    }

    private fun expectedPosition(
        position: EarnVaultPosition,
        earned: BigDecimal? = position.earned,
        totalBalance: BigDecimal = position.balance,
        freshness: EarnFreshness = EarnFreshness(asOf = MARKET_AS_OF, isStale = false),
    ) = EarnPositionState.Known(
        EarnPosition(
            cryptoAmount = totalBalance,
            earned = earned,
            description = null,
            rows = emptyList(),
            rewards = null,
            freshness = freshness,
            isEarnedShown = true,
        ),
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Blocks {

        @ParameterizedTest
        @MethodSource("provideWithdrawBlockModels")
        fun `GIVEN market state WHEN withdrawBlockOf THEN block of the last known position`(model: BlockModel) {
            // Act
            val actual = withdrawBlockOf(model.state, NOW)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @ParameterizedTest
        @MethodSource("provideDepositBlockModels")
        fun `GIVEN market state WHEN depositBlockOf THEN block`(model: BlockModel) {
            // Act
            val actual = depositBlockOf(model.state)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideWithdrawBlockModels(): List<BlockModel> {
            val lockedUntil = NOW + 1.hours
            val locked = VaultTestFactory.createPosition(unitsLockedUntil = lockedUntil)
            val lockBlock = EarnBlock(reason = UNITS_LOCKED, until = lockedUntil)
            return listOf(
                BlockModel(
                    state = VaultTestFactory.createMarketState(position = VaultPositionState.Loaded(locked)),
                    expected = lockBlock,
                ),
                BlockModel(
                    state = VaultTestFactory.createMarketState(position = VaultPositionState.Unknown(locked)),
                    expected = lockBlock,
                ),
                BlockModel(
                    state = VaultTestFactory.createMarketState(
                        position = VaultPositionState.Loaded(
                            VaultTestFactory.createPosition(unitsLockedUntil = NOW - 1.hours),
                        ),
                    ),
                    expected = null,
                ),
                BlockModel(
                    state = VaultTestFactory.createMarketState(
                        position = VaultPositionState.Loaded(locked),
                        hasPendingTx = true,
                    ),
                    expected = PENDING_BLOCK,
                ),
                BlockModel(
                    state = VaultTestFactory.createMarketState(
                        market = baseMarket().copy(isWithdrawalsEnabled = false),
                        position = VaultPositionState.Loaded(locked),
                    ),
                    expected = EarnBlock(WITHDRAWALS_PAUSED),
                ),
            )
        }

        private fun provideDepositBlockModels() = listOf(
            BlockModel(state = VaultTestFactory.createMarketState(), expected = null),
            BlockModel(state = VaultTestFactory.createMarketState(hasPendingTx = true), expected = PENDING_BLOCK),
            BlockModel(
                state = VaultTestFactory.createMarketState(market = baseMarket().copy(isDepositsEnabled = false)),
                expected = EarnBlock(DEPOSITS_PAUSED),
            ),
        )
    }

    data class BlockModel(val state: VaultMarketState, val expected: EarnBlock?)

    private fun startEarning(block: EarnBlock? = null) =
        EarnActionItem(action = Deposit(), block = block, label = resourceReference(R.string.eth_yield_start_earning))

    private fun addFunds(block: EarnBlock? = null) =
        EarnActionItem(action = Deposit(), block = block, label = resourceReference(R.string.common_add_funds))

    private fun timeLeft(timeLeft: String) =
        resourceReference(R.string.earn_vault_lock_time_left, wrappedList(timeLeft))

    private fun loadedState(market: EarnVaultMarket, position: EarnVaultPosition) =
        VaultTestFactory.createMarketState(market = market, position = VaultPositionState.Loaded(position))

    private companion object {
        val NOW: Instant = Instant.parse("2026-11-25T12:00:00Z")
        val MARKET_AS_OF: Instant = Instant.parse("2026-11-25T11:00:00Z")
        const val DESCRIPTION = "Curated ETH vault"
        const val AUDIT_URL = "https://audits"
        val PENDING_BLOCK = EarnBlock(resourceReference(R.string.earn_vault_previous_transaction_processing))
        val DEPOSITS_PAUSED = resourceReference(R.string.earn_vault_deposits_paused)
        val WITHDRAWALS_PAUSED = resourceReference(R.string.earn_vault_withdrawals_paused)
        val UNITS_LOCKED = resourceReference(R.string.earn_vault_units_locked)
        val USUALLY_INSTANT = resourceReference(R.string.earn_product_details_usually_instant)
        val WITHDRAWALS_INFO = pluralReference(R.plurals.earn_vault_withdrawals_info, 48, wrappedList(48))
    }
}