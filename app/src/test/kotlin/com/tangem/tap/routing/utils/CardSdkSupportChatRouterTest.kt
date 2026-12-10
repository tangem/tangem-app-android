package com.tangem.tap.routing.utils

import arrow.core.left
import arrow.core.right
import com.tangem.common.UserCodeType
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.core.analytics.models.Basic
import com.tangem.core.navigation.Router
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.usecase.GetWalletsUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.sdk.CardSdkSupportRequest
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CardSdkSupportChatRouterTest {

    private val getWalletsUseCase: GetWalletsUseCase = mockk()
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val rootRouter: Router = mockk(relaxed = true)

    private val walletId = UserWalletId("01")
    private val savedWalletMetaInfo = WalletMetaInfo(userWalletId = walletId, cardId = PRIMARY_CARD_ID)
    private val emptyWalletMetaInfo = WalletMetaInfo(userWalletId = null)
    private val coldWallet: UserWallet.Cold = mockk {
        every { walletId } returns this@CardSdkSupportChatRouterTest.walletId
        every { cardId } returns PRIMARY_CARD_ID
        every { cardsInWallet } returns setOf(PRIMARY_CARD_ID, BACKUP_CARD_ID)
    }

    @BeforeEach
    fun setUp() {
        clearMocks(getWalletsUseCase, getWalletMetaInfoUseCase, analyticsEventHandler, rootRouter)
        every { getWalletsUseCase() } returns flowOf(listOf(coldWallet))
        coEvery { getWalletMetaInfoUseCase(walletId) } returns savedWalletMetaInfo.right()
    }

    @Test
    fun `GIVEN Already Activated request WHEN observed THEN chat opened without wallet and support event sent`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            val chatRouter = createRouter()
            chatRouter.observe(scope = backgroundScope, router = rootRouter)

            // Act
            chatRouter.request(CardSdkSupportRequest.AlreadyActivated)

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(Basic.ButtonSupport(ScreensSources.ExistingWallet)) }
            verify(exactly = 1) {
                rootRouter.push(
                    UsedeskFeatureEntry(walletMetaInfo = emptyWalletMetaInfo, source = ScreensSources.ExistingWallet),
                    any(),
                )
            }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN access code request WHEN observed THEN chat opened with wallet of the card`(model: AccessCodeModel) =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            val chatRouter = createRouter()
            chatRouter.observe(scope = backgroundScope, router = rootRouter)

            // Act
            chatRouter.request(CardSdkSupportRequest.EnterUserCode(type = UserCodeType.AccessCode, cardId = model.cardId))

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(Basic.ButtonSupport(ScreensSources.AccessCode)) }
            verify(exactly = 1) {
                rootRouter.push(
                    UsedeskFeatureEntry(walletMetaInfo = model.expected, source = ScreensSources.AccessCode),
                    any(),
                )
            }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN reset code request WHEN observed THEN chat opened with wallet of the card`(model: AccessCodeModel) =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            val chatRouter = createRouter()
            chatRouter.observe(scope = backgroundScope, router = rootRouter)

            // Act
            chatRouter.request(CardSdkSupportRequest.ResetUserCode(type = UserCodeType.AccessCode, cardId = model.cardId))

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(Basic.ButtonSupport(ScreensSources.AccessCodeRecovery)) }
            verify(exactly = 1) {
                rootRouter.push(
                    UsedeskFeatureEntry(walletMetaInfo = model.expected, source = ScreensSources.AccessCodeRecovery),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN meta info fails WHEN access code request observed THEN chat opened without wallet`() =
        runTest(UnconfinedTestDispatcher()) {
            // Arrange
            coEvery { getWalletMetaInfoUseCase(walletId) } returns IllegalStateException().left()
            val chatRouter = createRouter()
            chatRouter.observe(scope = backgroundScope, router = rootRouter)

            // Act
            chatRouter.request(CardSdkSupportRequest.EnterUserCode(type = UserCodeType.AccessCode, cardId = PRIMARY_CARD_ID))

            // Assert
            verify(exactly = 1) {
                rootRouter.push(
                    UsedeskFeatureEntry(walletMetaInfo = emptyWalletMetaInfo, source = ScreensSources.AccessCode),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN no observer WHEN request THEN nothing opened`() = runTest(UnconfinedTestDispatcher()) {
        // Arrange
        val chatRouter = createRouter()

        // Act
        chatRouter.request(CardSdkSupportRequest.AlreadyActivated)

        // Assert
        verify(exactly = 0) { rootRouter.push(any(), any()) }
        verify(exactly = 0) { analyticsEventHandler.send(any()) }
    }

    private fun createRouter() = CardSdkSupportChatRouter(
        getWalletsUseCase = getWalletsUseCase,
        getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
        analyticsEventHandler = analyticsEventHandler,
    )

    private fun provideTestModels() = listOf(
        AccessCodeModel(name = "primary card", cardId = PRIMARY_CARD_ID, expected = savedWalletMetaInfo),
        AccessCodeModel(name = "backup card", cardId = BACKUP_CARD_ID, expected = savedWalletMetaInfo),
        AccessCodeModel(name = "unknown card", cardId = "AF99000000000009", expected = emptyWalletMetaInfo),
        AccessCodeModel(name = "no card id", cardId = null, expected = emptyWalletMetaInfo),
    )

    internal data class AccessCodeModel(val name: String, val cardId: String?, val expected: WalletMetaInfo) {
        override fun toString(): String = name
    }

    private companion object {
        const val PRIMARY_CARD_ID = "AF99000000000001"
        const val BACKUP_CARD_ID = "AF99000000000002"
    }
}