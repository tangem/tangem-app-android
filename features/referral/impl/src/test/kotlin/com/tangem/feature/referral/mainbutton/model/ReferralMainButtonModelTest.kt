package com.tangem.feature.referral.mainbutton.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.feature.referral.api.ReferralFeatureEntry
import com.tangem.feature.referral.api.ReferralFeatureToggles
import com.tangem.feature.referral.mainbutton.ReferralAwardProvider
import com.tangem.feature.referral.mainbutton.ReferralButtonAnimationStore
import com.tangem.feature.referral.mainbutton.ReferralWalletAvailability
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class ReferralMainButtonModelTest {

    private val router: Router = mockk(relaxed = true)
    private val referralAwardProvider: ReferralAwardProvider = mockk()
    private val referralFeatureToggles: ReferralFeatureToggles = mockk()
    private val animationStore: ReferralButtonAnimationStore = mockk(relaxed = true)
    private val selectedWallet = MutableStateFlow<UserWallet?>(null)
    private val userWalletsListRepository: UserWalletsListRepository = mockk {
        every { selectedUserWallet } returns selectedWallet
    }

    @BeforeEach
    fun setUp() {
        clearMocks(router, referralAwardProvider, referralFeatureToggles, animationStore, answers = true)
        every { referralFeatureToggles.isMainButtonEnabled } returns true
        coEvery { animationStore.isAnimationDue() } returns true
        coEvery { referralAwardProvider.getAward(any()) } returns 10
        selectedWallet.value = createHotWallet(WALLET_A)
    }

    @Test
    fun `GIVEN toggle off WHEN model created THEN button hidden`() = runTest {
        // Arrange
        every { referralFeatureToggles.isMainButtonEnabled } returns false

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isEqualTo(ReferralMainButtonUM.Hidden)
        assertThat(model.isVisible.value).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN locked wallet WHEN model created THEN button hidden without asking for the award`() = runTest {
        // Arrange
        selectedWallet.value = createHotWallet(WALLET_A, isLocked = true)

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isEqualTo(ReferralMainButtonUM.Hidden)
        coVerify(exactly = 0) { referralAwardProvider.getAward(any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN award not known yet WHEN model created THEN icon shown without text`() = runTest {
        // Arrange
        coEvery { referralAwardProvider.getAward(any()) } coAnswers { CompletableDeferred<Int?>().await() }

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.shownState().animationText).isNull()
        assertThat(model.isVisible.value).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN award and animation due WHEN award known THEN text with the award`() = runTest {
        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        val expected = resourceReference(id = R.string.main_referral_button_title, formatArgs = wrappedList("$10"))
        assertThat(model.shownState().animationText).isEqualTo(expected)
        model.onDestroy()
    }

    @Test
    fun `GIVEN award 0 WHEN award known THEN no text`() = runTest {
        // Arrange
        coEvery { referralAwardProvider.getAward(any()) } returns 0

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.shownState().animationText).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN award unknown WHEN asked THEN icon stays without text`() = runTest {
        // Arrange
        coEvery { referralAwardProvider.getAward(any()) } returns null

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.shownState().animationText).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN animation shown this week WHEN award known THEN no text`() = runTest {
        // Arrange
        coEvery { animationStore.isAnimationDue() } returns false

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.shownState().animationText).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN wallet switched during the request WHEN old answer arrives THEN it is ignored`() = runTest {
        // Arrange
        val walletAAnswer = CompletableDeferred<Int?>()
        coEvery { referralAwardProvider.getAward(WALLET_A) } coAnswers { walletAAnswer.await() }
        coEvery { referralAwardProvider.getAward(WALLET_B) } coAnswers { CompletableDeferred<Int?>().await() }
        val model = createModel()
        advanceUntilIdle()

        // Act
        selectedWallet.value = createHotWallet(WALLET_B)
        advanceUntilIdle()
        walletAAnswer.complete(10)
        advanceUntilIdle()

        // Assert
        assertThat(model.shownState().animationText).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN text shown WHEN animation started THEN marked shown and text cleared`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.shownState().onAnimationStarted()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { animationStore.markAnimationShown() }
        assertThat(model.shownState().animationText).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN text ready WHEN model created THEN animation not marked shown by itself`() = runTest {
        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { animationStore.markAnimationShown() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN button shown WHEN clicked THEN referral opened for the selected wallet from Main`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.shownState().onClick()

        // Assert
        val expected = ReferralFeatureEntry(userWalletId = WALLET_A, source = AnalyticsParam.ScreensSources.Main)
        verify(exactly = 1) { router.push(expected, any()) }
        model.onDestroy()
    }

    private fun ReferralMainButtonModel.shownState() = uiState.value as ReferralMainButtonUM.Shown

    private fun TestScope.createModel() = ReferralMainButtonModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        router = router,
        referralAwardProvider = referralAwardProvider,
        referralFeatureToggles = referralFeatureToggles,
        referralWalletAvailability = ReferralWalletAvailability(isDemoCardUseCase = mockk()),
        animationStore = animationStore,
        userWalletsListRepository = userWalletsListRepository,
    )

    private fun createHotWallet(walletId: UserWalletId, isLocked: Boolean = false) = UserWallet.Hot(
        name = "Wallet",
        walletId = walletId,
        hotWalletId = mockk(),
        wallets = if (isLocked) null else emptyList(),
        isBackedUp = true,
    )

    private companion object {
        val WALLET_A = UserWalletId("0A")
        val WALLET_B = UserWalletId("0B")
    }
}