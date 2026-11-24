package com.tangem.feature.tester.presentation.storybook.page.ds.walleticon

import com.tangem.core.ui.ds2.walleticon.TangemWalletIcon
import com.tangem.feature.tester.presentation.storybook.entity.TangemWalletIconStory
import com.tangem.feature.tester.presentation.storybook.viewmodel.StateUpdater
import com.tangem.feature.tester.presentation.storybook.viewmodel.storyPageFactory

internal fun StateUpdater<TangemWalletIconStory>.build(): TangemWalletIconStory {
    return TangemWalletIconStory(
        type = TangemWalletIconStory.Type.Card,
        size = TangemWalletIcon.Size.X24,
        cardsCount = 1,
        isFallback = false,
        isColored = false,
        onTypeChange = { type -> updateStory { it.copy(type = type) } },
        onSizeChange = { size -> updateStory { it.copy(size = size) } },
        onCardsCountChange = { count -> updateStory { it.copy(cardsCount = count) } },
        onFallbackToggle = { updateStory { it.copy(isFallback = !it.isFallback) } },
        onColoredToggle = { updateStory { it.copy(isColored = !it.isColored) } },
    )
}

internal val tangemWalletIconStoryFactory
    get() = storyPageFactory(StateUpdater<TangemWalletIconStory>::build)