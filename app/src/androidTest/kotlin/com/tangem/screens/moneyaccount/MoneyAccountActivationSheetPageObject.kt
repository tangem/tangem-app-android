package com.tangem.screens.moneyaccount

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasText as withText

class MoneyAccountActivationSheetPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<MoneyAccountActivationSheetPageObject>(semanticsProvider = semanticsProvider) {

    private val descriptionText =
        getResourceString(CoreResR.string.money_account_main_status_dialog_not_started_description)

    val description: KNode = child {
        hasText(this@MoneyAccountActivationSheetPageObject.descriptionText)
        useUnmergedTree = true
    }

    val titleNextToDescription: KNode = child {
        hasText(getResourceString(CoreResR.string.money_account_main_name))
        hasAnySibling(withText(this@MoneyAccountActivationSheetPageObject.descriptionText))
        useUnmergedTree = true
    }

    val activateButton: KNode = child {
        hasText(getResourceString(CoreResR.string.common_activate))
        hasClickAction()
    }

    val laterButton: KNode = child {
        hasText(getResourceString(CoreResR.string.common_later))
        hasClickAction()
    }

    val termsNotice: KNode = child {
        hasText(
            text = getResourceString(
                CoreResR.string.money_account_main_status_dialog_not_started_terms_notice,
                getResourceString(CoreResR.string.money_account_main_status_dialog_not_started_terms_link),
            ),
        )
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onMoneyAccountActivationSheet(function: MoneyAccountActivationSheetPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)