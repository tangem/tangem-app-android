package com.tangem.screens

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R
import com.tangem.core.ui.test.SwitchTestTags
import com.tangem.core.ui.test.TopNavigationTestTags
import com.tangem.core.ui.test.WalletSettingsScreenTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText

class WalletSettingsPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<WalletSettingsPageObject>(semanticsProvider = semanticsProvider) {

    val screenContainer: KNode = child {
        hasTestTag(WalletSettingsScreenTestTags.SCREEN_CONTAINER)
    }

    // DS3 toolbar ([REDACTED_TASK_KEY]): the screen moved to TangemTopNavigation, so the back button is no longer
    // the TopAppBar close icon.
    val topAppBarBackButton: KNode = child {
        hasTestTag(TopNavigationTestTags.BACK_BUTTON)
    }

    private val walletSettingsItem: KNode = child {
        hasTestTag(WalletSettingsScreenTestTags.SCREEN_ITEM)
    }

    // The Accounts section loads async and can push rows below the fold — scroll before asserting/clicking.
    private val scrollableContainer: KNode = child {
        hasTestTag(WalletSettingsScreenTestTags.SCREEN_CONTAINER)
    }

    @OptIn(ExperimentalTestApi::class)
    fun scrollToText(text: String) = scrollableContainer { performScrollToNode(withText(text)) }

    @OptIn(ExperimentalTestApi::class)
    fun scrollToDeviceSettings() = scrollToText(getResourceString(R.string.card_settings_title))

    @OptIn(ExperimentalTestApi::class)
    fun scrollToLinkMoreCards() = scrollToText(getResourceString(R.string.details_row_title_create_backup))

    @OptIn(ExperimentalTestApi::class)
    fun scrollToReferralProgram() = scrollToText(getResourceString(R.string.details_referral_title))

    @OptIn(ExperimentalTestApi::class)
    fun scrollToForgetWallet() = scrollToText(getResourceString(R.string.settings_forget_wallet))

    fun scrollToNFT() = scrollToText(getResourceString(R.string.details_nft_title))

    @OptIn(ExperimentalTestApi::class)
    fun scrollToRenameButton() = scrollableContainer {
        performScrollToNode(withTestTag(WalletSettingsScreenTestTags.RENAME_BUTTON))
    }

    val linkMoreCardsButton: KNode = walletSettingsItem.child {
        hasText(getResourceString(R.string.details_row_title_create_backup))
    }

    val deviceSettingsButton: KNode = walletSettingsItem.child {
        hasText(getResourceString(R.string.card_settings_title))
    }

    val referralProgramButton: KNode = walletSettingsItem.child {
        hasText(getResourceString(R.string.details_referral_title))
    }

    val forgetWalletButton: KNode = walletSettingsItem.child {
        hasText(getResourceString(R.string.settings_forget_wallet))
    }

    val renameWalletButton: KNode = child {
        hasTestTag(WalletSettingsScreenTestTags.RENAME_BUTTON)
        useUnmergedTree = true
    }

    fun walletNameValue(name: String): KNode = walletSettingsItem.child {
        hasText(name)
        useUnmergedTree = true
    }

    val accountsListContainer: KNode = walletSettingsItem.child {
        hasTestTag(WalletSettingsScreenTestTags.ACCOUNTS_CONTAINER)
    }

    val addAccountButton: KNode = walletSettingsItem.child {
        hasText(getResourceString(R.string.account_form_create_button))
    }

    val openArchivedAccountsButton: KNode = walletSettingsItem.child {
        hasText(getResourceString(R.string.account_archived_accounts))
    }

    val nftSwitch: KNode = walletSettingsItem.child {
        hasTestTag(SwitchTestTags.SWITCH)
        hasAnySibling(withText(getResourceString(R.string.details_nft_title)))
        useUnmergedTree = true
    }

    fun accountItem(accountName: String): KNode = walletSettingsItem.child {
        hasTestTag(WalletSettingsScreenTestTags.USER_ACCOUNT_ITEM)
        hasAnyDescendant(withText(accountName))
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onWalletSettingsScreen(function: WalletSettingsPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)