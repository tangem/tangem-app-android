package com.tangem.features.feed.components.v2.blocks.order

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class FeedProductCardsRotationTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Rotation {


        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the previous first card WHEN rotated THEN the order starts right after it`(model: RotationModel) {
            // Act
            val actual = rotatedProductCardKeys(previousFirst = model.previousFirst)

            // Assert
            assertThat(actual).containsExactlyElementsIn(model.expected).inOrder()
        }

        private fun provideTestModels() = listOf(
            RotationModel(previousFirst = null, expected = listOf(PAY, EARN, PREDICT, PACKS, REFERRAL)),
            RotationModel(previousFirst = PAY, expected = listOf(EARN, PREDICT, PACKS, REFERRAL, PAY)),
            RotationModel(previousFirst = PREDICT, expected = listOf(PACKS, REFERRAL, PAY, EARN, PREDICT)),
            RotationModel(previousFirst = REFERRAL, expected = listOf(PAY, EARN, PREDICT, PACKS, REFERRAL)),
            // A card that no longer exists restarts the cycle
            RotationModel(previousFirst = "gone", expected = listOf(PAY, EARN, PREDICT, PACKS, REFERRAL)),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LeaderOnceSeen {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the row on screen WHEN asked THEN the leader counts only once cards are seen`(model: LeaderModel) {
            // Act
            val actual = leadingProductCardOnceSeen(
                visibleBlockKeys = listOf(FOR_YOU, EARN, PREDICT),
                blockKeysOnScreen = model.onScreen,
                expansion = model.expansion,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            LeaderModel(onScreen = setOf(FOR_YOU, EARN), expansion = ShtorkaExpansion.PARTIAL, expected = EARN),
            // The leader counts even when only a later card is in the viewport
            LeaderModel(onScreen = setOf(PREDICT), expansion = ShtorkaExpansion.FULL, expected = EARN),
            LeaderModel(onScreen = setOf(FOR_YOU, EARN), expansion = ShtorkaExpansion.PILL, expected = null),
            LeaderModel(onScreen = setOf(FOR_YOU), expansion = ShtorkaExpansion.PARTIAL, expected = null),
        )
    }

    data class RotationModel(val previousFirst: String?, val expected: List<String>)

    data class LeaderModel(val onScreen: Set<String>, val expansion: ShtorkaExpansion, val expected: String?)

    private companion object {
        const val FOR_YOU = "for_you"
        const val PAY = "tangem_pay"
        const val EARN = "earn"
        const val PREDICT = "predictions"
        const val PACKS = "collectibles"
        const val REFERRAL = "referral"
    }
}