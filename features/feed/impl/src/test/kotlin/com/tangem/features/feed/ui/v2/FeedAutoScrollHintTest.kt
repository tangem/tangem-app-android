package com.tangem.features.feed.ui.v2

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class FeedAutoScrollHintTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NextAutoScrollHintCard {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN row and visited cards WHEN next step asked THEN returns the expected card`(model: NextCardModel) {
            // Act
            val actual = nextAutoScrollHintCard(itemKeys = model.itemKeys, visited = model.visited)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            NextCardModel(itemKeys = listOf(FOR_YOU, PAY, EARN, PREDICT), visited = emptySet(), expected = EARN),
            NextCardModel(itemKeys = listOf(FOR_YOU, PAY, EARN, PREDICT), visited = setOf(EARN), expected = PREDICT),
            NextCardModel(itemKeys = listOf(FOR_YOU, PAY, EARN, PREDICT), visited = setOf(EARN, PREDICT), expected = null),
            NextCardModel(itemKeys = listOf(FOR_YOU, EARN, PREDICT, REFERRAL), visited = setOf(EARN), expected = PREDICT),
            NextCardModel(itemKeys = listOf(FOR_YOU, PAY, PREDICT), visited = setOf(EARN), expected = PREDICT),
            NextCardModel(itemKeys = listOf(FOR_YOU, PAY), visited = emptySet(), expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class HasAutoScrollHint {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN row WHEN hint checked THEN runs only with several product cards`(model: HasHintModel) {
            // Act
            val actual = hasAutoScrollHint(model.itemKeys)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            HasHintModel(itemKeys = listOf(FOR_YOU, EARN, PREDICT), expected = true),
            HasHintModel(itemKeys = listOf(FOR_YOU, REFERRAL), expected = false),
            HasHintModel(itemKeys = emptyList(), expected = false),
        )
    }

    private companion object {
        const val FOR_YOU = "for_you"
        const val PAY = "tangem_pay"
        const val EARN = "earn"
        const val PREDICT = "predictions"
        const val REFERRAL = "referral"
    }
}

internal data class NextCardModel(val itemKeys: List<String>, val visited: Set<String>, val expected: String?)

internal data class HasHintModel(val itemKeys: List<String>, val expected: Boolean)