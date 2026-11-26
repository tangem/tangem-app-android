package com.tangem.tests.allServices

import com.tangem.common.BaseTestCase
import com.tangem.common.constants.TestConstants.SVS_SEED_PHRASE_12
import com.tangem.common.extensions.clickWhenEnabled
import com.tangem.common.extensions.clickWithAssertion
import com.tangem.common.extensions.getQuantityString
import com.tangem.common.utils.setWireMockScenarioState
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.res.R
import com.tangem.scenarios.addNewCardWalletWithoutSync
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
import com.tangem.screens.onAccountLimitDialog
import com.tangem.screens.onMainScreen
import com.tangem.screens.onMainScreenTopBar
import com.tangem.screens.onManageTokensScreen
import com.tangem.screens.onPortfolioSelectorSheet
import com.tangem.tap.domain.sdk.mocks.content.NoteMockContent
import com.tangem.tap.domain.sdk.mocks.content.Wallet2WithDerivationsMockContent
import dagger.hilt.android.testing.HiltAndroidTest
import io.github.kakaocup.kakao.common.utilities.getResourceString
import io.qameta.allure.kotlin.AllureId
import io.qameta.allure.kotlin.junit4.DisplayName
import org.junit.Ignore
import org.junit.Test

@HiltAndroidTest
class AllServicesTest : BaseTestCase() {

    override val featureToggleOverrides = mapOf(
        FeatureToggles.TWI_1720_ALL_SERVICES_ENABLED.rawName to true,
        FeatureToggles.TWI_1611_JOINT_ACCOUNT_ENABLED.rawName to true,
    )

    private val userTokensScenario = "user_tokens_api"

    @Ignore("[REDACTED_JIRA]")
    @Test
    @AllureId("13994")
    @DisplayName("All services: Add Crypto account")
    fun createCryptoAccountTest() {
        val accountName = "Account 2"
        val accountReadyState = "AccountReadyToCreateEmpty"

        setupHooks(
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

        setupHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(userTokensScenario, jointAccountReadyState)
            },
        ).run {
            step("Open 'Main' screen with existing hot wallet") {
                openMainScreenWithExistingHotWallet(SVS_SEED_PHRASE_12)
            }
            step("Click on 'All services' button") {
                flakySafely { onMainScreenTopBar { allServicesButton.clickWithAssertion() } }
            }
            step("Assert 'All services' screen is displayed") {
                flakySafely { onAllServicesScreen { screenContainer.assertIsDisplayed() } }
            }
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

        setupHooks(
            additionalBeforeSection = {
                setWireMockScenarioState(userTokensScenario, cryptoLimitState)
            },
        ).run {
            step("Open 'Main' screen") {
                openMainScreen()
            }
            step("Click on 'All services' button") {
                flakySafely { onMainScreenTopBar { allServicesButton.clickWithAssertion() } }
            }
            step("Assert 'All services' screen is displayed") {
                flakySafely { onAllServicesScreen { screenContainer.assertIsDisplayed() } }
            }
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

        setupHooks(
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
            step("Click on 'All services' button") {
                flakySafely { onMainScreenTopBar { allServicesButton.clickWithAssertion() } }
            }
            step("Assert 'All services' screen is displayed") {
                flakySafely { onAllServicesScreen { screenContainer.assertIsDisplayed() } }
            }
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
        setupHooks().run {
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
}