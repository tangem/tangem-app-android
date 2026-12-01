package com.tangem.tests.allServices

import androidx.test.InstrumentationRegistry.getTargetContext
import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.constants.TestConstants.TANGEM_PAY_ELIGIBILITY_SCENARIO
import com.tangem.common.constants.TestConstants.TANGEM_PAY_KYC_STATUS_SCENARIO
import com.tangem.common.constants.TestConstants.WAIT_UNTIL_TIMEOUT_LONG
import com.tangem.common.extensions.bringAppToForeground
import com.tangem.common.extensions.clickWhenEnabled
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.extensions.collapseAppByHomeButton
import com.tangem.common.extensions.getQuantityString
import com.tangem.common.utils.assertUrlOpenedStartingWith
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.common.utils.stubExternalUrlOpening
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.res.R
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.settings.repositories.SettingsRepository
import com.tangem.scenarios.addNewCardWalletWithoutSync
import com.tangem.scenarios.clickGetCardOnTangemPayOnboarding
import com.tangem.scenarios.clickWalletOnWelcomeScreen
import com.tangem.scenarios.lockWalletsByAutoLockTimer
import com.tangem.scenarios.openAllServicesScreen
import com.tangem.scenarios.openMainScreen
import com.tangem.scenarios.openMainScreenWithExistingHotWallet
import com.tangem.scenarios.synchronizeAddresses
import com.tangem.screens.accounts.onAccountInfoEditorScreen
import com.tangem.screens.accounts.onCryptoAccountIntroScreen
import com.tangem.screens.accounts.onJointAccountCompositionScreen
import com.tangem.screens.accounts.onJointAccountConfigScreen
import com.tangem.screens.accounts.onJointAccountDisplayNameScreen
import com.tangem.screens.accounts.onJointAccountMembersScreen
import com.tangem.screens.accounts.onJointAccountPromoScreen
import com.tangem.screens.allservices.onAllServicesScreen
import com.tangem.screens.earn.onEarnTypeScreen
import com.tangem.screens.onAccountLimitDialog
import com.tangem.screens.onAddWalletBottomSheet
import com.tangem.screens.onMainScreen
import com.tangem.screens.onMainScreenTopBar
import com.tangem.screens.onManageTokensScreen
import com.tangem.screens.onPortfolioSelectorSheet
import com.tangem.screens.onWelcomeScreen
import com.tangem.screens.tangempay.onTangemPayMainScreen
import com.tangem.screens.tangempay.onTangemPayOnboardingScreen
import com.tangem.screens.tangempay.onTangemPayResidencyScreen
import com.tangem.tap.domain.sdk.mocks.content.NoteMockContent
import com.tangem.tap.domain.sdk.mocks.content.Wallet2WithDerivationsMockContent
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Ignore
import org.junit.Test
import javax.inject.Inject

