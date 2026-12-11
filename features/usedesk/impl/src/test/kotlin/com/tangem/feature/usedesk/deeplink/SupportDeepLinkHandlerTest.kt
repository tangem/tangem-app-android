package com.tangem.feature.usedesk.deeplink

import android.net.Uri
import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Route
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetSelectedWalletSyncUseCase
import com.tangem.feature.referral.api.ReferralFeatureEntry
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.utils.logging.TangemLogger
import io.mockk.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class SupportDeepLinkHandlerTest {

    private val router: Router = mockk(relaxed = true)
    private val getSelectedWalletSyncUseCase: GetSelectedWalletSyncUseCase = mockk()
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()

    private val userWallet: UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns USER_WALLET_ID
    }
    private val walletMetaInfo = WalletMetaInfo(userWalletId = USER_WALLET_ID)
    private val deeplinkUsedeskRoute = UsedeskFeatureEntry(
        walletMetaInfo = walletMetaInfo,
        source = AnalyticsParam.ScreensSources.Deeplink,
    )
    private val settingsUsedeskRoute = UsedeskFeatureEntry(
        walletMetaInfo = walletMetaInfo,
        source = AnalyticsParam.ScreensSources.Settings,
    )
    private var stack: List<Route> = emptyList()

    @BeforeEach
    fun setUp() {
        clearMocks(router, getSelectedWalletSyncUseCase, getWalletMetaInfoUseCase)
        mockkObject(TangemLogger)
        every { TangemLogger.e(any(), any(), any()) } just Runs
        every { getSelectedWalletSyncUseCase() } returns Either.Right(userWallet)
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns Either.Right(walletMetaInfo)
        stack = listOf(WalletFeatureEntry)
        every { router.push(any(), any()) } answers { stack = stack + firstArg<Route>() }
        every { router.popToMatching(UsedeskFeatureEntry::class, any(), any()) } answers {
            val predicate = secondArg<(UsedeskFeatureEntry) -> Boolean>()
            val isMatching: (Route) -> Boolean = { it is UsedeskFeatureEntry && predicate(it) }
            stack = stack.dropLastWhile { !isMatching(it) }.ifEmpty { stack }
            thirdArg<(Boolean) -> Unit>().invoke(stack.lastOrNull()?.let(isMatching) == true)
        }
    }

    @AfterEach
    fun tearDown() {
        unmockkObject(TangemLogger)
    }

    @Test
    fun `GIVEN selected wallet and meta info WHEN handled THEN pushes Usedesk with Deeplink source`() =
        runTest {
            // Act
            handle()
            advanceUntilIdle()

            // Assert
            assertThat(stack).containsExactly(WalletFeatureEntry, deeplinkUsedeskRoute).inOrder()
        }

    @Test
    fun `GIVEN no selected wallet WHEN handled THEN does not request meta info and does not push`() =
        runTest {
            // Arrange
            every { getSelectedWalletSyncUseCase() } returns Either.Left(GetUserWalletError.UserWalletNotFound)

            // Act
            handle()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { getWalletMetaInfoUseCase(any<UserWalletId>()) }
            verify(exactly = 0) { router.push(any(), any()) }
            verify(exactly = 1) { TangemLogger.e(any(), any(), any()) }
        }

    @Test
    fun `GIVEN meta info fails WHEN handled THEN does not push`() = runTest {
        // Arrange
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns Either.Left(IllegalStateException("No meta"))

        // Act
        handle()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
        verify(exactly = 1) { TangemLogger.e(any(), any(), any()) }
    }

    @Test
    fun `GIVEN chat on top of stack WHEN handled THEN stack is unchanged`() = runTest {
        // Arrange
        stack = listOf(WalletFeatureEntry, settingsUsedeskRoute)

        // Act
        handle()
        advanceUntilIdle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, settingsUsedeskRoute).inOrder()
    }

    @Test
    fun `GIVEN chat covered by another screen WHEN handled THEN pops back to that chat`() = runTest {
        // Arrange
        stack = listOf(
            WalletFeatureEntry,
            settingsUsedeskRoute,
            ReferralFeatureEntry(userWalletId = USER_WALLET_ID, source = AnalyticsParam.ScreensSources.Deeplink),
        )

        // Act
        handle()
        advanceUntilIdle()

        // Assert
        assertThat(stack).containsExactly(WalletFeatureEntry, settingsUsedeskRoute).inOrder()
    }

    private fun TestScope.handle() = SupportDeepLinkHandler(
        getSelectedWalletSyncUseCase = getSelectedWalletSyncUseCase,
        getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
    ).handle(
        DeepLinkRequest(
            uri = mockk<Uri>(),
            queryParams = emptyMap(),
            scope = this,
            isFromOnNewIntent = false,
            router = router,
        ),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}