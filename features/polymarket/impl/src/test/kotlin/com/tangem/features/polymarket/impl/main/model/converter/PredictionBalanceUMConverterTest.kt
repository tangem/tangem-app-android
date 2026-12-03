package com.tangem.features.polymarket.impl.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.account.PredictionPositionsValue
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PolymarketChainFamily
import com.tangem.domain.polymarket.model.PolymarketDepositNetwork
import com.tangem.domain.polymarket.model.PolymarketDepositTarget
import com.tangem.domain.polymarket.model.PolymarketDepositToken
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.polymarket.impl.common.funding.RequisitesState
import com.tangem.features.polymarket.impl.common.region.PredictionRegionStatus
import com.tangem.features.polymarket.impl.main.model.PredictionBalanceMode
import com.tangem.features.polymarket.impl.main.model.PredictionWithdrawAvailability
import com.tangem.core.ui.format.bigdecimal.BigDecimalFormatConstants.EMPTY_BALANCE_SIGN
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionBalanceUMConverterTest {

    private val converter = PredictionBalanceUMConverter(
        onAddFundsClick = {},
        onWithdrawClick = {},
        onBalanceModeClick = {},
    )

    @ParameterizedTest
    @ProvideTestModels
    fun convert(model: GatingModel) {
        // Arrange
        val status = model.status

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
                withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                regionStatus = model.regionStatus,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.addFunds.isEnabled).isEqualTo(model.addFundsEnabled)
        assertThat(actual.withdraw.isEnabled).isEqualTo(model.withdrawEnabled)
        assertThat(actual.addFunds.isLoading).isEqualTo(model.isLoading)
        assertThat(actual.withdraw.isLoading).isEqualTo(model.isLoading)
    }

    @Test
    fun `GIVEN a zero balance WHEN converting THEN withdraw is disabled`() {
        // Arrange
        val status = active(balance = "0")

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
                withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                regionStatus = PredictionRegionStatus.ALLOWED,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.withdraw.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN a positive balance and withdraw unavailable WHEN converting THEN withdraw is dimmed but tappable`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Failed,
                withdraw = PredictionWithdrawAvailability.State.UNAVAILABLE,
                regionStatus = PredictionRegionStatus.ALLOWED,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.withdraw.isEnabled).isTrue()
        assertThat(actual.withdraw.isDimmed).isTrue()
    }

    @Test
    fun `GIVEN failed deposit requisites and withdraw available WHEN converting THEN only add funds is dimmed`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Failed,
                withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                regionStatus = PredictionRegionStatus.ALLOWED,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.withdraw.isEnabled).isTrue()
        assertThat(actual.withdraw.isDimmed).isFalse()
        assertThat(actual.addFunds.isDimmed).isTrue()
    }

    @Test
    fun `GIVEN ready deposit requisites and withdraw still loading WHEN converting THEN withdraw is disabled`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
                withdraw = PredictionWithdrawAvailability.State.LOADING,
                regionStatus = PredictionRegionStatus.ALLOWED,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.withdraw.isEnabled).isFalse()
        assertThat(actual.withdraw.isDimmed).isFalse()
    }

    @Test
    fun `GIVEN a positive balance and requisites still loading WHEN converting THEN withdraw is disabled`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Loading,
                withdraw = PredictionWithdrawAvailability.State.LOADING,
                regionStatus = PredictionRegionStatus.ALLOWED,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.withdraw.isEnabled).isFalse()
        assertThat(actual.withdraw.isDimmed).isFalse()
    }

    @Test
    fun `GIVEN a restricted region and ready requisites WHEN converting THEN withdraw is enabled and not dimmed`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            PredictionBalanceUMConverter.Input(
                status = status,
                requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
                withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
                regionStatus = PredictionRegionStatus.RESTRICTED,
                mode = PredictionBalanceMode.AVAILABLE,
            ),
        )

        // Assert
        assertThat(actual.withdraw.isEnabled).isTrue()
        assertThat(actual.withdraw.isDimmed).isFalse()
    }

    @Test
    fun `GIVEN a funded account WHEN converted THEN the balance is stated`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            input(status = status, mode = PredictionBalanceMode.AVAILABLE),
        )

        // Assert
        assertThat(actual.balance).isNotEqualTo(stringReference(value = EMPTY_BALANCE_SIGN))
    }

    @Test
    fun `GIVEN the total mode WHEN converted THEN the balance states the collateral plus the positions`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            input(status = status.copy(positions = positions(amount = "2.5")), mode = PredictionBalanceMode.TOTAL),
        )

        // Assert
        assertThat(actual.balance.plainText()).isEqualTo("$15.00")
        assertThat(actual.label).isEqualTo(resourceReference(R.string.prediction_main_total_balance))
        assertThat(actual.isSwitchEnabled).isTrue()
    }

    @Test
    fun `GIVEN the available mode WHEN converted THEN the balance states the collateral alone`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(
            input(status = status.copy(positions = positions(amount = "2.5")), mode = PredictionBalanceMode.AVAILABLE),
        )

        // Assert
        assertThat(actual.balance.plainText()).isEqualTo("$12.50")
        assertThat(actual.label).isEqualTo(resourceReference(R.string.prediction_main_available_balance))
        assertThat(actual.isSwitchEnabled).isTrue()
    }

    @Test
    fun `GIVEN an unknown positions value WHEN the total mode is converted THEN it falls back to available`() {
        // Arrange
        val status = active(balance = "12.5")

        // Act
        val actual = converter.convert(input(status = status, mode = PredictionBalanceMode.TOTAL))

        // Assert
        assertThat(actual.balance.plainText()).isEqualTo("$12.50")
        assertThat(actual.label).isEqualTo(resourceReference(R.string.prediction_main_available_balance))
        assertThat(actual.isSwitchEnabled).isFalse()
    }

    @Test
    fun `GIVEN the switch is tapped WHEN converted THEN the mode click reaches the model`() {
        // Arrange
        var clicks = 0
        val converter = PredictionBalanceUMConverter(
            onAddFundsClick = {},
            onWithdrawClick = {},
            onBalanceModeClick = { clicks++ },
        )

        // Act
        converter.convert(input(status = ACTIVE, mode = PredictionBalanceMode.AVAILABLE)).onSwitchClick()

        // Assert
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun `GIVEN a wallet onboarded elsewhere WHEN converted THEN the balance reads as unknown`() {
        // Arrange
        val status = PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)

        // Act
        val actual = converter.convert(
            input(status = status, mode = PredictionBalanceMode.AVAILABLE),
        )

        // Assert
        assertThat(actual.balance).isEqualTo(stringReference(value = EMPTY_BALANCE_SIGN))
    }

    @Test
    fun `GIVEN the account is still loading WHEN converted THEN the balance reads as unknown`() {
        // Arrange
        val status = PredictionAccountStatusValue.Loading

        // Act
        val actual = converter.convert(
            input(status = status, mode = PredictionBalanceMode.AVAILABLE),
        )

        // Assert
        assertThat(actual.balance).isEqualTo(stringReference(value = EMPTY_BALANCE_SIGN))
    }

    @Test
    fun `GIVEN requisites still loading WHEN converted THEN add funds is disabled and not loading`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE,
            requisites = RequisitesState.Loading,
            withdraw = PredictionWithdrawAvailability.State.LOADING,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isFalse()
        assertThat(actual.addFunds.isDimmed).isFalse()
        assertThat(actual.addFunds.isLoading).isFalse()
    }

    @Test
    fun `GIVEN requisites failed WHEN converted THEN add funds is dimmed but still tappable`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE,
            requisites = RequisitesState.Failed,
            withdraw = PredictionWithdrawAvailability.State.UNAVAILABLE,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isTrue()
        assertThat(actual.addFunds.isDimmed).isTrue()
    }

    @Test
    fun `GIVEN requisites ready WHEN converted THEN add funds is not dimmed`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE,
            requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
            withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isDimmed).isFalse()
    }

    @Test
    fun `GIVEN requisites ready WHEN converted THEN add funds is enabled`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE,
            requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
            withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isTrue()
    }

    @Test
    fun `GIVEN the region not checked yet WHEN requisites are ready THEN add funds stays disabled`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE,
            requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
            withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
            regionStatus = PredictionRegionStatus.UNKNOWN,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN a restricted region WHEN converting THEN add funds is dimmed but tappable`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE,
            requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
            withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
            regionStatus = PredictionRegionStatus.RESTRICTED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isTrue()
        assertThat(actual.addFunds.isDimmed).isTrue()
    }

    @Test
    fun `GIVEN no deposit address WHEN requisites are ready THEN add funds stays disabled`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE.copy(depositAddress = null),
            requisites = RequisitesState.Ready(target = DEPOSIT_TARGET, options = emptyList()),
            withdraw = PredictionWithdrawAvailability.State.AVAILABLE,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isFalse()
    }

    @Test
    fun `GIVEN no deposit address WHEN requisites failed THEN add funds is dimmed but still tappable`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = ACTIVE.copy(depositAddress = null),
            requisites = RequisitesState.Failed,
            withdraw = PredictionWithdrawAvailability.State.UNAVAILABLE,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isTrue()
        assertThat(actual.addFunds.isDimmed).isTrue()
    }

    @Test
    fun `GIVEN the account is not active WHEN requisites failed THEN add funds stays disabled`() {
        // Arrange
        val input = PredictionBalanceUMConverter.Input(
            status = PredictionAccountStatusValue.NotOnboarded,
            requisites = RequisitesState.Failed,
            withdraw = PredictionWithdrawAvailability.State.UNAVAILABLE,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = PredictionBalanceMode.AVAILABLE,
        )

        // Act
        val actual = converter.convert(input)

        // Assert
        assertThat(actual.addFunds.isEnabled).isFalse()
    }

    internal data class GatingModel(
        val status: PredictionAccountStatusValue,
        val addFundsEnabled: Boolean,
        val withdrawEnabled: Boolean,
        val isLoading: Boolean = false,
        val regionStatus: PredictionRegionStatus = PredictionRegionStatus.ALLOWED,
    )

    private fun provideTestModels() = listOf(
        GatingModel(
            status = PredictionAccountStatusValue.Loading,
            addFundsEnabled = false,
            withdrawEnabled = false,
            isLoading = true,
        ),
        GatingModel(
            status = active(balance = "12.5"),
            addFundsEnabled = true,
            withdrawEnabled = true,
        ),
        GatingModel(
            status = active(balance = "0"),
            addFundsEnabled = true,
            withdrawEnabled = false,
        ),
        GatingModel(
            status = active(balance = "12.5"),
            regionStatus = PredictionRegionStatus.UNKNOWN,
            addFundsEnabled = false,
            withdrawEnabled = true,
        ),
        GatingModel(
            status = active(balance = "0"),
            regionStatus = PredictionRegionStatus.UNKNOWN,
            addFundsEnabled = false,
            withdrawEnabled = false,
        ),
        GatingModel(
            status = active(balance = "12.5"),
            regionStatus = PredictionRegionStatus.RESTRICTED,
            addFundsEnabled = true,
            withdrawEnabled = true,
        ),
        GatingModel(
            status = PredictionAccountStatusValue.Loading,
            regionStatus = PredictionRegionStatus.RESTRICTED,
            addFundsEnabled = true,
            withdrawEnabled = false,
            isLoading = true,
        ),
        GatingModel(
            status = PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL),
            addFundsEnabled = false,
            withdrawEnabled = false,
        ),
        GatingModel(
            status = PredictionAccountStatusValue.NotOnboarded,
            addFundsEnabled = false,
            withdrawEnabled = false,
        ),
        GatingModel(
            status = PredictionAccountStatusValue.Onboarding(
                source = StatusSource.ACTUAL,
                stage = PredictionAccountStatusValue.Onboarding.Stage.DEPLOYING,
            ),
            addFundsEnabled = false,
            withdrawEnabled = false,
        ),
        GatingModel(
            status = PredictionAccountStatusValue.Error.Unavailable,
            addFundsEnabled = false,
            withdrawEnabled = false,
        ),
        GatingModel(
            status = PredictionAccountStatusValue.Error.OnboardingFailed,
            addFundsEnabled = false,
            withdrawEnabled = false,
        ),
    )

    private fun input(status: PredictionAccountStatusValue, mode: PredictionBalanceMode) =
        PredictionBalanceUMConverter.Input(
            status = status,
            requisites = RequisitesState.Loading,
            withdraw = PredictionWithdrawAvailability.State.LOADING,
            regionStatus = PredictionRegionStatus.ALLOWED,
            mode = mode,
        )

    private companion object {

        fun active(balance: String) = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal(balance),
            fiatRate = BigDecimal.ONE,
            depositCurrency = mockk(relaxed = true),
            depositAddress = "0xbridge",
        )

        val ACTIVE = active(balance = "12.5")

        fun positions(amount: String) = PredictionPositionsValue.Known(amount = BigDecimal(amount), source = StatusSource.ACTUAL)

        val DEPOSIT_TARGET = PolymarketDepositTarget(
            network = PolymarketDepositNetwork(
                chainId = PolymarketContracts.CHAIN_ID.toString(),
                chainName = "Polygon",
                family = PolymarketChainFamily.EVM,
                address = "0xrequisites",
                tokens = emptyList(),
            ),
            token = PolymarketDepositToken(
                symbol = "USDC",
                address = PolymarketContracts.USDC_TOKEN_ADDRESS,
                decimals = 6,
                minCheckoutUsd = BigDecimal("2"),
            ),
        )
    }
}

private fun TextReference.plainText(): String = when (this) {
    is TextReference.Combined -> refs.joinToString(separator = "") { it.plainText() }
    is TextReference.Str -> value
    is TextReference.StyledStr -> value
    else -> error("Unexpected reference $this")
}