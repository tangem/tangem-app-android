package com.tangem.data.txhistory.solana.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.txhistory.models.SolanaLoadState
import com.tangem.store.datasource.txhistory.solana.db.entity.SolanaLoadStateEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SolanaLoadStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun toLoadState(model: LoadStateModel) {
        // Act
        val actual = model.entity.toLoadState()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class LoadStateModel(val entity: SolanaLoadStateEntity?, val expected: SolanaLoadState)

    private fun provideTestModels() = listOf(
        LoadStateModel(entity = null, expected = SolanaLoadState.NotStarted),
        LoadStateModel(entity = entity(token = "10:5", isCompleted = false), expected = SolanaLoadState.InProgress("10:5")),
        LoadStateModel(entity = entity(token = null, isCompleted = true), expected = SolanaLoadState.Completed),
        LoadStateModel(entity = entity(token = "10:5", isCompleted = true), expected = SolanaLoadState.Completed),
        LoadStateModel(entity = entity(token = null, isCompleted = false), expected = SolanaLoadState.NotStarted),
    )

    private fun entity(token: String?, isCompleted: Boolean) = SolanaLoadStateEntity(
        blockchain = "solana",
        address = "wallet",
        sourceAccount = "wallet",
        nextPaginationToken = token,
        isCompleted = isCompleted,
    )
}