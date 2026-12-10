package com.tangem.data.txhistory.etherscan.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.txhistory.models.EtherscanLoadState
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanLoadStateEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanStream
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EtherscanLoadStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a stored row or none WHEN toLoadState THEN the state of the list`(model: LoadStateModel) {
        // Act
        val actual = model.entity.toLoadState()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class LoadStateModel(val entity: EtherscanLoadStateEntity?, val expected: EtherscanLoadState)

    private fun provideTestModels() = listOf(
        LoadStateModel(entity = null, expected = EtherscanLoadState.NotStarted),
        LoadStateModel(
            entity = row(nextEndBlock = 250L, isCompleted = false),
            expected = EtherscanLoadState.InProgress(nextEndBlock = 250L),
        ),
        LoadStateModel(
            entity = row(nextEndBlock = null, isCompleted = true),
            expected = EtherscanLoadState.Completed,
        ),
        LoadStateModel(
            entity = row(nextEndBlock = null, isCompleted = false),
            expected = EtherscanLoadState.NotStarted,
        ),
    )

    private fun row(nextEndBlock: Long?, isCompleted: Boolean) = EtherscanLoadStateEntity(
        chainId = 1L,
        address = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74",
        stream = EtherscanStream.Normal,
        nextEndBlock = nextEndBlock,
        isCompleted = isCompleted,
    )
}