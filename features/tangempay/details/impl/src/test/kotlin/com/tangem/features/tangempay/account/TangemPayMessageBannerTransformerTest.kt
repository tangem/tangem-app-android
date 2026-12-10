package com.tangem.features.tangempay.account

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.tangempay.common.session.createRenewSessionBannerState
import com.tangem.features.tangempay.common.session.withRenewSessionProgress
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class TangemPayMessageBannerTransformerTest {

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN renew session banner WHEN transform THEN renew button progress follows flag`(
        shouldShowProgress: Boolean,
    ) {
        // Arrange
        val bannerState = createRenewSessionBannerState(onRenewClick = {}, isColdWallet = false)
            .withRenewSessionProgress(isLoading = !shouldShowProgress)
        val prevState = detailsState(messageBanner = MessageBannerUM(state = bannerState))

        // Act
        val actual = TangemPayMessageBannerTransformer(shouldShowProgress = shouldShowProgress).transform(prevState)

        // Assert
        assertThat(actual.messageBanner?.state?.primaryButton?.isLoading).isEqualTo(shouldShowProgress)
    }

    @Test
    fun `GIVEN no banner WHEN transform THEN state unchanged`() {
        // Arrange
        val prevState = detailsState(messageBanner = null)

        // Act
        val actual = TangemPayMessageBannerTransformer(shouldShowProgress = true).transform(prevState)

        // Assert
        assertThat(actual).isEqualTo(prevState)
    }

    private fun detailsState(messageBanner: MessageBannerUM?): TangemPayDetailsUM = TangemPayDetailsUM(
        topBarConfig = TangemPayDetailsTopBarConfig(
            onBackClick = {},
            onOpenMenu = {},
            items = persistentListOf(),
            subtitle = TextReference.EMPTY,
        ),
        pullToRefreshConfig = PullToRefreshConfig(isRefreshing = false, onRefresh = {}),
        balanceBlockState = TangemPayDetailsBalanceBlockState.Content(
            actionButtons = persistentListOf(),
            cardsBlockState = null,
            fiatBalance = TextReference.EMPTY,
            isBalanceFlickering = false,
            isNegative = false,
            isInactive = false,
        ),
        isBalanceHidden = false,
        messageBanner = messageBanner,
    )
}