package com.tangem.screens

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.TangemPayTestTags
import com.tangem.core.ui.test.VirtualAccountRequisitesBottomSheetTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString

class VirtualAccountRequisitesBottomSheetPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<VirtualAccountRequisitesBottomSheetPageObject>(semanticsProvider = semanticsProvider) {

    val accountNumber: KNode = requisiteValue(ACCOUNT_NUMBER)

    val routingNumber: KNode = requisiteValue(ROUTING_NUMBER)

    val bankName: KNode = requisiteValue(BANK_NAME)

    val shareButton: KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.SHARE_BUTTON)
        useUnmergedTree = true
    }

    val depositLimitTitle: KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.DEPOSIT_LIMIT_TITLE)
        useUnmergedTree = true
    }

    val depositLimitSubtitle: KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.DEPOSIT_LIMIT_SUBTITLE)
        useUnmergedTree = true
    }

    val limitationsTitle: KNode = child {
        hasText(getResourceString(CoreResR.string.tangempay_bank_transfer_details_limitations))
        useUnmergedTree = true
    }

    val minimumDepositTitle: KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.MINIMUM_DEPOSIT_TITLE)
        useUnmergedTree = true
    }

    val minimumDepositValue: KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.MINIMUM_DEPOSIT_VALUE)
        useUnmergedTree = true
    }

    val accountDetailsTitle: KNode = child {
        hasText(getResourceString(CoreResR.string.tangempay_va_account_details))
        useUnmergedTree = true
    }

    val loadErrorMessage: KNode = child {
        hasText(getResourceString(CoreResR.string.tangempay_va_banking_details_error_title))
        useUnmergedTree = true
    }

    val reloadButton: KNode = child {
        hasContentDescription(getResourceString(CoreResR.string.warning_button_refresh))
        hasClickAction()
    }

    val swiftWarning: KNode = child {
        hasText(getResourceString(CoreResR.string.tangempay_bank_transfer_swift_warning))
        useUnmergedTree = true
    }

    fun tab(currency: String): KNode = child {
        hasText(currency)
        addSemanticsMatcher(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
    }

    fun textContaining(text: String): KNode = child {
        hasText(text, substring = true)
        useUnmergedTree = true
    }

    fun feeTitle(feeType: String): KNode = child {
        hasTestTag(TangemPayTestTags.vaDepositFeeTitle(feeType))
        useUnmergedTree = true
    }

    fun feeValue(feeType: String): KNode = child {
        hasTestTag(TangemPayTestTags.vaDepositFeeValue(feeType))
        useUnmergedTree = true
    }

    // The row keys are the sheet's non-localized `titleForShare` values, not the visible labels.
    fun requisiteValue(field: String): KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.value(field))
        useUnmergedTree = true
    }

    fun copyButton(field: String): KNode = child {
        hasTestTag(VirtualAccountRequisitesBottomSheetTestTags.copyButton(field))
        useUnmergedTree = true
    }

    companion object {
        const val BENEFICIARY_NAME = "Beneficiary name"
        const val BENEFICIARY_ADDRESS = "Beneficiary address"
        const val BANK_NAME = "Bank name"
        const val BANK_ADDRESS = "Bank address"
        const val ACCOUNT_NUMBER = "Account number"
        const val ROUTING_NUMBER = "Routing number"
        const val CLABE = "CLABE"
    }
}

internal fun BaseTestCase.onVirtualAccountRequisitesBottomSheet(
    function: VirtualAccountRequisitesBottomSheetPageObject.() -> Unit,
) = onComposeScreen(composeTestRule, function)