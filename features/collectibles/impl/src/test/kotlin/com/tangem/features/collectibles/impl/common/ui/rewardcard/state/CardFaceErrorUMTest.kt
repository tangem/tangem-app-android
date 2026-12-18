package com.tangem.features.collectibles.impl.common.ui.rewardcard.state

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CardFaceErrorUMTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a face that failed to load WHEN create THEN it names its side and hints a flip only to an existing side`(
        model: CreateModel,
    ) {
        // Act
        val actual = CardFaceErrorUM.create(side = model.side, hasOtherSide = model.hasOtherSide)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class CreateModel(val side: CardSide, val hasOtherSide: Boolean, val expected: CardFaceErrorUM)

    private fun provideTestModels() = listOf(
        CreateModel(
            side = CardSide.Front,
            hasOtherSide = true,
            expected = CardFaceErrorUM(message = FRONT_ERROR, flipHint = FLIP_HINT),
        ),
        CreateModel(
            side = CardSide.Front,
            hasOtherSide = false,
            expected = CardFaceErrorUM(message = FRONT_ERROR, flipHint = null),
        ),
        CreateModel(
            side = CardSide.Back,
            hasOtherSide = true,
            expected = CardFaceErrorUM(message = BACK_ERROR, flipHint = FLIP_HINT),
        ),
        CreateModel(
            side = CardSide.Back,
            hasOtherSide = false,
            expected = CardFaceErrorUM(message = BACK_ERROR, flipHint = null),
        ),
    )

    private companion object {
        val FRONT_ERROR = resourceReference(R.string.collectibles_card_details_front_load_error)
        val BACK_ERROR = resourceReference(R.string.collectibles_card_details_back_load_error)
        val FLIP_HINT = resourceReference(R.string.collectibles_card_details_flip_hint)
    }
}