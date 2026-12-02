package com.tangem.features.collectibles.impl.main.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.features.collectibles.impl.main.ui.state.CollectiblesMainUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesRelinkConverterTest {

    private val onRelinkClick: () -> Unit = {}

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an account status WHEN convert THEN the banner is shown only when an update is required`(
        model: RelinkModel,
    ) {
        // Act
        val actual = CollectiblesRelinkConverter(isHotWallet = model.isHotWallet, onRelinkClick = onRelinkClick)
            .convert(CollectiblesRelinkConverter.Input(record = model.record, isLoading = model.isLoading))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class RelinkModel(
        val record: CollectiblesAccountStatusValue?,
        val expected: CollectiblesMainUM.RelinkUM,
        val isHotWallet: Boolean = false,
        val isLoading: Boolean = false,
    )

    private fun provideTestModels() = listOf(
        RelinkModel(record = null, expected = CollectiblesMainUM.RelinkUM.Hidden),
        RelinkModel(record = CollectiblesAccountStatusValue.NotOnboarded, expected = CollectiblesMainUM.RelinkUM.Hidden),
        RelinkModel(
            record = UPDATE_REQUIRED,
            expected = shown(isLoading = false, isHotWallet = false),
        ),
        RelinkModel(
            record = UPDATE_REQUIRED,
            isLoading = true,
            expected = shown(isLoading = true, isHotWallet = false),
        ),
        RelinkModel(
            record = UPDATE_REQUIRED,
            isHotWallet = true,
            expected = shown(isLoading = false, isHotWallet = true),
        ),
    )

    private fun shown(isLoading: Boolean, isHotWallet: Boolean) = CollectiblesMainUM.RelinkUM.Shown(
        isLoading = isLoading,
        isHotWallet = isHotWallet,
        onRelinkClick = onRelinkClick,
    )

    private companion object {
        val UPDATE_REQUIRED = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
    }
}