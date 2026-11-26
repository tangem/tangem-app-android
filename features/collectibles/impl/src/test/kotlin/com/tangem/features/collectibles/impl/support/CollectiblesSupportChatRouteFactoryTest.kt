package com.tangem.features.collectibles.impl.support

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class CollectiblesSupportChatRouteFactoryTest {

    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()

    private val factory = CollectiblesSupportChatRouteFactory(getWalletMetaInfoUseCase)

    @BeforeEach
    fun resetMocks() {
        clearMocks(getWalletMetaInfoUseCase)
    }

    @Test
    fun `GIVEN wallet meta info WHEN create THEN the chat is tagged Collectibles with the failed tx`() = runTest {
        // Arrange
        coEvery { getWalletMetaInfoUseCase(WALLET_ID) } returns META_INFO.right()

        // Act
        val actual = factory.create(userWalletId = WALLET_ID, failedTxId = TX_ID)

        // Assert
        assertThat(actual).isEqualTo(
            UsedeskFeatureEntry(
                walletMetaInfo = META_INFO,
                source = AnalyticsParam.ScreensSources.Collectibles,
                subject = TX_ID,
            ),
        )
    }

    @Test
    fun `GIVEN meta info fails WHEN create THEN returns null`() = runTest {
        // Arrange
        coEvery { getWalletMetaInfoUseCase(WALLET_ID) } returns IllegalStateException("No wallet").left()

        // Act
        val actual = factory.create(userWalletId = WALLET_ID, failedTxId = null)

        // Assert
        assertThat(actual).isNull()
    }

    private companion object {
        val WALLET_ID = UserWalletId("011")
        val META_INFO = WalletMetaInfo(userWalletId = WALLET_ID)
        const val TX_ID = "0d8b5c2e-41aa"
    }
}