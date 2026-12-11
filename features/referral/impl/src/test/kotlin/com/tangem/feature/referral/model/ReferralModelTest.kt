package com.tangem.feature.referral.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.card.MockScanResponseFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.common.ui.alerts.DemoModeGuard
import com.tangem.common.ui.alerts.demoModeDialogMessage
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.card.configs.MultiWalletCardConfig
import com.tangem.domain.demo.IsDemoCardUseCase
import com.tangem.domain.demo.models.DemoConfig
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.feature.referral.analytics.ReferralEvents
import com.tangem.feature.referral.api.ReferralComponent
import com.tangem.feature.referral.domain.ReferralInteractor
import com.tangem.feature.referral.domain.models.DiscountType
import com.tangem.feature.referral.domain.models.ReferralData
import com.tangem.feature.referral.domain.models.TokenData
import com.tangem.feature.referral.models.ReferralStateHolder.ReferralInfoState
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class ReferralModelTest {

    private val demoWallet: UserWallet.Cold = MockUserWalletFactory.create(
        scanResponse = MockScanResponseFactory.create(cardConfig = MultiWalletCardConfig, derivedKeys = emptyMap())
            .let { it.copy(card = it.card.copy(cardId = DEMO_CARD_ID)) },
    )

    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk()
    private val referralInteractor: ReferralInteractor = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val portfolioSelectorController: PortfolioSelectorController = mockk(relaxed = true) {
        every { isAccountMode } returns flowOf(false)
        every { selectedAccountsSync } returns setOf(mockk())
    }

    @Test
    fun `GIVEN demo card wallet WHEN participate clicked and demo dialog closed THEN referral screen closes`() =
        runTest {
            // Arrange
            every { getUserWalletUseCase(demoWallet.walletId) } returns demoWallet.right()
            coEvery { referralInteractor.getReferralStatus(demoWallet.walletId) } returns nonParticipantData
            val dialog = slot<DialogMessage>()
            every { uiMessageSender.send(capture(dialog)) } just runs
            val model = createModel()
            advanceUntilIdle()

            // Act
            (model.uiState.referralInfoState as ReferralInfoState.NonParticipantContent).onParticipateClicked()
            dialog.captured.onDismissRequest()

            // Assert
            val expectedDialog = demoModeDialogMessage(onDismissRequest = dialog.captured.onDismissRequest)
            assertThat(dialog.captured).isEqualTo(expectedDialog)
            verify(exactly = 1) { router.pop(any()) }
            coVerify(exactly = 0) { referralInteractor.startReferral(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN source in params WHEN model created THEN screen opened sent with that source`() = runTest {
        // Arrange
        every { getUserWalletUseCase(demoWallet.walletId) } returns demoWallet.right()
        coEvery { referralInteractor.getReferralStatus(demoWallet.walletId) } returns nonParticipantData

        // Act
        val model = createModel(source = AnalyticsParam.ScreensSources.Main)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(ReferralEvents.ReferralScreenOpened(source = AnalyticsParam.ScreensSources.Main))
        }
        model.onDestroy()
    }

    private fun TestScope.createModel(
        source: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.WalletSettings,
    ) = ReferralModel(
        paramsContainer = MutableParamsContainer(
            ReferralComponent.Params(userWalletId = demoWallet.walletId, source = source),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        portfolioSelectorController = portfolioSelectorController,
        portfolioFetcherFactory = mockk(relaxed = true),
        referralInteractor = referralInteractor,
        analyticsEventHandler = analyticsEventHandler,
        shareManager = mockk(relaxed = true),
        urlOpener = mockk(relaxed = true),
        getUserWalletUseCase = getUserWalletUseCase,
        demoModeGuard = DemoModeGuard(
            isDemoCardUseCase = IsDemoCardUseCase(config = DemoConfig),
            uiMessageSender = uiMessageSender,
        ),
        singleAccountStatusListSupplier = mockk(relaxed = true),
        getBalanceHidingSettingsUseCase = mockk(relaxed = true),
        getSelectedAppCurrencyUseCase = mockk(relaxed = true),
        getAccountCurrencyByAddressUseCase = mockk(relaxed = true),
        router = router,
    )

    private companion object {
        const val DEMO_CARD_ID = "AC01000000041225"

        val nonParticipantData = ReferralData.NonParticipantData(
            award = 10,
            discount = 10,
            discountType = DiscountType.PERCENTAGE,
            tosLink = "https://tangem.com/tos",
            tokens = listOf(
                TokenData(
                    id = "bitcoin",
                    name = "Bitcoin",
                    symbol = "BTC",
                    networkId = "bitcoin",
                    contractAddress = null,
                    decimalCount = 8,
                ),
            ),
        )
    }
}