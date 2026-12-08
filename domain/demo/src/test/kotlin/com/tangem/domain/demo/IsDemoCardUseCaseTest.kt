package com.tangem.domain.demo

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class IsDemoCardUseCaseTest {

    private val useCase = IsDemoCardUseCase(config = DemoConfig)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a user wallet WHEN invoked THEN true only for a cold wallet of a demo card`(model: UserWalletModel) {
        // Act
        val actual = useCase(model.userWallet)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        UserWalletModel(userWallet = createColdWallet(cardId = DEMO_CARD_ID), expected = true),
        UserWalletModel(userWallet = createColdWallet(cardId = REGULAR_CARD_ID), expected = false),
        UserWalletModel(userWallet = mockk<UserWallet.Hot>(), expected = false),
    )

    private fun createColdWallet(cardId: String): UserWallet.Cold = mockk {
        every { this@mockk.cardId } returns cardId
    }

    data class UserWalletModel(val userWallet: UserWallet, val expected: Boolean)

    private companion object {
        const val DEMO_CARD_ID = "AC01000000041225"
        const val REGULAR_CARD_ID = "FF99000000000000"
    }
}