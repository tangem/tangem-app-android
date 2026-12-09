package com.tangem.features.collectibles.impl.common.ui.rewardcard.state

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference

internal enum class CardSide { Front, Back }

/**
 * What a face shows when its image failed to load.
 *
 * @property flipHint null for a card with one side: there is nothing to flip to
 */
internal data class CardFaceErrorUM(val message: TextReference, val flipHint: TextReference?) {

    companion object {
        fun create(side: CardSide, hasOtherSide: Boolean): CardFaceErrorUM = CardFaceErrorUM(
            message = when (side) {
                CardSide.Front -> resourceReference(R.string.collectibles_card_details_front_load_error)
                CardSide.Back -> resourceReference(R.string.collectibles_card_details_back_load_error)
            },
            flipHint = if (hasOtherSide) resourceReference(R.string.collectibles_card_details_flip_hint) else null,
        )
    }
}