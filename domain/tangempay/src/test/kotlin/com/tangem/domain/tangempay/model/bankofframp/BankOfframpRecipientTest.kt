package com.tangem.domain.tangempay.model.bankofframp

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.usecase.bankofframp.bankAccountDetails
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankOfframpRecipientTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN recipient WHEN matchesBankAccount THEN only a saved one is bound to its own id`(model: MatchModel) {
        // Act
        val actual = model.recipient.matchesBankAccount(model.id)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        MatchModel(recipient = BankOfframpRecipient.Saved(SAVED_ID), id = SAVED_ID, expected = true),
        MatchModel(recipient = BankOfframpRecipient.Saved(SAVED_ID), id = SAVED_ID.uppercase(), expected = true),
        MatchModel(recipient = BankOfframpRecipient.Saved(SAVED_ID), id = OTHER_ID, expected = false),
        MatchModel(recipient = BankOfframpRecipient.New(bankAccountDetails()), id = OTHER_ID, expected = true),
    )

    internal data class MatchModel(val recipient: BankOfframpRecipient, val id: String, val expected: Boolean)

    private companion object {
        const val SAVED_ID = "7b0f7d70-ec8f-4d4d-b3f1-41f52b6f4d10"
        const val OTHER_ID = "c2a9e4f1-3b6d-4e8a-9f0c-5d7b1a3e6c24"
    }
}