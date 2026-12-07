package com.tangem.features.jointaccount.join.invitepreview.model

import arrow.core.left
import arrow.core.right
import com.arkivanov.decompose.router.slot.SlotNavigation
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.userwallet.converter.WalletIconUMConverter
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.jointaccount.model.JointAccountConfig
import com.tangem.domain.jointaccount.model.JointAccountInvitePreview
import com.tangem.domain.jointaccount.model.JointAccountInvitePreviewError
import com.tangem.domain.jointaccount.usecase.GetJointAccountInvitePreviewUseCase
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletIcon
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.extension.isAccountsSupported
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.GetWalletIconUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.features.jointaccount.join.invitepreview.entity.JointAccountInvitePreviewSheetConfig
import com.tangem.features.jointaccount.join.invitepreview.state.JointAccountInvitePreviewStateController
import com.tangem.features.jointaccount.join.invitepreview.ui.state.JointAccountInvitePreviewUM
import com.tangem.features.jointaccount.join.model.JointAccountJoinChildParams
import com.tangem.features.jointaccount.join.model.JointAccountJoinDraftHolder
import com.tangem.features.jointaccount.join.navigation.JointAccountJoinRoute
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
internal class JointAccountInvitePreviewModelTest {

    private val router: Router = mockk(relaxed = true)
    private val getJointAccountInvitePreviewUseCase: GetJointAccountInvitePreviewUseCase = mockk()
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val portfolioSelectorController: PortfolioSelectorController = mockk()
    private val portfolioFetcher: PortfolioFetcher = mockk(relaxed = true)
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk()
    private val clipboardManager: ClipboardManager = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)
    private val getWalletIconUseCase: GetWalletIconUseCase = mockk {
        every { this@mockk.invoke(any()) } returns UserWalletIcon.Hot
    }

    private val wallet: UserWallet by lazy { mockWallet(id = WALLET_ID, locked = false) }
    private val portfolioData = MutableSharedFlow<PortfolioFetcher.Data>(replay = 1)
    private val isWalletEnabled = MutableStateFlow<(UserWallet, AccountStatus) -> Boolean> { _, _ -> true }

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            analyticsEventHandler,
            router,
            getJointAccountInvitePreviewUseCase,
            ensureWalletLinkedUseCase,
            userWalletsListRepository,
            portfolioSelectorController,
            portfolioFetcherFactory,
        )
        every { portfolioFetcherFactory.create(any(), any()) } returns portfolioFetcher
        every { portfolioFetcher.data } returns portfolioData
        portfolioData.tryEmit(portfolioData(WALLET_ID, OTHER_WALLET_ID))
        every { portfolioSelectorController.selectedAccountWithData(any()) } returns MutableStateFlow(null)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(null)
        every { userWalletsListRepository.selectedUserWallet } returns MutableStateFlow(null)
        every { portfolioSelectorController.selectedAccountSync } returns null
        every { portfolioSelectorController.isEnabled } returns isWalletEnabled
        mockkStatic(WALLET_EXTENSIONS)
        every { any<UserWallet>().isAccountsSupported } returns true
        coEvery { ensureWalletLinkedUseCase(any()) } returns true
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(WALLET_EXTENSIONS)
    }

    @Test
    fun `GIVEN wallets repository still loading WHEN model created THEN load waits instead of failing immediately`() =
        runTest {
            // Arrange — mirrors a cold start via deep link: the list is null until the repository finishes
            val wallets = MutableStateFlow<List<UserWallet>?>(value = null)
            every { userWalletsListRepository.userWallets } returns wallets
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()
            val whileLoading = model.uiState.value
            wallets.value = listOf(wallet)
            advanceUntilIdle()

            // Assert
            assertThat(whileLoading).isInstanceOf(JointAccountInvitePreviewUM.Loading::class.java)
            assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
            coVerify(exactly = 1) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<JointAccountError>()) }
            model.onDestroy()
        }

    /**
     * The endpoint answers per wallet — 409 when *this* wallet already holds a slot — so a pick in the selector
     * has to be previewed again rather than reusing the first wallet's answer.
     */
    @Test
    fun `GIVEN another wallet is picked WHEN it changes THEN the invite is previewed for that wallet`() = runTest {
        // Arrange
        val other = mockWallet(id = OTHER_WALLET_ID, locked = false)
        val picked = MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>(value = null)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, other))
        every { portfolioSelectorController.selectedAccountWithData(any()) } returns picked
        coEvery { getJointAccountInvitePreviewUseCase(any(), INVITE_ID) } returns preview().right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()
        picked.value = other to mockk()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
        coVerify(exactly = 1) { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, INVITE_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN preview shown WHEN another wallet is picked THEN the content stays while it is previewed again`() =
        runTest {
            // Arrange
            val other = mockWallet(id = OTHER_WALLET_ID, locked = false)
            val picked = MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>(value = null)
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, other))
            every { portfolioSelectorController.selectedAccountWithData(any()) } returns picked
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()
            coEvery { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, INVITE_ID) } coAnswers {
                delay(1.seconds)
                preview().right()
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            picked.value = other to mockk()
            runCurrent()
            val whileRefreshing = model.uiState.value
            advanceUntilIdle()

            // Assert
            assertThat(whileRefreshing).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
            whileRefreshing as JointAccountInvitePreviewUM.Content
            assertThat(whileRefreshing.wallet?.name).isEqualTo(other.name)
            assertThat(whileRefreshing.isContinueLoading).isTrue()
            val refreshed = model.uiState.value
            assertThat(refreshed).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
            assertThat((refreshed as JointAccountInvitePreviewUM.Content).isContinueLoading).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a picked wallet is previewed again WHEN continue is tapped before the answer THEN the name step waits`() =
        runTest {
            // Arrange
            val other = mockWallet(id = OTHER_WALLET_ID, locked = false)
            val picked = MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>(value = null)
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, other))
            every { portfolioSelectorController.selectedAccountWithData(any()) } returns picked
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()
            coEvery { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, INVITE_ID) } coAnswers {
                delay(1.seconds)
                JointAccountInvitePreviewError.InvalidLink(cause = IllegalStateException("409")).left()
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            picked.value = other to mockk()
            runCurrent()
            (model.uiState.value as JointAccountInvitePreviewUM.Content).onContinueClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(JointAccountJoinRoute.DisplayName) }
            assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.InvalidLink::class.java)
            model.onDestroy()
        }

    @Test
    fun `GIVEN preview shown WHEN a picked wallet already holds a slot THEN the invalid link screen replaces it`() =
        runTest {
            // Arrange
            val other = mockWallet(id = OTHER_WALLET_ID, locked = false)
            val picked = MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>(value = null)
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, other))
            every { portfolioSelectorController.selectedAccountWithData(any()) } returns picked
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()
            coEvery { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, INVITE_ID) } returns
                JointAccountInvitePreviewError.InvalidLink(cause = IllegalStateException("409")).left()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            picked.value = other to mockk()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.InvalidLink::class.java)
            model.onDestroy()
        }

    @Test
    fun `GIVEN linked wallet WHEN model created THEN the link is ensured before the invite is previewed`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            ensureWalletLinkedUseCase(wallet)
            getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID)
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN wallet link refused WHEN model created THEN the screen closes and the invite is not previewed`() =
        runTest {
            // Arrange
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
            coEvery { ensureWalletLinkedUseCase(wallet) } returns false

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.pop() }
            coVerify(exactly = 0) { getJointAccountInvitePreviewUseCase(any(), any()) }
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN preview shown for the default wallet WHEN a picked wallet's link is refused THEN the default wallet is back`() =
        runTest {
            // Arrange
            val other = mockWallet(id = OTHER_WALLET_ID, locked = false)
            val picked = MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>(value = null)
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, other))
            every { portfolioSelectorController.selectedAccountWithData(any()) } returns picked
            every { portfolioSelectorController.selectAccount(accountId = any()) } answers { picked.value = null }
            coEvery { ensureWalletLinkedUseCase(other) } returns false
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            picked.value = other to mockk()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { portfolioSelectorController.selectAccount(accountId = null) }
            verify(exactly = 0) { router.pop() }
            coVerify(exactly = 0) { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, INVITE_ID) }
            coVerify(exactly = 2) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
            val state = model.uiState.value as JointAccountInvitePreviewUM.Content
            assertThat(state.wallet?.name).isEqualTo(wallet.name)
            assertThat(state.wallet?.deviceIcon).isEqualTo(DeviceIconUM.Mobile)
            assertThat(state.isContinueLoading).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN preview shown for a picked account WHEN the next picked wallet's link is refused THEN that account is back`() =
        runTest {
            // Arrange
            val other = mockWallet(id = OTHER_WALLET_ID, locked = false)
            val pickedAccountId: AccountId = mockk()
            val picked = MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>(value = wallet to mockk())
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, other))
            every { portfolioSelectorController.selectedAccountWithData(any()) } returns picked
            every { portfolioSelectorController.selectedAccountSync } returns pickedAccountId
            every { portfolioSelectorController.selectAccount(accountId = any()) } returns Unit
            coEvery { ensureWalletLinkedUseCase(other) } returns false
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            picked.value = other to mockk()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { portfolioSelectorController.selectAccount(accountId = pickedAccountId) }
            verify(exactly = 0) { router.pop() }
            coVerify(exactly = 0) { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, INVITE_ID) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN backend unreachable at first WHEN model created THEN the preview is retried and loads`() = runTest {
        // Arrange — a link opened right after a Quick Share transfer, the phone has no network for a few seconds
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returnsMany listOf(
            JointAccountInvitePreviewError.Unreachable(cause = IOException()).left(),
            JointAccountInvitePreviewError.Unreachable(cause = IOException()).left(),
            preview().right(),
        )

        // Act
        val model = createModel(testScope = this)
        advanceTimeBy(2.seconds)
        val whileRetrying = model.uiState.value
        advanceUntilIdle()

        // Assert
        assertThat(whileRetrying).isInstanceOf(JointAccountInvitePreviewUM.Loading::class.java)
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
        coVerify(exactly = 3) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN backend stays unreachable WHEN model created THEN state is Failed after the retries`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        val cause = IOException()
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns
            JointAccountInvitePreviewError.Unreachable(cause = cause).left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Failed::class.java)
        coVerify(exactly = 4) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
        // Only the failure the user ends up seeing is reported, not every retried attempt
        verify(exactly = 1) { analyticsEventHandler.send(JointAccountError(source = ErrorSource.Join, cause = cause)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN server error WHEN model created THEN state is Failed without a retry`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        val cause = IllegalStateException()
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns
            JointAccountInvitePreviewError.LoadFailed(cause = cause).left()

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Failed::class.java)
        coVerify(exactly = 1) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
        verify(exactly = 1) { analyticsEventHandler.send(JointAccountError(source = ErrorSource.Join, cause = cause)) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a spent invite WHEN model created THEN the invalid link screen is reported as a join error`() =
        runTest {
            // Arrange
            val cause = IllegalStateException("Conflict")
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
            coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns
                JointAccountInvitePreviewError.InvalidLink(cause = cause).left()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(JointAccountError(source = ErrorSource.Join, cause = cause)) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN selector data missing WHEN preview loaded THEN content waits for the data`() = runTest {
        // Arrange — a cold start through the invite link: the preview answers before the balances are read
        val selectorData = MutableSharedFlow<PortfolioFetcher.Data>(replay = 1)
        every { portfolioFetcher.data } returns selectorData
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()

        // Act
        val model = createModel(testScope = this)
        advanceTimeBy(5.seconds)
        val beforeData = model.uiState.value
        selectorData.emit(portfolioData(WALLET_ID))
        advanceUntilIdle()

        // Assert
        assertThat(beforeData).isInstanceOf(JointAccountInvitePreviewUM.Loading::class.java)
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN selector data before the wallets WHEN wallets arrive THEN content waits for their data`() = runTest {
        // Arrange — the fetcher answers first with nothing to show, while the wallet list is still loading
        val selectorData = MutableSharedFlow<PortfolioFetcher.Data>(replay = 1)
        selectorData.tryEmit(portfolioData())
        val wallets = MutableStateFlow<List<UserWallet>?>(value = null)
        every { portfolioFetcher.data } returns selectorData
        every { userWalletsListRepository.userWallets } returns wallets
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()

        // Act
        val model = createModel(testScope = this)
        runCurrent()
        wallets.value = listOf(wallet)
        advanceTimeBy(5.seconds)
        val beforeData = model.uiState.value
        selectorData.emit(portfolioData(WALLET_ID))
        advanceUntilIdle()

        // Assert
        assertThat(beforeData).isInstanceOf(JointAccountInvitePreviewUM.Loading::class.java)
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN selector data never arrives WHEN the wait runs out THEN content is shown anyway`() = runTest {
        // Arrange
        every { portfolioFetcher.data } returns MutableSharedFlow<PortfolioFetcher.Data>(replay = 1)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns preview().right()

        // Act
        val model = createModel(testScope = this)
        advanceTimeBy(9.seconds)
        val beforeTimeout = model.uiState.value
        advanceUntilIdle()

        // Assert
        assertThat(beforeTimeout).isInstanceOf(JointAccountInvitePreviewUM.Loading::class.java)
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Content::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN selector data missing WHEN preview fails THEN state is Failed at once`() = runTest {
        // Arrange
        every { portfolioFetcher.data } returns MutableSharedFlow<PortfolioFetcher.Data>(replay = 1)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        coEvery { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) } returns
            JointAccountInvitePreviewError.LoadFailed(cause = IllegalStateException()).left()

        // Act
        val model = createModel(testScope = this)
        runCurrent()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Failed::class.java)
        model.onDestroy()
    }

    @Test
    fun `GIVEN no unlocked wallets after sync WHEN model created THEN state is Failed`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(emptyList())

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Failed::class.java)
        coVerify(exactly = 0) { getJointAccountInvitePreviewUseCase(any(), any()) }
        verify(exactly = 1) {
            analyticsEventHandler.send(JointAccountError(source = ErrorSource.Join, errorMessage = "No wallet"))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN preview loaded WHEN continue tapped THEN the name step opens`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        every { portfolioSelectorController.selectedAccountWithData(any()) } returns MutableStateFlow(wallet to mockk())
        coEvery { getJointAccountInvitePreviewUseCase(any(), INVITE_ID) } returns preview().right()
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        (model.uiState.value as JointAccountInvitePreviewUM.Content).onContinueClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { router.push(JointAccountJoinRoute.DisplayName) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN preview loaded WHEN required approvals tapped THEN the About signatures sheet opens`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet))
        every { portfolioSelectorController.selectedAccountWithData(any()) } returns MutableStateFlow(wallet to mockk())
        coEvery { getJointAccountInvitePreviewUseCase(any(), INVITE_ID) } returns preview().right()
        val model = createModel(testScope = this)
        val bottomSheet = FakeSlotHost(model.bottomSheetNavigation)
        advanceUntilIdle()
        val content = model.uiState.value as JointAccountInvitePreviewUM.Content

        // Act
        content.onRequiredApprovalsClick()

        // Assert
        assertThat(bottomSheet.configuration).isEqualTo(
            JointAccountInvitePreviewSheetConfig.AboutSignatures(
                threshold = content.requiredToSign,
                total = content.totalMembers,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN app's wallet has no accounts support WHEN model created THEN invite is previewed for an eligible one`() =
        runTest {
            // Arrange
            val twin = mockWallet(id = OTHER_WALLET_ID, locked = false, accountsSupported = false)
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(twin, wallet))
            every { userWalletsListRepository.selectedUserWallet } returns MutableStateFlow(twin)
            coEvery { getJointAccountInvitePreviewUseCase(any(), INVITE_ID) } returns preview().right()

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            val content = model.uiState.value as JointAccountInvitePreviewUM.Content
            assertThat(content.wallet).isNull()
            coVerify(exactly = 1) { getJointAccountInvitePreviewUseCase(WALLET_ID, INVITE_ID) }
            coVerify(exactly = 0) { getJointAccountInvitePreviewUseCase(OTHER_WALLET_ID, any()) }
            coVerify(exactly = 0) { ensureWalletLinkedUseCase(twin) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN only wallets without accounts support WHEN model created THEN state is Failed`() = runTest {
        // Arrange
        val twin = mockWallet(id = WALLET_ID, locked = false, accountsSupported = false)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(twin))
        every { userWalletsListRepository.selectedUserWallet } returns MutableStateFlow(twin)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value).isInstanceOf(JointAccountInvitePreviewUM.Failed::class.java)
        coVerify(exactly = 0) { getJointAccountInvitePreviewUseCase(any(), any()) }
        verify(exactly = 1) {
            analyticsEventHandler.send(JointAccountError(source = ErrorSource.Join, errorMessage = "No wallet"))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN wallet without accounts support WHEN model created THEN the selector disables it`() = runTest {
        // Arrange
        val twin = mockWallet(id = OTHER_WALLET_ID, locked = false, accountsSupported = false)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(wallet, twin))

        // Act
        val model = createModel(testScope = this)
        val isEnabled = isWalletEnabled.value

        // Assert
        assertThat(isEnabled(wallet, mockk())).isTrue()
        assertThat(isEnabled(twin, mockk())).isFalse()
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope): JointAccountInvitePreviewModel = JointAccountInvitePreviewModel(
        paramsContainer = MutableParamsContainer(
            JointAccountJoinChildParams(inviteId = INVITE_ID, draftHolder = JointAccountJoinDraftHolder()),
        ),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        stateController = JointAccountInvitePreviewStateController(),
        getJointAccountInvitePreviewUseCase = getJointAccountInvitePreviewUseCase,
        ensureWalletLinkedUseCase = ensureWalletLinkedUseCase,
        userWalletsListRepository = userWalletsListRepository,
        portfolioSelectorController = portfolioSelectorController,
        portfolioFetcherFactory = portfolioFetcherFactory,
        clipboardManager = clipboardManager,
        uiMessageSender = uiMessageSender,
        analyticsEventHandler = analyticsEventHandler,
        getWalletIconUseCase = getWalletIconUseCase,
        walletIconUMConverter = WalletIconUMConverter(),
    )

    private fun portfolioData(vararg walletIds: UserWalletId): PortfolioFetcher.Data = PortfolioFetcher.Data(
        appCurrency = AppCurrency.Default,
        isBalanceHidden = false,
        balances = walletIds.associateWith {
            mockk<PortfolioFetcher.PortfolioBalance> { every { accountsBalance.accountStatuses } returns emptyList() }
        },
    )

    private fun preview(): JointAccountInvitePreview = JointAccountInvitePreview(
        config = JointAccountConfig(
            name = "Family savings",
            icon = "Family",
            iconColor = "Azure",
            membersCount = 5,
            threshold = 2,
        ),
        creator = JointAccountInvitePreview.Creator(name = "Alice", address = "0xOwner"),
    )

    private fun mockWallet(id: UserWalletId, locked: Boolean, accountsSupported: Boolean = true): UserWallet {
        val wallet = mockk<UserWallet.Cold> {
            every { walletId } returns id
            every { isLocked } returns locked
            every { name } returns "Wallet ${id.stringValue}"
        }
        every { wallet.isAccountsSupported } returns accountsSupported
        return wallet
    }

    private companion object {
        const val INVITE_ID = "invite-id"
        const val WALLET_EXTENSIONS = "com.tangem.domain.wallets.extension.UserWalletExtensionsKt"
        val WALLET_ID = UserWalletId("aabbcc")
        val OTHER_WALLET_ID = UserWalletId("ddeeff")
    }

    private class FakeSlotHost<C : Any>(navigation: SlotNavigation<C>) {

        var configuration: C? = null
            private set

        init {
            navigation.subscribe { event ->
                val old = configuration
                configuration = event.transformer(old)
                event.onComplete(configuration, old)
            }
        }
    }
}