package com.tangem.features.collectibles.impl.main.model

import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.arkivanov.decompose.router.slot.SlotNavigation
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.ui.extensions.stringReference
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.utils.StringsSigns.THREE_STARS
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusFetcher
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.models.CollectiblePendingPack
import com.tangem.domain.collectibles.usecase.DismissCollectiblePendingPackUseCase
import com.tangem.domain.collectibles.usecase.GetCollectiblePendingPacksUseCase
import com.tangem.domain.collectibles.CollectiblesAccountError
import com.tangem.domain.collectibles.usecase.CreateOrReactivateCollectiblesAccountUseCase
import com.tangem.domain.collectibles.vault.GachaVaultError
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.test.mock.collectibles.MockCollectibles
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.GetViewedTokenReceiveWarningUseCase
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.collectibles.impl.CollectiblesRoute
import com.tangem.features.collectibles.impl.addfunds.CollectiblesReceiveConfigFactory
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ErrorSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.PackUnopenedSource
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ReceiveMethod
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.RegionRestrictionSource
import com.tangem.features.collectibles.impl.main.CollectiblesMainBottomSheetConfig
import com.tangem.features.collectibles.impl.main.CollectiblesMainComponent
import com.tangem.features.collectibles.impl.main.model.converter.CollectiblesBalanceConverter
import com.tangem.features.collectibles.impl.main.ui.state.CollectiblesMainUM
import com.tangem.features.collectibles.impl.support.CollectiblesSupportChatRouteFactory
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.StringsSigns.DASH_SIGN
import com.tangem.domain.collectibles.models.CollectiblesRegionStatus
import com.tangem.domain.collectibles.usecase.GetCollectiblesRegionStatusUseCase
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesPreloader
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.CountryNames
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.math.BigDecimal
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesMainModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val getRegionStatusUseCase: GetCollectiblesRegionStatusUseCase = mockk()
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val createOrReactivateUseCase: CreateOrReactivateCollectiblesAccountUseCase = mockk()
    private val accountStatusSupplier: CollectiblesAccountStatusSupplier = mockk()
    private val accountRepository: CollectiblesAccountRepository = mockk()
    private val accountStatusFetcher: CollectiblesAccountStatusFetcher = mockk()
    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val getPendingPacksUseCase: GetCollectiblePendingPacksUseCase = mockk()
    private val dismissPendingPackUseCase: DismissCollectiblePendingPackUseCase = mockk(relaxed = true)
    private val supportChatRouteFactory: CollectiblesSupportChatRouteFactory = mockk()
    private val storiesPreloader: CollectiblesStoriesPreloader = mockk(relaxUnitFun = true)
    private val getViewedTokenReceiveWarningUseCase: GetViewedTokenReceiveWarningUseCase = mockk()
    private val supportChatRoute: UsedeskFeatureEntry = mockk()

    private val coldWallet = MockUserWalletFactory.create()

    /** The app-selected wallet, deliberately not the one the screen was opened for. */
    private val selectedWallet = coldWallet.copy(walletId = UserWalletId("bb"))

    private lateinit var walletsFlow: MutableStateFlow<List<UserWallet>?>
    private lateinit var statusFlow: MutableStateFlow<CollectiblesAccountStatusValue>
    private lateinit var isBalanceHiddenFlow: MutableStateFlow<Boolean>
    private lateinit var pendingPacksFlow: MutableSharedFlow<List<CollectiblePendingPack>>

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            analyticsEventHandler,
            router,
            messageSender,
            userWalletsListRepository,
            createOrReactivateUseCase,
            accountStatusSupplier,
            accountRepository,
            accountStatusFetcher,
            getSelectedAppCurrencyUseCase,
            getBalanceHidingSettingsUseCase,
            getPendingPacksUseCase,
            dismissPendingPackUseCase,
            getRegionStatusUseCase,
            supportChatRouteFactory,
            storiesPreloader,
            getViewedTokenReceiveWarningUseCase,
        )
        coEvery { getViewedTokenReceiveWarningUseCase() } returns emptySet()
        coEvery { supportChatRouteFactory.create(any(), any()) } returns supportChatRoute
        coEvery { getRegionStatusUseCase(any(), any()) } returns CollectiblesRegionStatus.Allowed
        pendingPacksFlow = MutableSharedFlow(replay = 1)
        walletsFlow = MutableStateFlow(listOf(coldWallet, selectedWallet))
        statusFlow = MutableStateFlow(CollectiblesAccountStatusValue.Loading)
        isBalanceHiddenFlow = MutableStateFlow(false)
        every { userWalletsListRepository.userWallets } returns walletsFlow
        every { accountStatusSupplier(coldWallet.walletId) } returns statusFlow
        every { accountRepository.getStatus(coldWallet.walletId) } returns statusFlow
        every { getSelectedAppCurrencyUseCase.invokeOrDefault() } returns MutableStateFlow(AppCurrency.Default)
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns isBalanceHiddenFlow
        coEvery { accountStatusFetcher(any()) } returns Unit.right()
        every { getPendingPacksUseCase(coldWallet.walletId) } returns pendingPacksFlow
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Chrome {

        @Test
        fun `GIVEN an unread vault WHEN state read THEN the balance is a dash`() = runTest {
            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.balance.crypto).isEqualTo(stringReference(DASH_SIGN))
            assertThat(model.uiState.value.balance.fiatPlain).isEqualTo(stringReference(DASH_SIGN))
            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced vault WHEN state read THEN the balance is the account's own`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Assert
            val expected = CollectiblesBalanceConverter().convert(
                CollectiblesBalanceConverter.Input(
                    status = PRICED_VAULT,
                    appCurrency = AppCurrency.Default,
                    isBalanceHidden = false,
                ),
            )
            assertThat(model.uiState.value.balance).isEqualTo(expected)
            assertThat(model.uiState.value.balance.crypto).isNotEqualTo(stringReference(DASH_SIGN))
            model.onDestroy()
        }

        @Test
        fun `GIVEN a priced vault WHEN balance hidden THEN every balance field is masked`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            isBalanceHiddenFlow.value = true
            advanceUntilIdle()

            // Assert
            val masked = stringReference(THREE_STARS)
            val expected = CollectiblesMainUM.BalanceUM(fiatStyled = masked, fiatPlain = masked, crypto = masked)
            assertThat(model.uiState.value.balance).isEqualTo(expected)
            model.onDestroy()
        }

        @Test
        fun `GIVEN a hidden balance WHEN balance shown again THEN the account's balance is back`() = runTest {
            // Arrange
            isBalanceHiddenFlow.value = true
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            isBalanceHiddenFlow.value = false
            advanceUntilIdle()

            // Assert
            val expected = CollectiblesBalanceConverter().convert(
                CollectiblesBalanceConverter.Input(
                    status = PRICED_VAULT,
                    appCurrency = AppCurrency.Default,
                    isBalanceHidden = false,
                ),
            )
            assertThat(model.uiState.value.balance).isEqualTo(expected)
            model.onDestroy()
        }

        @Test
        fun `GIVEN model created WHEN back clicked THEN the feature is popped`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            model.onBackClick()

            // Assert
            verify(exactly = 1) { router.pop(onComplete = any()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Menu {

        @Test
        fun `GIVEN model created WHEN menu built THEN only the product items are listed`() = runTest {
            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.menu.items.map { it.id })
                .containsExactly("activity_log", "how_it_works", "get_assistance")
                .inOrder()
            model.onDestroy()
        }

        @Test
        fun `GIVEN model created WHEN menu clicked THEN menu is shown`() = runTest {
            // Arrange
            val model = createModel(testScope = this)

            // Act
            model.uiState.value.menu.onMenuClick()

            // Assert
            assertThat(model.uiState.value.menu.isShown).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN menu shown WHEN dismissed THEN menu is hidden`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.uiState.value.menu.onMenuClick()

            // Act
            model.uiState.value.menu.onDismiss()

            // Assert
            assertThat(model.uiState.value.menu.isShown).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN main screen WHEN model created THEN the story clips are preloaded`() = runTest {
            // Act
            val model = createModel(testScope = this)

            // Assert
            verify(exactly = 1) { storiesPreloader.preload() }
            model.onDestroy()
        }

        @Test
        fun `GIVEN menu shown WHEN how it works clicked THEN stories open`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.uiState.value.menu.onMenuClick()

            // Act
            model.uiState.value.menu.items.single { it.id == "how_it_works" }.onClick()

            // Assert
            verify(exactly = 1) { router.push(CollectiblesRoute.Stories, onComplete = any()) }
            assertThat(model.uiState.value.menu.isShown).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN menu shown WHEN get assistance clicked THEN the support chat opens for every purchase`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.uiState.value.menu.onMenuClick()

            // Act
            model.uiState.value.menu.items.single { it.id == "get_assistance" }.onClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { supportChatRouteFactory.create(coldWallet.walletId, failedTxId = null) }
            verify(exactly = 1) { router.push(supportChatRoute, onComplete = any()) }
            assertThat(model.uiState.value.menu.isShown).isFalse()
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AddFunds {

        @Test
        fun `GIVEN the vault is read WHEN from another wallet clicked THEN the sheet shows its token account`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this)
                val slot = FakeSlotHost(model.bottomSheetNavigation)
                statusFlow.value = PRICED_VAULT
                advanceUntilIdle()

                // Act
                model.onFromAnotherWalletClick()
                advanceUntilIdle()

                // Assert
                val expected = CollectiblesMainBottomSheetConfig.Receive(
                    config = CollectiblesReceiveConfigFactory.create(
                        vault = requireNotNull(PRICED_VAULT.balance),
                        userWalletId = coldWallet.walletId,
                        viewedWarnings = emptySet(),
                    ),
                )
                assertThat(slot.configuration).isEqualTo(expected)
                model.onDestroy()
            }

        @Test
        fun `GIVEN the receive warning was acknowledged WHEN from another wallet clicked THEN the warning is skipped`() =
            runTest {
                // Arrange
                val vault = requireNotNull(PRICED_VAULT.balance)
                coEvery { getViewedTokenReceiveWarningUseCase() } returns setOf(vault.usdcToken.name)
                val model = createModel(testScope = this)
                val slot = FakeSlotHost(model.bottomSheetNavigation)
                statusFlow.value = PRICED_VAULT
                advanceUntilIdle()

                // Act
                model.onFromAnotherWalletClick()
                advanceUntilIdle()

                // Assert
                val expected = CollectiblesMainBottomSheetConfig.Receive(
                    config = CollectiblesReceiveConfigFactory.create(
                        vault = vault,
                        userWalletId = coldWallet.walletId,
                        viewedWarnings = emptySet(),
                    ).copy(shouldShowWarning = false),
                )
                assertThat(slot.configuration).isEqualTo(expected)
                model.onDestroy()
            }

        @Test
        fun `GIVEN the vault has not been read WHEN from another wallet clicked THEN no sheet is shown`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            val slot = FakeSlotHost(model.bottomSheetNavigation)
            advanceUntilIdle()

            // Act
            model.onFromAnotherWalletClick()
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isNull()
            verify(exactly = 1) { messageSender.send(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the vault is read WHEN from tangem wallet clicked THEN the swap opens on its token`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.onFromTangemWalletClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(
                    match<SwapFeatureEntry> { it.fromCryptoCurrency == MockCollectibles.usdc },
                    onComplete = any(),
                )
            }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Region {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN the region verdict WHEN the screen opens THEN the banner follows it`(model: BannerModel) = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns model.status

            // Act
            val mainModel = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(mainModel.uiState.value.regionRestrictionDescription).isEqualTo(model.expected)
            mainModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            BannerModel(status = CollectiblesRegionStatus.Allowed, expected = null),
            BannerModel(
                status = CollectiblesRegionStatus.Restricted(countryCode = null),
                expected = resourceReference(R.string.collectibles_region_restrictions_subtitle),
            ),
            BannerModel(
                status = CollectiblesRegionStatus.Restricted(countryCode = "US"),
                expected = resourceReference(
                    R.string.collectibles_region_restrictions_description_region,
                    wrappedList(CountryNames.getDisplayName("US")),
                ),
            ),
            BannerModel(
                status = CollectiblesRegionStatus.Restricted(countryCode = "ZZ"),
                expected = resourceReference(R.string.collectibles_region_restrictions_subtitle),
            ),
            BannerModel(
                status = CollectiblesRegionStatus.Unknown(
                    lastKnown = CollectiblesRegionStatus.Restricted(countryCode = "US"),
                ),
                expected = resourceReference(
                    R.string.collectibles_region_restrictions_description_region,
                    wrappedList(CountryNames.getDisplayName("US")),
                ),
            ),
            BannerModel(
                status = CollectiblesRegionStatus.Unknown(lastKnown = CollectiblesRegionStatus.Allowed),
                expected = null,
            ),
        )

        @Test
        fun `GIVEN the region check fails WHEN the screen opens THEN no banner is shown`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns CollectiblesRegionStatus.Unknown(lastKnown = null)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.regionRestrictionDescription).isNull()
            model.onDestroy()
        }

        @Test
        fun `GIVEN a restricted region WHEN refreshed in an allowed one THEN the banner is gone`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returnsMany listOf(
                CollectiblesRegionStatus.Restricted(countryCode = null),
                CollectiblesRegionStatus.Allowed,
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onRefresh()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.regionRestrictionDescription).isNull()
            coVerify(exactly = 2) { getRegionStatusUseCase(coldWallet.walletId, skipCache = true) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a restricted region WHEN refreshed in it again THEN the banner stays`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns
                CollectiblesRegionStatus.Restricted(countryCode = "US")
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onRefresh()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.regionRestrictionDescription).isEqualTo(
                resourceReference(
                    R.string.collectibles_region_restrictions_description_region,
                    wrappedList(CountryNames.getDisplayName("US")),
                ),
            )
            coVerify(exactly = 2) { getRegionStatusUseCase(coldWallet.walletId, skipCache = true) }
            model.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideFailedRefreshLastKnown")
        fun `GIVEN a restricted region WHEN the refresh check fails THEN the banner stays`(
            lastKnown: CollectiblesRegionStatus?,
        ) = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returnsMany listOf(
                CollectiblesRegionStatus.Restricted(countryCode = "US"),
                CollectiblesRegionStatus.Unknown(lastKnown = lastKnown),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onRefresh()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.regionRestrictionDescription).isEqualTo(
                resourceReference(
                    R.string.collectibles_region_restrictions_description_region,
                    wrappedList(CountryNames.getDisplayName("US")),
                ),
            )
            model.onDestroy()
        }

        private fun provideFailedRefreshLastKnown() = listOf(
            null,
            CollectiblesRegionStatus.Restricted(countryCode = "US"),
        )

        @Test
        fun `GIVEN a restricted region WHEN add funds clicked THEN the restriction is shown instead of the sheet`() =
            runTest {
                // Arrange
                coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns CollectiblesRegionStatus.Restricted(countryCode = "US")
                val model = createModel(testScope = this)
                val slot = FakeSlotHost(model.bottomSheetNavigation)
                statusFlow.value = PRICED_VAULT
                advanceUntilIdle()

                // Act
                model.uiState.value.actions.first().onClick()
                advanceUntilIdle()

                // Assert
                assertThat(slot.configuration).isEqualTo(CollectiblesMainBottomSheetConfig.RegionRestricted(countryCode = "US"))
                model.onDestroy()
            }

        @Test
        fun `GIVEN an allowed region WHEN add funds clicked THEN the top up sheet opens`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            val slot = FakeSlotHost(model.bottomSheetNavigation)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.uiState.value.actions.first().onClick()
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isEqualTo(CollectiblesMainBottomSheetConfig.TopUp)
            model.onDestroy()
        }

        @Test
        fun `GIVEN the region check fails WHEN add funds clicked THEN the top up sheet opens`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns CollectiblesRegionStatus.Unknown(lastKnown = null)
            val model = createModel(testScope = this)
            val slot = FakeSlotHost(model.bottomSheetNavigation)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.uiState.value.actions.first().onClick()
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isEqualTo(CollectiblesMainBottomSheetConfig.TopUp)
            model.onDestroy()
        }

        @Test
        fun `GIVEN a restricted region WHEN withdrawal clicked THEN the swap still opens`() = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns CollectiblesRegionStatus.Restricted(countryCode = null)
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.uiState.value.actions.last().onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { router.push(any<SwapFeatureEntry>(), onComplete = any()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Relink {

        @Test
        fun `GIVEN the screen WHEN it is resumed twice THEN the vault is re-read each time`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onScreenResumed()
            model.onScreenResumed()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 2) {
                accountStatusFetcher(CollectiblesAccountStatusFetcher.Params(coldWallet.walletId))
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the vault answers to another phone WHEN state read THEN the relink banner is shown`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.shownRelink()?.isLoading).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN a relink is required and the balance is unpriced WHEN state read THEN the banner is shown`() =
            runTest {
                // Arrange
                every { accountRepository.getStatus(coldWallet.walletId) } returns MutableStateFlow(
                    CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL),
                )

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert — the priced status is still Loading
                assertThat(model.shownRelink()?.isLoading).isFalse()
                model.onDestroy()
            }

        @Test
        fun `GIVEN an onboarded account WHEN state read THEN there is no relink banner`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.relink).isEqualTo(CollectiblesMainUM.RelinkUM.Hidden)
            model.onDestroy()
        }

        @Test
        fun `GIVEN the relink banner WHEN relink clicked THEN this wallet is relinked`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            coEvery { createOrReactivateUseCase(coldWallet) } returns Unit.right()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { createOrReactivateUseCase(coldWallet) }
            verify(exactly = 0) { messageSender.send(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN relink succeeds WHEN the account is onboarded during it THEN the banner is hidden`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            val gate = CompletableDeferred<Unit>()
            coEvery { createOrReactivateUseCase(coldWallet) } coAnswers {
                statusFlow.value = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.ACTUAL)
                gate.await()
                Unit.right()
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.relink).isEqualTo(CollectiblesMainUM.RelinkUM.Hidden)
            model.onDestroy()
        }

        /** A card refusal is on the NFC sheet already and a cancellation is the user's choice: neither needs a word. */
        @ParameterizedTest
        @MethodSource("relinkFailures")
        fun `GIVEN relink fails WHEN relink clicked THEN only an unexplained failure is reported`(
            failure: CollectiblesAccountError,
            isReported: Boolean,
        ) = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            coEvery { createOrReactivateUseCase(coldWallet) } returns failure.left()
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = if (isReported) 1 else 0) { messageSender.send(any()) }
            assertThat(model.shownRelink()?.isLoading).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN relink in progress WHEN relink clicked again THEN it runs once and shows loading`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            val gate = CompletableDeferred<Unit>()
            coEvery { createOrReactivateUseCase(coldWallet) } coAnswers {
                gate.await()
                Unit.right()
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()

            // Assert
            assertThat(model.shownRelink()?.isLoading).isTrue()
            gate.complete(Unit)
            advanceUntilIdle()
            coVerify(exactly = 1) { createOrReactivateUseCase(coldWallet) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the wallet is gone WHEN relink clicked THEN a failure is reported`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            val model = createModel(testScope = this)
            advanceUntilIdle()
            walletsFlow.value = listOf(selectedWallet)

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { messageSender.send(any()) }
            coVerify(exactly = 0) { createOrReactivateUseCase(any()) }
            model.onDestroy()
        }

        private fun relinkFailures() = listOf(
            Arguments.of(CollectiblesAccountError.SessionKeyCreationFailed(IllegalStateException("keystore")), true),
            Arguments.of(CollectiblesAccountError.CardError(code = 1, message = "refused"), false),
            Arguments.of(CollectiblesAccountError.Cancelled, false),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class PendingPacks {

        @Test
        fun `GIVEN pending packs WHEN the screen is resumed THEN each gets a banner in the backend's order`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this)
                pendingPacksFlow.tryEmit(listOf(PAYMENT_IN_PROGRESS, READY_TO_OPEN, OPEN_FAILED, REFUNDING))

                // Act
                model.onScreenResumed()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.pendingPacks.map { it.txId })
                    .containsExactly("payment", "ready", "failed", "refunding")
                    .inOrder()
                model.onDestroy()
            }

        @Test
        fun `GIVEN the screen is resumed WHEN it is paused THEN the pending packs are no longer polled`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.onScreenResumed()
            advanceUntilIdle()

            // Act
            model.onScreenPaused()
            advanceUntilIdle()

            // Assert
            assertThat(pendingPacksFlow.subscriptionCount.value).isEqualTo(0)
            model.onDestroy()
        }

        @Test
        fun `GIVEN the screen is resumed WHEN refreshed THEN the pending packs are read again`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            model.onScreenResumed()
            advanceUntilIdle()

            // Act
            model.onRefresh()
            advanceUntilIdle()

            // Assert
            verify(exactly = 2) { getPendingPacksUseCase(coldWallet.walletId) }
            assertThat(pendingPacksFlow.subscriptionCount.value).isEqualTo(1)
            model.onDestroy()
        }

        @Test
        fun `GIVEN a paid pack is unopened WHEN a pack is clicked THEN the unopened sheet offers that pack`() =
            runTest {
                // Arrange
                val model = createResumedModel(packs = listOf(PAYMENT_IN_PROGRESS, READY_TO_OPEN))
                val slot = FakeSlotHost(model.bottomSheetNavigation)

                // Act
                model.onPackClick(externalId = "other_machine")
                advanceUntilIdle()

                // Assert
                assertThat(slot.configuration).isEqualTo(
                    CollectiblesMainBottomSheetConfig.PackUnopened(
                        txId = "ready",
                        machineId = "pokemon_50",
                        isTurboModeEnabled = true,
                    ),
                )
                verify(exactly = 0) { router.push(any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a payment is in progress WHEN a pack is clicked THEN the payment sheet is shown`() = runTest {
            // Arrange
            val model = createResumedModel(packs = listOf(PAYMENT_IN_PROGRESS))
            val slot = FakeSlotHost(model.bottomSheetNavigation)

            // Act
            model.onPackClick(externalId = "pokemon_50")
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isEqualTo(CollectiblesMainBottomSheetConfig.PaymentInProgress)
            verify(exactly = 0) { router.push(any()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN only failed and refunded packs WHEN a pack is clicked THEN its details open`() = runTest {
            // Arrange
            val model = createResumedModel(packs = listOf(OPEN_FAILED, REFUNDING))
            val slot = FakeSlotHost(model.bottomSheetNavigation)

            // Act
            model.onPackClick(externalId = "pokemon_50")
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isNull()
            verify(exactly = 1) { router.push(CollectiblesRoute.MachineDetails(externalId = "pokemon_50")) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the unopened sheet WHEN open pack clicked THEN the confirm order reopens that pack`() = runTest {
            // Arrange
            val model = createResumedModel(packs = listOf(READY_TO_OPEN))
            val slot = FakeSlotHost(model.bottomSheetNavigation)
            model.onPackClick(externalId = "other_machine")
            val sheet = slot.configuration as CollectiblesMainBottomSheetConfig.PackUnopened

            // Act
            model.onOpenUnopenedPack(sheet)
            advanceUntilIdle()

            // Assert
            assertThat(slot.configuration).isNull()
            verify(exactly = 1) { router.push(REOPEN_ROUTE) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a pack to open banner WHEN its button clicked THEN the confirm order reopens that pack`() =
            runTest {
                // Arrange
                val model = createResumedModel(packs = listOf(READY_TO_OPEN))

                // Act
                requireNotNull(model.uiState.value.pendingPacks.single().button).onClick()

                // Assert
                verify(exactly = 1) { router.push(REOPEN_ROUTE) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a failed pack banner WHEN get assistance clicked THEN the support chat opens for that pack`() =
            runTest {
                // Arrange
                val model = createResumedModel(packs = listOf(OPEN_FAILED))

                // Act
                requireNotNull(model.uiState.value.pendingPacks.single().button).onClick()
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) { supportChatRouteFactory.create(coldWallet.walletId, failedTxId = "failed") }
                verify(exactly = 1) { router.push(supportChatRoute, onComplete = any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a failed pack banner WHEN get assistance clicked THEN it is reported as a failed open pack`() =
            runTest {
                // Arrange
                val model = createResumedModel(packs = listOf(OPEN_FAILED))

                // Act
                requireNotNull(model.uiState.value.pendingPacks.single().button).onClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                            source = CollectiblesAnalyticsEvent.SupportSource.FailedOpenPack,
                            type = CollectiblesAnalyticsEvent.ActivityType.PurchasePack,
                        ),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a failed pack banner WHEN it is closed THEN the pack is dismissed`() = runTest {
            // Arrange
            val model = createResumedModel(packs = listOf(OPEN_FAILED))

            // Act
            requireNotNull(model.uiState.value.pendingPacks.single().onCloseClick).invoke()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { dismissPendingPackUseCase("failed") }
            model.onDestroy()
        }

        private fun TestScope.createResumedModel(packs: List<CollectiblePendingPack>): CollectiblesMainModel {
            val model = createModel(testScope = this)
            pendingPacksFlow.tryEmit(packs)
            model.onScreenResumed()
            advanceUntilIdle()
            return model
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Analytics {

        @Test
        fun `GIVEN main created under stories WHEN it is first shown THEN account screen opened is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            advanceUntilIdle()
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.AccountScreenOpened })
            }

            // Act
            model.onScreenShown()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.AccountScreenOpened(CollectiblesEntrySource.Shtorka),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a restricted region WHEN the screen opens and refreshes THEN region restrictions is sent once`() =
            runTest {
                // Arrange
                coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns
                    CollectiblesRegionStatus.Restricted(countryCode = "US")
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Act
                model.onRefresh()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                            countryCode = "US",
                            source = RegionRestrictionSource.Main,
                        ),
                    )
                }
                model.onDestroy()
            }

        @ParameterizedTest
        @MethodSource("provideFailedRefreshLastKnown")
        fun `GIVEN a restricted region WHEN one refresh fails THEN region restrictions is not sent again`(
            lastKnown: CollectiblesRegionStatus?,
        ) = runTest {
            // Arrange
            coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returnsMany listOf(
                CollectiblesRegionStatus.Restricted(countryCode = "US"),
                CollectiblesRegionStatus.Unknown(lastKnown = lastKnown),
                CollectiblesRegionStatus.Restricted(countryCode = "US"),
            )
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.onRefresh()
            advanceUntilIdle()
            model.onRefresh()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                        countryCode = "US",
                        source = RegionRestrictionSource.Main,
                    ),
                )
            }
            coVerify(exactly = 3) { getRegionStatusUseCase(coldWallet.walletId, skipCache = true) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the check fails after a restriction WHEN the screen opens THEN region restrictions is sent once`() =
            runTest {
                // Arrange
                coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns CollectiblesRegionStatus.Unknown(
                    lastKnown = CollectiblesRegionStatus.Restricted(countryCode = "US"),
                )

                // Act
                val model = createModel(testScope = this)
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                            countryCode = "US",
                            source = RegionRestrictionSource.Main,
                        ),
                    )
                }
                model.onDestroy()
            }

        private fun provideFailedRefreshLastKnown() = listOf(
            null,
            CollectiblesRegionStatus.Restricted(countryCode = "US"),
        )

        @Test
        fun `GIVEN an allowed region WHEN the screen opens THEN region restrictions is not sent`() = runTest {
            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.RegionRestrictionsShown })
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN pending packs WHEN their banners are shown THEN no notice is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            pendingPacksFlow.tryEmit(listOf(PAYMENT_IN_PROGRESS, READY_TO_OPEN, OPEN_FAILED, REFUNDING))

            // Act
            model.onScreenResumed()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it !is CollectiblesAnalyticsEvent.AccountScreenOpened })
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a pack ready to open WHEN a pack is clicked THEN pack unopened is sent from the account screen`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            pendingPacksFlow.tryEmit(listOf(READY_TO_OPEN))
            model.onScreenResumed()
            advanceUntilIdle()

            // Act
            model.onPackClick(externalId = "other_machine")

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.PackUnopenedShown(PackUnopenedSource.AccountScreen))
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN only a payment in progress WHEN a pack is clicked THEN only payment in progress is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            pendingPacksFlow.tryEmit(listOf(PAYMENT_IN_PROGRESS))
            model.onScreenResumed()
            advanceUntilIdle()

            // Act
            model.onPackClick(externalId = "pokemon_50")

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.PaymentInProgressShown()) }
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.PackUnopenedShown })
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN a restricted region WHEN add funds clicked THEN region restrictions shown is sent from funding`() =
            runTest {
                // Arrange
                coEvery { getRegionStatusUseCase(coldWallet.walletId, any()) } returns
                    CollectiblesRegionStatus.Restricted(countryCode = "US")
                val model = createModel(testScope = this)
                statusFlow.value = PRICED_VAULT
                advanceUntilIdle()

                // Act
                model.uiState.value.actions.first().onClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(
                        CollectiblesAnalyticsEvent.RegionRestrictionsShown(
                            countryCode = "US",
                            source = RegionRestrictionSource.Funding,
                        ),
                    )
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN an allowed region WHEN add funds clicked THEN no region restrictions event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.uiState.value.actions.first().onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(match { it is CollectiblesAnalyticsEvent.RegionRestrictionsShown })
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the top up sheet WHEN from tangem wallet clicked THEN add funds is sent with wallet`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.onFromTangemWalletClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.AddFundsClicked(ReceiveMethod.Wallet))
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN the top up sheet WHEN from another wallet clicked THEN add funds is sent with external wallet`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this)
                statusFlow.value = PRICED_VAULT
                advanceUntilIdle()

                // Act
                model.onFromAnotherWalletClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) {
                    analyticsEventHandler.send(CollectiblesAnalyticsEvent.AddFundsClicked(ReceiveMethod.ExternalWallet))
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN a read vault WHEN withdrawal clicked THEN withdrawal clicked is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this)
            statusFlow.value = PRICED_VAULT
            advanceUntilIdle()

            // Act
            model.uiState.value.actions.last().onClick()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.WithdrawalClicked()) }
            model.onDestroy()
        }

        @Test
        fun `GIVEN relink in progress WHEN relink clicked again THEN relink clicked is sent once`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            val gate = CompletableDeferred<Unit>()
            coEvery { createOrReactivateUseCase(coldWallet) } coAnswers {
                gate.await()
                Unit.right()
            }
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()
            model.shownRelink()?.onRelinkClick?.invoke()
            gate.complete(Unit)
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.RelinkAccountClicked()) }
            model.onDestroy()
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN relink fails WHEN relink clicked THEN only an unexplained failure is reported`(
            model: RelinkFailureModel,
        ) = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            coEvery { createOrReactivateUseCase(coldWallet) } returns model.failure.left()
            val mainModel = createModel(testScope = this)
            advanceUntilIdle()

            // Act
            mainModel.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = if (model.isReported) 1 else 0) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Relink))
            }
            mainModel.onDestroy()
        }

        @Test
        fun `GIVEN the wallet is gone WHEN relink clicked THEN the relink failure is sent`() = runTest {
            // Arrange
            statusFlow.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
            val model = createModel(testScope = this)
            advanceUntilIdle()
            walletsFlow.value = listOf(selectedWallet)

            // Act
            model.shownRelink()?.onRelinkClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(CollectiblesAnalyticsEvent.SomethingWentWrong(ErrorSource.Relink))
            }
            model.onDestroy()
        }

        private fun provideTestModels() = listOf(
            RelinkFailureModel(
                failure = CollectiblesAccountError.SessionKeyCreationFailed(IllegalStateException("keystore")),
                isReported = true,
            ),
            RelinkFailureModel(
                failure = CollectiblesAccountError.Vault(GachaVaultError.WalletUnavailable),
                isReported = true,
            ),
            RelinkFailureModel(
                failure = CollectiblesAccountError.CardError(code = 1, message = "refused"),
                isReported = false,
            ),
            RelinkFailureModel(failure = CollectiblesAccountError.Cancelled, isReported = false),
        )
    }

    private fun CollectiblesMainModel.shownRelink() = uiState.value.relink as? CollectiblesMainUM.RelinkUM.Shown

    private fun createModel(testScope: TestScope): CollectiblesMainModel {
        return CollectiblesMainModel(
            analyticsEventHandler = analyticsEventHandler,
            paramsContainer = MutableParamsContainer(
                CollectiblesMainComponent.Params(userWalletId = coldWallet.walletId, entrySource = CollectiblesEntrySource.Shtorka),
            ),
            router = router,
            messageSender = messageSender,
            userWalletsListRepository = userWalletsListRepository,
            createOrReactivateCollectiblesAccountUseCase = createOrReactivateUseCase,
            collectiblesAccountStatusSupplier = accountStatusSupplier,
            collectiblesAccountRepository = accountRepository,
            collectiblesAccountStatusFetcher = accountStatusFetcher,
            getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            getCollectiblePendingPacksUseCase = getPendingPacksUseCase,
            dismissCollectiblePendingPackUseCase = dismissPendingPackUseCase,
            getRegionStatusUseCase = getRegionStatusUseCase,
            supportChatRouteFactory = supportChatRouteFactory,
            storiesPreloader = storiesPreloader,
            getViewedTokenReceiveWarningUseCase = getViewedTokenReceiveWarningUseCase,
            dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        )
    }

    /**
     * Minimal stand-in for `childSlot`: tracks the active configuration and invokes each navigation
     * event's completion callback, which `DefaultSlotNavigation` leaves to its host.
     */
    private class FakeSlotHost<C : Any>(navigation: SlotNavigation<C>) {

        var configuration: C? = null
            private set

        init {
            navigation.subscribe { event ->
                val oldConfiguration = configuration
                configuration = event.transformer(oldConfiguration)
                event.onComplete(configuration, oldConfiguration)
            }
        }
    }

    private companion object {

        val PAYMENT_IN_PROGRESS = CollectiblePendingPack.PaymentInProgress(txId = "payment")
        val READY_TO_OPEN = CollectiblePendingPack.ReadyToOpen(
            txId = "ready",
            machineId = "pokemon_50",
            isTurboModeEnabled = true,
        )
        val OPEN_FAILED = CollectiblePendingPack.OpenFailed(txId = "failed")
        val REFUNDING = CollectiblePendingPack.Refunding(txId = "refunding")

        val REOPEN_ROUTE = CollectiblesRoute.ConfirmOrder(
            machineId = "pokemon_50",
            isTurboEnabled = true,
            reopenTxId = "ready",
        )

        val PRICED_VAULT = CollectiblesAccountStatusValue.Onboarded(
            source = StatusSource.ACTUAL,
            vaultBalance = MockCollectibles.vaultBalance(amount = BigDecimal("25.5"), fiatRate = BigDecimal.ONE),
        )
    }

    data class BannerModel(val status: CollectiblesRegionStatus, val expected: TextReference?)

    data class RelinkFailureModel(val failure: CollectiblesAccountError, val isReported: Boolean)
}