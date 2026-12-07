package com.tangem.domain.polymarket.sessionkey.operation

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketSessionKeyOperationRequestTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a request WHEN affects the held key THEN only own key operations affect it`(model: AffectsModel) {
        // Act
        val actual = model.request.affects(HELD)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        AffectsModel(PolymarketSessionKeyOperationRequest.Activate, expected = true),
        AffectsModel(PolymarketSessionKeyOperationRequest.ActivateSigned(mockk<PolymarketSessionKeyAuthorization>()), true),
        AffectsModel(PolymarketSessionKeyOperationRequest.Reactivate, expected = true),
        AffectsModel(PolymarketSessionKeyOperationRequest.Extend, expected = true),
        AffectsModel(PolymarketSessionKeyOperationRequest.Revoke(HELD), expected = true),
        AffectsModel(PolymarketSessionKeyOperationRequest.Revoke(HELD.uppercase().replace("0X", "0x")), true),
        AffectsModel(PolymarketSessionKeyOperationRequest.Revoke(FOREIGN), expected = false),
        AffectsModel(PolymarketSessionKeyOperationRequest.SetEnabled(HELD, isEnabled = false), expected = true),
        AffectsModel(PolymarketSessionKeyOperationRequest.SetEnabled(HELD, isEnabled = true), expected = true),
        AffectsModel(PolymarketSessionKeyOperationRequest.SetEnabled(FOREIGN, isEnabled = false), expected = false),
    )

    data class AffectsModel(val request: PolymarketSessionKeyOperationRequest, val expected: Boolean)

    private companion object {
        const val HELD = "0x5e55000000000000000000000000000000000abc"
        const val FOREIGN = "0x5e55000000000000000000000000000000000003"
    }
}