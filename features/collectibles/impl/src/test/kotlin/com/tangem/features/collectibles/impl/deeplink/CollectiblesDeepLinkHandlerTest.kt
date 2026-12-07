package com.tangem.features.collectibles.impl.deeplink

import com.tangem.features.collectibles.api.CollectiblesEntrySource
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.deeplink.DeepLinkRequest
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase.Entry
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.features.collectibles.api.CollectiblesStartRoute
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorRequester
import com.tangem.features.wallet.WalletFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesDeepLinkHandlerTest {

    private val router: Router = mockk()
    private val getCollectiblesEntryUseCase: GetCollectiblesEntryUseCase = mockk()
    private val portfolioSelectorRequester: PortfolioSelectorRequester = mockk()
    private val collectiblesFeatureToggles: CollectiblesFeatureToggles = mockk()

    private val handler = CollectiblesDeepLinkHandler(
        getCollectiblesEntryUseCase = getCollectiblesEntryUseCase,
        portfolioSelectorRequester = portfolioSelectorRequester,
        collectiblesFeatureToggles = collectiblesFeatureToggles,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, getCollectiblesEntryUseCase, portfolioSelectorRequester, collectiblesFeatureToggles)
        every { router.push(any(), any()) } just Runs
        stubPopToWallet(isSuccess = true)
        coEvery { getCollectiblesEntryUseCase(any()) } returns Entry.None
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the collectibles toggle WHEN checked THEN the handler follows it`(isToggleEnabled: Boolean) {
        // Arrange
        every { collectiblesFeatureToggles.isCollectiblesEnabled } returns isToggleEnabled

        // Act
        val isEnabled = handler.isEnabled

        // Assert
        assertThat(isEnabled).isEqualTo(isToggleEnabled)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a wallet id param WHEN handled THEN it is passed as the preferred wallet`(model: WalletParamModel) =
        runTest {
            // Act
            handle(scope = this, queryParams = model.queryParams)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { getCollectiblesEntryUseCase(model.expectedWalletId) }
        }

    @Test
    fun `GIVEN a wallet to open WHEN handled THEN the collectibles are pushed without a picker`() = runTest {
        // Arrange
        coEvery { getCollectiblesEntryUseCase(any()) } returns
            Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = true)

        // Act
        handle(scope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.push(collectibles(WALLET_A, CollectiblesStartRoute.Onboarding), any()) }
        coVerify(exactly = 0) { portfolioSelectorRequester.select(any()) }
    }

    @Test
    fun `GIVEN a choice between wallets WHEN a wallet is picked THEN the collectibles open on it`() = runTest {
        // Arrange
        coEvery { getCollectiblesEntryUseCase(null) } returns CHOICE
        coEvery { portfolioSelectorRequester.select(any()) } returns
            setOf(AccountId.forMainCryptoPortfolio(WALLET_B))

        // Act
        handle(scope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.push(collectibles(WALLET_B, CollectiblesStartRoute.Main), any()) }
        coVerify(exactly = 1) { getCollectiblesEntryUseCase(any()) }
    }

    @Test
    fun `GIVEN a choice between wallets WHEN handled THEN the selector lists multi-currency wallets and offers only the enterable ones`() = runTest {
        // Arrange
        val request = slot<PortfolioSelectorRequester.Request>()
        coEvery { getCollectiblesEntryUseCase(null) } returns
            Entry.ChooseWallet(options = listOf(Entry.Open(userWalletId = WALLET_B, isOnboardingRequired = false)))
        coEvery { portfolioSelectorRequester.select(capture(request)) } returns emptySet()

        // Act
        handle(scope = this)
        advanceUntilIdle()

        // Assert
        val account: AccountStatus = mockk()
        assertThat(request.captured.fetcherMode).isEqualTo(PortfolioFetcher.Mode.All(isOnlyMultiCurrency = true))
        assertThat(request.captured.settings)
            .isEqualTo(PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true, isDs3Modal = true))
        assertThat(request.captured.isEnabled(wallet(WALLET_A), account)).isFalse()
        assertThat(request.captured.isEnabled(wallet(WALLET_B), account)).isTrue()
    }

    @Test
    fun `GIVEN a choice between wallets WHEN the picker is dismissed THEN nothing opens`() = runTest {
        // Arrange
        coEvery { getCollectiblesEntryUseCase(null) } returns CHOICE
        coEvery { portfolioSelectorRequester.select(any()) } returns emptySet()

        // Act
        handle(scope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN no wallet to enter WHEN handled THEN nothing opens`() = runTest {
        // Act
        handle(scope = this)
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
        coVerify(exactly = 0) { portfolioSelectorRequester.select(any()) }
    }

    @Test
    fun `GIVEN a picker left open by a link WHEN another link opens a wallet THEN the picker's entry is cancelled`() =
        runTest {
            // Arrange
            var isPickerCancelled = false
            coEvery { getCollectiblesEntryUseCase(null) } returns CHOICE
            coEvery { portfolioSelectorRequester.select(any()) } coAnswers {
                try {
                    awaitCancellation()
                } finally {
                    isPickerCancelled = true
                }
            }
            coEvery { getCollectiblesEntryUseCase(WALLET_A) } returns
                Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = false)
            handle(scope = this)
            advanceUntilIdle()

            // Act
            handle(scope = this, queryParams = mapOf("user_wallet_id" to "aa"))
            advanceUntilIdle()

            // Assert
            assertThat(isPickerCancelled).isTrue()
            verify(exactly = 1) { router.push(any(), any()) }
            verify(exactly = 1) { router.push(collectibles(WALLET_A, CollectiblesStartRoute.Main), any()) }
        }

    @Test
    fun `GIVEN the wallet screen cannot be reached WHEN handled THEN the entry is not resolved`() = runTest {
        // Arrange
        stubPopToWallet(isSuccess = false)

        // Act
        handle(scope = this)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { getCollectiblesEntryUseCase(any()) }
        verify(exactly = 0) { router.push(any(), any()) }
    }

    private fun stubPopToWallet(isSuccess: Boolean) {
        every { router.popTo(WalletFeatureEntry, any()) } answers { secondArg<(Boolean) -> Unit>().invoke(isSuccess) }
    }

    private fun wallet(walletId: UserWalletId): UserWallet = mockk { every { this@mockk.walletId } returns walletId }

    private fun collectibles(walletId: UserWalletId, startRoute: CollectiblesStartRoute) =
        CollectiblesFeatureEntry(
            userWalletId = walletId,
            startRoute = startRoute,
            source = CollectiblesEntrySource.Deeplink,
        )

    private fun handle(scope: CoroutineScope, queryParams: Map<String, String> = emptyMap()) = handler.handle(
        DeepLinkRequest(
            uri = mockk<Uri>(),
            queryParams = queryParams,
            scope = scope,
            isFromOnNewIntent = false,
            router = router,
        ),
    )

    private fun provideTestModels() = listOf(
        WalletParamModel(queryParams = emptyMap(), expectedWalletId = null),
        WalletParamModel(queryParams = mapOf("user_wallet_id" to "aa"), expectedWalletId = UserWalletId("aa")),
        WalletParamModel(queryParams = mapOf("user_wallet_id" to "not-hex"), expectedWalletId = null),
    )

    data class WalletParamModel(val queryParams: Map<String, String>, val expectedWalletId: UserWalletId?)

    private companion object {
        val WALLET_A = UserWalletId("aa")
        val WALLET_B = UserWalletId("bb")
        val CHOICE = Entry.ChooseWallet(
            options = listOf(
                Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = true),
                Entry.Open(userWalletId = WALLET_B, isOnboardingRequired = false),
            ),
        )
    }
}