@HiltAndroidTest
class AllServicesTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf(
        FeatureToggles.TWI_1720_ALL_SERVICES_ENABLED.rawName to true,
        FeatureToggles.TWI_1611_JOINT_ACCOUNT_ENABLED.rawName to true,
    )

    @Inject
    lateinit var userWalletsListRepository: UserWalletsListRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val userTokensScenario = "user_tokens_api"
    private val packageName = getTargetContext().packageName

    @Ignore("[REDACTED_JIRA]")
    @Test
    @AllureId("13994")
    @DisplayName("All services: Add Crypto account")
    fun createCryptoAccountTest() {
        val accountName = "Account 2"
        val accountReadyState = "AccountReadyToCreateEmpty"

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(userTokensScenario, accountReadyState)
            },
        ).run {
            step("Open 'Main' screen") {
                openMainScreen()
            }
            step("Synchronize addresses") {
                synchronizeAddresses()
            }
            step("Click on 'All services' button") {
                onMainScreenTopBar { allServicesButton.clickWithAssertion() }
            }
            step("Assert 'All services' screen is displayed") {
                flakySafely { onAllServicesScreen { screenContainer.assertIsDisplayed() } }
            }
            step("Click on 'Crypto account' entry") {
                onAllServicesScreen { cryptoAccountEntry.clickWithAssertion() }
            }
            step("Click on 'Continue' button") {
                flakySafely { onCryptoAccountIntroScreen { continueButton.clickWithAssertion() } }
            }
            step("Assert 'Create account' screen is displayed") {
                flakySafely { onAccountInfoEditorScreen { screenContainer.assertIsDisplayed() } }
            }
            step("Enter account name '$accountName'") {
                onAccountInfoEditorScreen {
                    accountNameField.performClick()
                    accountNameField.performTextInput(accountName)
                }
            }
            step("Click on 'Create account' button") {
                onAccountInfoEditorScreen { saveAccountButton.clickWhenEnabled() }
            }
            step("Assert 'Manage tokens' screen is displayed") {
                flakySafely { onManageTokensScreen { topAppBarTitle.assertIsDisplayed() } }
            }
            step("Close 'Manage tokens' screen") {
                onManageTokensScreen { topAppBarBackButton.clickWithAssertion() }
            }
            step("Assert account '$accountName' is displayed on 'Main' screen") {
                flakySafely { onMainScreen { findAccountSectionByName(accountName).assertIsDisplayed() } }
            }
        }
    }

    @Test
    @AllureId("13995")
    @DisplayName("All Services: Add Joint account")
    fun createJointAccountTest() {
        val jointAccountName = "Wallet 2 Joint"
        val creatorName = "Autotest"
        val membersCount = 2
        val membersCountText = getQuantityString(R.plurals.joint_account_members_count, membersCount, membersCount)
        val jointAccountReadyState = "JointAccountReadyToCreate"

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(userTokensScenario, jointAccountReadyState)
            },
        ).run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Click on 'Joint account' entry") {
                onAllServicesScreen { jointAccountEntry.clickWithAssertion() }
            }
            step("Click on 'Continue' button on the joint account promo screen") {
                flakySafely { onJointAccountPromoScreen { continueButton.assertIsDisplayed() } }
                onJointAccountPromoScreen { continueButton.performClick() }
            }
            step("Enter joint account name '$jointAccountName'") {
                flakySafely { onJointAccountConfigScreen { nameField.assertIsDisplayed() } }
                onJointAccountConfigScreen {
                    nameField.performClick()
                    nameField.performTextReplacement(jointAccountName)
                }
            }
            step("Click on 'Continue' button on the joint account config screen") {
                onJointAccountConfigScreen { continueButton.performClick() }
            }
            step("Click on 'Continue' button on the members screen") {
                flakySafely { onJointAccountCompositionScreen { continueButton.assertIsDisplayed() } }
                onJointAccountCompositionScreen { continueButton.performClick() }
            }
            step("Enter display name '$creatorName'") {
                flakySafely { onJointAccountDisplayNameScreen { nameField.assertIsDisplayed() } }
                onJointAccountDisplayNameScreen {
                    nameField.performClick()
                    nameField.performTextInput(creatorName)
                }
            }
            step("Click on 'Create account' button") {
                onJointAccountDisplayNameScreen { createAccountButton.performClick() }
            }
            step("Assert 'Invite members' screen is displayed") {
                flakySafely { onJointAccountMembersScreen { closeButton.assertIsDisplayed() } }
            }
            step("Click on 'Close' button on the 'Invite members' screen") {
                onJointAccountMembersScreen { closeButton.performClick() }
            }
            step("Assert joint account '$jointAccountName' with '$membersCountText' is displayed on 'Main' screen") {
                flakySafely {
                    onMainScreen {
                        findAccountSectionByNameAndDescription(jointAccountName, membersCountText).assertIsDisplayed()
                    }
                }
            }
        }
    }

    @Test
    @AllureId("13996")
    @DisplayName("All Services: Account creation limit is reached")
    fun cryptoAccountLimitReachedPopupTest() {
        val cryptoLimitState = "CryptoAccountLimitReached"

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(userTokensScenario, cryptoLimitState)
            },
        ).run {
            step("Open 'Main' screen") {
                openMainScreen()
            }
            openAllServicesScreen()
            step("Click on 'Crypto account' entry") {
                onAllServicesScreen { cryptoAccountEntry.clickWithAssertion() }
            }
            step("Assert 'Crypto account' intro screen is displayed") {
                flakySafely { onCryptoAccountIntroScreen { continueButton.assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") {
                onCryptoAccountIntroScreen { continueButton.clickWithAssertion() }
            }
            step("Assert account limit popup is displayed") {
                flakySafely { onAccountLimitDialog { message.assertIsDisplayed() } }
            }
        }
    }

    @Test
    @AllureId("13997")
    @DisplayName("All Services: 'Full' label is displayed when accounts limit is reached")
    fun fullLabelOnWalletsAtAccountLimitTest() {
        val firstWalletName = "Wallet"
        val secondWalletName = "Wallet 2"
        val fullBadge = getResourceString(R.string.account_add_limit_badge)
        val cryptoLimitState = "CryptoAccountLimitReached"

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(userTokensScenario, cryptoLimitState)
            },
        ).run {
            step("Open 'Main' screen") {
                openMainScreen()
            }
            step("Add second wallet '$secondWalletName'") {
                addNewCardWalletWithoutSync(Wallet2WithDerivationsMockContent)
            }
            openAllServicesScreen()
            step("Click on 'Crypto account' entry") {
                onAllServicesScreen { cryptoAccountEntry.clickWithAssertion() }
            }
            step("Assert 'Crypto account' intro screen is displayed") {
                flakySafely { onCryptoAccountIntroScreen { continueButton.assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") {
                onCryptoAccountIntroScreen { continueButton.clickWithAssertion() }
            }
            step("Assert wallet '$firstWalletName' is marked '$fullBadge'") {
                flakySafely {
                    onPortfolioSelectorSheet { walletItemWithBadge(firstWalletName, fullBadge).assertIsDisplayed() }
                }
            }
            step("Assert wallet '$secondWalletName' is marked '$fullBadge'") {
                flakySafely {
                    onPortfolioSelectorSheet { walletItemWithBadge(secondWalletName, fullBadge).assertIsDisplayed() }
                }
            }
        }
    }

    @Test
    @AllureId("14022")
    @DisplayName("All Services: 'Account' block isn't available for single-currency wallets")
    fun accountBlockHiddenForSingleCurrencyWalletTest() {
        setupAllServicesHooks().run {
            step("Open 'Main' screen with a single-currency wallet") {
                openMainScreen(mockContent = NoteMockContent)
            }
            step("Click on 'All services' button") {
                flakySafely { onMainScreenTopBar { allServicesButton.clickWithAssertion() } }
            }
            step("Assert 'All services' screen is displayed") {
                flakySafely {
                    onAllServicesScreen {
                        screenContainer.assertIsDisplayed()
                        paymentCardEntry.assertIsDisplayed()
                    }
                }
            }
            step("Assert 'Account' block title is not displayed") {
                onAllServicesScreen { accountSectionTitle.assertDoesNotExist() }
            }
            step("Assert 'Crypto account' entry is not displayed") {
                onAllServicesScreen { cryptoAccountEntry.assertDoesNotExist() }
            }
            step("Assert 'Joint account' entry is not displayed") {
                onAllServicesScreen { jointAccountEntry.assertDoesNotExist() }
            }
        }
    }

    @Test
    @AllureId("14759")
    @DisplayName("All Services: 'Locked' label is displayed for locked wallet")
    fun lockedLabelOnLockedWalletTest() {
        val lockedWalletName = "Wallet"
        val cardWalletName = "Wallet 2"
        val accessCode = "246813"
        val lockedBadge = getResourceString(R.string.common_locked)

        setupAllServicesHooks().run {
            step("Open 'Main' screen with existing hot wallet protected by access code") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12, accessCode = accessCode)
            }
            step("Add card wallet '$cardWalletName'") {
                addNewCardWalletWithoutSync(Wallet2WithDerivationsMockContent)
            }
            step("Lock all wallets as the auto-lock timer does") {
                lockWalletsByAutoLockTimer(userWalletsListRepository, settingsRepository)
            }
            step("Collapse the app by 'Home' button") { collapseAppByHomeButton() }
            step("Bring the app to the foreground") { bringAppToForeground(packageName) }
            step("Assert 'Welcome back' screen is displayed") {
                flakySafely { onWelcomeScreen { title.assertIsDisplayed() } }
            }
            step("Click on wallet '$cardWalletName' and scan its card") {
                clickWalletOnWelcomeScreen(cardWalletName)
            }
            step("Assert 'Main' screen is displayed") {
                flakySafely { onMainScreenTopBar { moreButton.assertIsDisplayed() } }
            }
            openAllServicesScreen()
            step("Click on 'Crypto account' entry") {
                onAllServicesScreen { cryptoAccountEntry.clickWithAssertion() }
            }
            step("Assert 'Crypto account' intro screen is displayed") {
                flakySafely { onCryptoAccountIntroScreen { continueButton.assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") {
                onCryptoAccountIntroScreen { continueButton.clickWithAssertion() }
            }
            step("Assert wallet '$lockedWalletName' is marked '$lockedBadge'") {
                flakySafely {
                    onPortfolioSelectorSheet { walletItemWithBadge(lockedWalletName, lockedBadge).assertIsDisplayed() }
                }
            }
            step("Assert wallet '$lockedWalletName' is not clickable") {
                onPortfolioSelectorSheet { walletItemWithBadge(lockedWalletName, lockedBadge).assertIsNotEnabled() }
            }
        }
    }

    @Ignore("[REDACTED_JIRA]")
    @Test
    @AllureId("14760")
    @DisplayName("All Services: KYC flow opens for wallet without Payment account")
    fun kycFlowOpensForWalletWithoutPaymentAccountTest() {
        val eligibilityStartedState = "Started"
        val kycRequiredState = "Required"

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityStartedState)
                setWireMockScenarioState(TANGEM_PAY_KYC_STATUS_SCENARIO, kycRequiredState)
            },
        ).run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Click on 'Payments' entry") {
                onAllServicesScreen { paymentCardEntry.clickWithAssertion() }
            }
            step("Assert Tangem Pay onboarding screen is displayed") {
                flakySafely { onTangemPayOnboardingScreen { title.assertIsDisplayed() } }
            }
            step("Click on 'Get started' button") {
                clickGetCardOnTangemPayOnboarding()
            }
            step("Assert 'Country of residence' screen is displayed") {
                flakySafely(WAIT_UNTIL_TIMEOUT_LONG) { onTangemPayResidencyScreen { countryTitle.assertIsDisplayed() } }
            }
        }
    }

    @Ignore("[REDACTED_JIRA], [REDACTED_JIRA]")
    @Test
    @AllureId("14761")
    @DisplayName("All Services: Main screen opens for wallet with active Payment account")
    fun mainScreenOpensForWalletWithActivePaymentAccountTest() {
        val eligibilityPaeraCustomerState = "PaeraCustomer"

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, eligibilityPaeraCustomerState)
            },
        ).run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Click on 'Payments' entry") {
                onAllServicesScreen { paymentCardEntry.clickWithAssertion() }
            }
            step("Assert Tangem Pay onboarding screen is displayed") {
                flakySafely { onTangemPayOnboardingScreen { title.assertIsDisplayed() } }
            }
            step("Click on 'Get started' button") {
                clickGetCardOnTangemPayOnboarding()
            }
            step("Assert 'Main' screen is displayed") {
                flakySafely { onMainScreenTopBar { allServicesButton.assertIsDisplayed() } }
            }
            step("Assert Tangem Pay tile is displayed on 'Main' screen") {
                flakySafely { onTangemPayMainScreen { mainScreenTile.assertIsDisplayed() } }
            }
        }
    }

    @Test
    @AllureId("15063")
    @DisplayName("All Services: 'Added' label is displayed on Choose wallet modal")
    fun addedLabelOnWalletWithPaymentAccountTest() {
        val payWalletName = "Wallet"
        val cardWalletName = "Wallet 2"
        val hotWalletCustomerOnlyState = "HotWalletCustomerOnly"
        val addedBadge = getResourceString(R.string.common_added)

        setupAllServicesHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(TANGEM_PAY_ELIGIBILITY_SCENARIO, hotWalletCustomerOnlyState)
            },
        ).run {
            step("Open 'Main' screen with existing hot wallet '$payWalletName' with Payment account") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            step("Add card wallet '$cardWalletName'") {
                addNewCardWalletWithoutSync(Wallet2WithDerivationsMockContent)
            }
            openAllServicesScreen()
            step("Click on 'Payments' entry") {
                onAllServicesScreen { paymentCardEntry.clickWithAssertion() }
            }
            step("Assert Tangem Pay onboarding screen is displayed") {
                flakySafely { onTangemPayOnboardingScreen { title.assertIsDisplayed() } }
            }
            step("Click on 'Get started' button") {
                clickGetCardOnTangemPayOnboarding()
            }
            step("Assert wallet '$payWalletName' is marked '$addedBadge' on 'Choose wallet' sheet") {
                flakySafely {
                    onPortfolioSelectorSheet { walletItemWithBadge(payWalletName, addedBadge).assertIsDisplayed() }
                }
            }
        }
    }

    @Test
    @AllureId("14798")
    @DisplayName("All Services: Navigation to Staking screen")
    fun stakingScreenOpensFromAllServicesTest() {
        val screenTitle = getResourceString(R.string.common_staking)

        setupAllServicesHooks().run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Click on 'Staking' entry") {
                onAllServicesScreen { stakingEntry.clickWithAssertion() }
            }
            step("Assert 'Staking' onboarding screen is displayed") {
                flakySafely { onEarnTypeScreen { stakingIntroSubtitle.assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") {
                onEarnTypeScreen { continueButton.clickWithAssertion() }
            }
            step("Assert 'Staking' screen is displayed") {
                flakySafely {
                    onEarnTypeScreen {
                        title(screenTitle).assertIsDisplayed()
                        earnAssetsHeader.assertIsDisplayed()
                    }
                }
            }
        }
    }

    @Test
    @AllureId("14799")
    @DisplayName("All Services: Navigation to Yield mode screen")
    fun yieldModeScreenOpensFromAllServicesTest() {
        val screenTitle = getResourceString(R.string.common_yield_mode)

        setupAllServicesHooks().run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Click on 'Yield Mode' entry") {
                onAllServicesScreen { yieldModeEntry.clickWithAssertion() }
            }
            step("Assert 'Yield Mode' onboarding screen is displayed") {
                flakySafely { onEarnTypeScreen { yieldModeIntroSubtitle.assertIsDisplayed() } }
            }
            step("Click on 'Continue' button") {
                onEarnTypeScreen { continueButton.clickWithAssertion() }
            }
            step("Assert 'Yield Mode' screen is displayed") {
                flakySafely {
                    onEarnTypeScreen {
                        title(screenTitle).assertIsDisplayed()
                        earnAssetsHeader.assertIsDisplayed()
                    }
                }
            }
        }
    }

    @Test
    @AllureId("14800")
    @DisplayName("All Services: Add wallet modal opens")
    fun addWalletOpensWalletOptionsSheetTest() {
        setupAllServicesHooks().run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Click on 'Add wallet' button") {
                onAllServicesScreen { addWalletButton.clickWithAssertion() }
            }
            step("Assert 'Tangem card or ring' option is displayed and clickable") {
                flakySafely {
                    onAddWalletBottomSheet {
                        cardOrRingRow.assertIsDisplayed()
                        cardOrRingRow.assertHasClickAction()
                    }
                }
            }
            step("Assert 'Seed phrase' option is displayed and clickable") {
                onAddWalletBottomSheet {
                    seedPhraseRow.assertIsDisplayed()
                    seedPhraseRow.assertHasClickAction()
                }
            }
            step("Assert 'Import wallet' option is displayed and clickable") {
                onAddWalletBottomSheet {
                    importWalletRow.assertIsDisplayed()
                    importWalletRow.assertHasClickAction()
                }
            }
        }
    }

    @Test
    @AllureId("14976")
    @DisplayName("All Services: Navigation to Buy Tangem web page")
    fun buyTangemOpensShopTest() {
        val shopUrlPrefix = "https://buy.tangem.com/"

        setupAllServicesHooks().run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            openAllServicesScreen()
            step("Stub external URL opening") {
                stubExternalUrlOpening()
            }
            step("Click on 'Buy Tangem' button") {
                onAllServicesScreen { buyTangemButton.clickWithAssertion() }
            }
            step("Assert URL starting with '$shopUrlPrefix' is opened") {
                flakySafely { assertUrlOpenedStartingWith(shopUrlPrefix) }
            }
        }
    }

    private fun setupAllServicesHooks(additionalBeforeSection: () -> Unit = {}) = setupHooks(
        additionalBeforeAppLaunchSection = {
            System.setProperty(ALL_SERVICES_AB_TEST_PROPERTY, ALL_SERVICES_AB_TEST_TREATMENT)
        },
        additionalBeforeSection = additionalBeforeSection,
        additionalAfterSection = { System.clearProperty(ALL_SERVICES_AB_TEST_PROPERTY) },
    )

    private companion object {
        const val ALL_SERVICES_AB_TEST_PROPERTY = "uitest.abtests.twi_1720_all_services"
        const val ALL_SERVICES_AB_TEST_TREATMENT = "treatment"
    }
}