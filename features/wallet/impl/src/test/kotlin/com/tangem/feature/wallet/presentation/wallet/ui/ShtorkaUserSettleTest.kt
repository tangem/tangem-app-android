package com.tangem.feature.wallet.presentation.wallet.ui

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds2.shtorka.TangemShtorka
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ShtorkaUserSettleTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN shtorka settled WHEN classified THEN only the user's gesture up counts`(
        model: SettleModel,
    ) {
        // Act
        val actual = shtorkaUserSettle(
            settle = TangemShtorka.Settle(fromDetent = model.from, detent = model.to, isByGesture = model.isByGesture),
            collapsedDetent = COLLAPSED,
            autoOpenDetent = SEMI_OPEN,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class SettleModel(
        val from: TangemShtorka.Detent,
        val to: TangemShtorka.Detent,
        val isByGesture: Boolean,
        val expected: ShtorkaUserSettle,
    )

    private fun provideTestModels() = listOf(
        SettleModel(from = COLLAPSED, to = SEMI_OPEN, isByGesture = true, expected = ShtorkaUserSettle.Raised),
        SettleModel(from = COLLAPSED, to = TangemShtorka.Detent.Full, isByGesture = true, expected = ShtorkaUserSettle.Expanded),
        SettleModel(from = SEMI_OPEN, to = TangemShtorka.Detent.Full, isByGesture = true, expected = ShtorkaUserSettle.Expanded),
        SettleModel(from = TangemShtorka.Detent.Full, to = TangemShtorka.Detent.Full, isByGesture = true, expected = ShtorkaUserSettle.None),
        SettleModel(from = TangemShtorka.Detent.Full, to = SEMI_OPEN, isByGesture = true, expected = ShtorkaUserSettle.None),
        SettleModel(from = SEMI_OPEN, to = COLLAPSED, isByGesture = true, expected = ShtorkaUserSettle.None),
        SettleModel(from = COLLAPSED, to = COLLAPSED, isByGesture = true, expected = ShtorkaUserSettle.None),
        SettleModel(from = COLLAPSED, to = SEMI_OPEN, isByGesture = false, expected = ShtorkaUserSettle.None),
        SettleModel(from = COLLAPSED, to = TangemShtorka.Detent.Full, isByGesture = false, expected = ShtorkaUserSettle.None),
    )

    private companion object {
        val COLLAPSED = TangemShtorka.Detent.Height(value = 60.dp)
        val SEMI_OPEN = TangemShtorka.Detent.Height(value = 330.dp)
    }
}