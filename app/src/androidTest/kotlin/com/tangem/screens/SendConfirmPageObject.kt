package com.tangem.screens

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.text.LinkAnnotation
import com.tangem.common.BaseTestCase
import com.tangem.core.ui.test.*
import com.tangem.wallet.R
import io.github.kakaocup.compose.intercept.operation.ComposeOperationType
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.R as CoreUiR

class SendConfirmPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<SendConfirmPageObject>(semanticsProvider = semanticsProvider) {

    val appBarTitle: KNode = child {
        hasTestTag(TopAppBarTestTags.TITLE)
        useUnmergedTree = true
    }

    val closeButton: KNode = child {
        hasTestTag(TopAppBarTestTags.CLOSE_BUTTON)
        useUnmergedTree = true
    }

    val sendButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(R.string.common_send)))
        useUnmergedTree = true
    }

    val createRequestButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.joint_account_send_create_request)))
        useUnmergedTree = true
    }

    val primaryAmount: KNode = child {
        hasTestTag(BaseAmountBlockTestTags.PRIMARY_AMOUNT)
        useUnmergedTree = true
    }

    val secondaryAmount: KNode = child {
        hasTestTag(BaseAmountBlockTestTags.SECONDARY_AMOUNT)
        useUnmergedTree = true
    }

    val swapSendAmount: KNode = child {
        hasTestTag(BaseAmountBlockTestTags.PRIMARY_AMOUNT)
        hasPosition(0)
        useUnmergedTree = true
    }

    val swapReceiveAmount: KNode = child {
        hasTestTag(BaseAmountBlockTestTags.PRIMARY_AMOUNT)
        hasPosition(1)
        useUnmergedTree = true
    }

    val fcaWarning: KNode = child {
        hasText(getResourceString(R.string.express_provider_in_fca_warning_list))
        useUnmergedTree = true
    }

    fun clickTermsOfUseLink() = clickLegalLink(TERMS_OF_USE_LINK_TAG)

    fun clickPrivacyPolicyLink() = clickLegalLink(PRIVACY_POLICY_LINK_TAG)

    private fun clickLegalLink(linkTag: String) {
        sendingText.delegate.perform(LegalLinkAction.CLICK) {
            performFirstLinkClick { (it.item as? LinkAnnotation.Clickable)?.tag == linkTag }
        }
    }

    private enum class LegalLinkAction : ComposeOperationType { CLICK }

    fun leaveDepositButton(amount: String): KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(R.string.send_notification_leave_button, amount)))
        useUnmergedTree = true
    }

    fun reduceAmountButton(amount: String): KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(R.string.send_notification_reduce_by, amount)))
        useUnmergedTree = true
    }

    fun warningTitle(title: String): KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(title)
        useUnmergedTree = true
    }

    val sendingText: KNode = child {
        hasTestTag(SendConfirmScreenTestTags.SENDING_TEXT)
        useUnmergedTree = true
    }

    fun sendWarningIcon(message: String): KNode = child {
        hasTestTag(NotificationTestTags.ICON)
        hasAnySibling(withText(message))
        useUnmergedTree = true
    }

    fun sendWarningMessage(
        message: String,
    ): KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(message)
        useUnmergedTree = true
    }

    fun warningMessage(messageResId: Int): KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(getResourceString(messageResId))
        useUnmergedTree = true
    }

    fun warningMessageContaining(textPart: String): KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(textPart, substring = true)
        useUnmergedTree = true
    }

    fun warningTitleContaining(textPart: String): KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(textPart, substring = true)
        useUnmergedTree = true
    }

    fun warningIcon(message: String): KNode = child {
        hasTestTag(NotificationTestTags.ICON)
        hasAnySibling(withText(message))
        useUnmergedTree = true
    }

    fun recipientAddress(recipientAddress: String): KNode = child {
        hasTestTag(SendConfirmScreenTestTags.RECIPIENT_ADDRESS)
        hasText(recipientAddress)
        useUnmergedTree = true
    }

    val recipientBlock: KNode = child {
        hasTestTag(SendConfirmScreenTestTags.RECIPIENT_BLOCK)
        useUnmergedTree = true
    }

    val recipientMemo: KNode = child {
        hasTestTag(SendConfirmScreenTestTags.RECIPIENT_MEMO)
        useUnmergedTree = true
    }

    val provider: KNode = child {
        hasText(getResourceString(R.string.express_provider))
        useUnmergedTree = true
    }

    val providerName: KNode = child {
        hasTestTag(SendConfirmScreenTestTags.PROVIDER_NAME)
        useUnmergedTree = true
    }

    val bestRateBadge: KNode = child {
        hasTestTag(SendConfirmScreenTestTags.BEST_RATE_BADGE)
        useUnmergedTree = true
    }

    val priceImpactPercent: KNode = child {
        hasTestTag(SwapAmountTestTags.PRICE_IMPACT_PERCENT)
        useUnmergedTree = true
    }

    val priceImpactInfoIcon: KNode = child {
        hasTestTag(SwapAmountTestTags.PRICE_IMPACT_INFO_ICON)
        useUnmergedTree = true
    }

    val blockchainAddress: KNode = child {
        hasTestTag(SendConfirmScreenTestTags.BLOCKCHAIN_ADDRESS)
        useUnmergedTree = true
    }

    val feeSelectorBlock: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.SELECTOR_BLOCK)
    }

    val feeSelectorIcon: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.ICON)
        useUnmergedTree = true
    }

    val feeSelectorTitle: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.TITLE)
        useUnmergedTree = true
    }

    val feeSelectorTooltipIcon: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.TOOLTIP_ICON)
        useUnmergedTree = true
    }

    val selectFeeIcon: KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.SELECT_FEE_ICON)
        useUnmergedTree = true
    }

    val feeAmount: KNode = child {
        hasParent(withTestTag(FeeSelectorBlockTestTags.FEE_AMOUNT))
        useUnmergedTree = true
    }

    fun feeBlockCurrency(symbol: String): KNode = child {
        hasTestTag(FeeSelectorBlockTestTags.SELECTOR_BLOCK)
        hasAnyDescendant(withText(symbol))
        useUnmergedTree = true
    }

    val refreshButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasText(getResourceString(CoreUiR.string.warning_button_refresh))
    }

}

private const val TERMS_OF_USE_LINK_TAG = "TOS_TAG"
private const val PRIVACY_POLICY_LINK_TAG = "POLICY_TAG"

internal fun BaseTestCase.onSendConfirmScreen(function: SendConfirmPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)