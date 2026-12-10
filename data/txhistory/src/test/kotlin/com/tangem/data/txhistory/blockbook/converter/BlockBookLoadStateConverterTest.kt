package com.tangem.data.txhistory.blockbook.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.blockbook.BlockBookFixtures.ADDRESS
import com.tangem.domain.txhistory.models.BlockBookLoadState
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookLoadStateEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockBookLoadStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a stored state WHEN toLoadState THEN it is read as the state of the loading`(model: Model) {
        // Act
        val actual = model.entity.toLoadState()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class Model(val entity: BlockBookLoadStateEntity?, val expected: BlockBookLoadState)

    private fun provideTestModels() = listOf(
        Model(entity = null, expected = BlockBookLoadState.NotStarted),
        Model(entity = state(nextPage = 3, isCompleted = false), expected = BlockBookLoadState.InProgress(3)),
        Model(entity = state(nextPage = null, isCompleted = true), expected = BlockBookLoadState.Completed),
        Model(entity = state(nextPage = 4, isCompleted = true), expected = BlockBookLoadState.Completed),
        Model(entity = state(nextPage = null, isCompleted = false), expected = BlockBookLoadState.NotStarted),
    )

    private fun state(nextPage: Int?, isCompleted: Boolean) = BlockBookLoadStateEntity(
        blockchain = "ETH",
        address = ADDRESS,
        nextPage = nextPage,
        isCompleted = isCompleted,
    )
}