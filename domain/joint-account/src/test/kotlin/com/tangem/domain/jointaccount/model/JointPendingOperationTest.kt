package com.tangem.domain.jointaccount.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.jointaccount.model.JointOperationSignerState.Answer
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointPendingOperationTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN own answer WHEN hasOwnSignature THEN true only for a collected signature`(model: Model) {
        // Arrange
        val operation = JointPendingOperation(
            account = mockk(),
            operationId = "27ca1f4e",
            transfer = mockk(),
            initiatorName = null,
            initiatorAddress = null,
            isOwn = model.ownAnswer == Answer.CREATED,
            ownAnswer = model.ownAnswer,
            collected = 1,
            threshold = 2,
        )

        // Act
        val actual = operation.hasOwnSignature

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        Model(ownAnswer = Answer.CREATED, expected = true),
        Model(ownAnswer = Answer.SIGNED, expected = true),
        Model(ownAnswer = Answer.WAITING, expected = false),
        Model(ownAnswer = Answer.DECLINED, expected = false),
        Model(ownAnswer = null, expected = false),
    )

    data class Model(val ownAnswer: Answer?, val expected: Boolean)
}