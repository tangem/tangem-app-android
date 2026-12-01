package com.tangem.screens.tangempay

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import com.tangem.common.BaseTestCase
import com.tangem.core.res.R as CoreResR
import com.tangem.core.ui.test.StatusScreenTestTags
import com.tangem.core.ui.test.TangemPayTestTags
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import androidx.compose.ui.test.hasText as withText

class TangemPayVerifiedPageObject(semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<TangemPayVerifiedPageObject>(semanticsProvider = semanticsProvider) {

    val title: KNode = child {
        hasTestTag(StatusScreenTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.tangempay_verified_title))
        useUnmergedTree = true
    }

    val successIcon: KNode = child {
        hasTestTag(TangemPayTestTags.VERIFIED_SUCCESS_ICON)
        useUnmergedTree = true
    }

    val bothProductsDescription: KNode = description(getResourceString(CoreResR.string.tangempay_verified_description_all))

    val choosePlanButton: KNode = primaryButton(getResourceString(CoreResR.string.tangempay_verified_choose_plan))

    fun description(text: String): KNode = child {
        hasTestTag(StatusScreenTestTags.DESCRIPTION)
        hasText(text)
        useUnmergedTree = true
    }

    fun moneyAccountRow(subtitle: String, badge: String): KNode = productRow(
        tag = TangemPayTestTags.VERIFIED_MONEY_ACCOUNT_ROW,
        titleRes = CoreResR.string.money_account_main_name,
        subtitle = subtitle,
        badge = badge,
    )

    fun paymentAccountRow(subtitle: String, badge: String): KNode = productRow(
        tag = TangemPayTestTags.VERIFIED_PAYMENT_ACCOUNT_ROW,
        titleRes = CoreResR.string.tangempay_verified_payment_account_title,
        subtitle = subtitle,
        badge = badge,
    )

    fun primaryButton(text: String): KNode = child {
        hasText(text)
        hasClickAction()
    }

    private fun productRow(tag: String, titleRes: Int, subtitle: String, badge: String): KNode = child {
        hasTestTag(tag)
        hasAnyDescendant(withText(getResourceString(titleRes)))
        hasAnyDescendant(withText(subtitle))
        hasAnyDescendant(withText(badge))
        useUnmergedTree = true
    }
}

internal fun BaseTestCase.onTangemPayVerifiedScreen(function: TangemPayVerifiedPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)