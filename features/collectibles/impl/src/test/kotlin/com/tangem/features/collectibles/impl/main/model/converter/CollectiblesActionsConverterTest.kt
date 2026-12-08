package com.tangem.features.collectibles.impl.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.collectibles.MockCollectibles
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesActionsConverterTest {

    private val converter = CollectiblesActionsConverter(onAddFundsClick = {}, onWithdrawalClick = {})

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an account status WHEN convert THEN add funds needs a read vault and withdrawal a positive balance`(
        model: ActionsModel,
    ) {
        // Act
        val actual = converter.convert(model.status)

        // Assert
        assertThat(actual.map { it.isEnabled })
            .containsExactly(model.isAddFundsEnabled, model.isWithdrawalEnabled)
            .inOrder()
    }

    internal data class ActionsModel(
        val status: CollectiblesAccountStatusValue,
        val isAddFundsEnabled: Boolean,
        val isWithdrawalEnabled: Boolean,
    )

    private fun provideTestModels() = listOf(
        ActionsModel(
            status = CollectiblesAccountStatusValue.Loading,
            isAddFundsEnabled = false,
            isWithdrawalEnabled = false,
        ),
        ActionsModel(
            status = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL),
            isAddFundsEnabled = false,
            isWithdrawalEnabled = false,
        ),
        ActionsModel(
            status = onboarded(amount = BigDecimal.ZERO),
            isAddFundsEnabled = true,
            isWithdrawalEnabled = false,
        ),
        ActionsModel(
            status = onboarded(amount = BigDecimal("0.000001")),
            isAddFundsEnabled = true,
            isWithdrawalEnabled = true,
        ),
        ActionsModel(
            status = CollectiblesAccountStatusValue.UpdateRequired(
                source = StatusSource.ACTUAL,
                vaultBalance = MockCollectibles.vaultBalance(amount = BigDecimal.TEN),
            ),
            isAddFundsEnabled = true,
            isWithdrawalEnabled = true,
        ),
    )

    private fun onboarded(amount: BigDecimal) = CollectiblesAccountStatusValue.Onboarded(
        source = StatusSource.ACTUAL,
        vaultBalance = MockCollectibles.vaultBalance(amount = amount),
    )
}