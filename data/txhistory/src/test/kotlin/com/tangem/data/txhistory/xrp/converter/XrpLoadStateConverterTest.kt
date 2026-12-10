package com.tangem.data.txhistory.xrp.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.txhistory.models.XrpLoadState
import com.tangem.store.datasource.txhistory.xrp.db.entity.XrpLoadStateEntity
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class XrpLoadStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun toLoadState(model: LoadStateModel) {
        // Act
        val actual = model.entity.toLoadState()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class LoadStateModel(val entity: XrpLoadStateEntity?, val expected: XrpLoadState)

    private fun provideTestModels() = listOf(
        LoadStateModel(entity = null, expected = XrpLoadState.NotStarted),
        LoadStateModel(entity = state(marker = "100:5", isCompleted = false), expected = XrpLoadState.InProgress("100:5")),
        LoadStateModel(entity = state(marker = null, isCompleted = true), expected = XrpLoadState.Completed),
        LoadStateModel(entity = state(marker = null, isCompleted = false), expected = XrpLoadState.NotStarted),
        LoadStateModel(entity = state(marker = "100:5", isCompleted = true), expected = XrpLoadState.Completed),
    )

    private fun state(marker: String?, isCompleted: Boolean) = XrpLoadStateEntity(
        blockchain = "ripple",
        address = "rJi7H7dvvMJgWFAfGS1DvDXV631oAPr7Wp",
        nextMarker = marker,
        isCompleted = isCompleted,
    )
}