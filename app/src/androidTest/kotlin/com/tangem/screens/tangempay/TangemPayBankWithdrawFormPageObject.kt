package com.tangem.screens.tangempay

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.TangemPayTestTags
import com.tangem.core.ui.test.TopNavigationTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasSetTextAction as withSetTextAction
import androidx.compose.ui.test.hasTestTag as withTestTag

enum class TangemPayBankWithdrawField {
    Clabe,
    AccountNumber,
    RoutingNumber,
    FirstName,
    LastName,
    BusinessName,
    Country,
    Region,
    City,
    AddressLine1,
    PostalCode,
    BankName,
    BankRegion,
    BankCity,
    BankAddressLine1,
    BankPostalCode,
}

class TangemPayBankWithdrawFormPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<TangemPayBankWithdrawFormPageObject>(semanticsProvider = semanticsProvider) {

    val continueButton: KNode = child {
        hasText(getResourceString(CoreResR.string.common_continue))
        hasClickAction()
        hasAnyAncestor(withTestTag(TangemPayTestTags.BANK_WITHDRAW_FORM_SCREEN))
    }

    val closeButton: KNode = child {
        hasTestTag(TopNavigationTestTags.CLOSE_BUTTON)
        hasAnyAncestor(withTestTag(TangemPayTestTags.BANK_WITHDRAW_FORM_SCREEN))
    }

    fun field(field: TangemPayBankWithdrawField): KNode = child {
        hasTestTag(TangemPayTestTags.bankWithdrawFormField(field.name))
        useUnmergedTree = true
    }

    fun input(field: TangemPayBankWithdrawField): KNode = child {
        hasAnyAncestor(withTestTag(TangemPayTestTags.bankWithdrawFormField(field.name)))
        addSemanticsMatcher(withSetTextAction())
        useUnmergedTree = true
    }

    fun focus(field: TangemPayBankWithdrawField) {
        input(field).performScrollTo()
        input(field).performSemanticsAction(SemanticsActions.RequestFocus)
    }

    fun fieldError(field: TangemPayBankWithdrawField, text: String): KNode = child {
        hasAnyAncestor(withTestTag(TangemPayTestTags.bankWithdrawFormField(field.name)))
        hasText(text)
        useUnmergedTree = true
    }

    fun clabeSuggestion(text: String): KNode = child {
        hasText(text)
        hasClickAction()
        hasAnyAncestor(withTestTag(TangemPayTestTags.BANK_WITHDRAW_FORM_SCREEN))
    }

    fun valueOf(field: TangemPayBankWithdrawField, value: String): KNode = child {
        hasAnyAncestor(withTestTag(TangemPayTestTags.bankWithdrawFormField(field.name)))
        hasText(value)
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onTangemPayBankWithdrawFormScreen(
    function: TangemPayBankWithdrawFormPageObject.() -> Unit,
) = onComposeScreen(composeTestRule, function)