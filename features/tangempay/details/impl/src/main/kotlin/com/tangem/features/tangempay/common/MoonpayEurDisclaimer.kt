package com.tangem.features.tangempay.common

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.tangempay.addfunds.LegalLink
import com.tangem.features.tangempay.addfunds.TangemPayLegalLinksText
import com.tangem.features.tangempay.details.impl.R

@Composable
internal fun MoonpayEurDisclaimer(onLinkClick: (url: String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val learnMore = stringResourceSafe(R.string.common_learn_more)
        DisclaimerParagraph(
            fullText = stringResourceSafe(R.string.money_account_eur_disclaimer_risk, learnMore),
            links = listOf(LegalLink(learnMore) { onLinkClick(MoonpayEurDisclaimerLinks.RISK) }),
        )

        val fees = stringResourceSafe(R.string.money_account_eur_disclaimer_fees_link)
        DisclaimerParagraph(
            fullText = stringResourceSafe(
                R.string.money_account_eur_disclaimer_fees,
                fees,
                MoonpayEurDisclaimerLinks.PRICES_TITLE,
            ),
            links = listOf(
                LegalLink(fees) { onLinkClick(MoonpayEurDisclaimerLinks.PRICING_DISCLOSURE) },
                LegalLink(MoonpayEurDisclaimerLinks.PRICES_TITLE) { onLinkClick(MoonpayEurDisclaimerLinks.PRICES) },
            ),
        )

        DisclaimerParagraph(
            fullText = stringResourceSafe(
                R.string.money_account_eur_disclaimer_whitepaper,
                MoonpayEurDisclaimerLinks.WHITEPAPER_TITLE,
            ),
            links = listOf(
                LegalLink(MoonpayEurDisclaimerLinks.WHITEPAPER_TITLE) {
                    onLinkClick(MoonpayEurDisclaimerLinks.WHITEPAPER)
                },
            ),
        )

        DisclaimerParagraph(
            fullText = stringResourceSafe(
                R.string.money_account_eur_disclaimer_powered_by,
                MoonpayEurDisclaimerLinks.BRAND,
            ),
            links = listOf(LegalLink(MoonpayEurDisclaimerLinks.BRAND) { onLinkClick(MoonpayEurDisclaimerLinks.SITE) }),
        )
    }
}

@Composable
private fun DisclaimerParagraph(fullText: String, links: List<LegalLink>) {
    TangemPayLegalLinksText(fullText = fullText, links = links, textAlign = TextAlign.Start)
}

internal object MoonpayEurDisclaimerLinks {
    const val BRAND = "MoonPay"
    const val SITE = "https://www.moonpay.com"
    const val RISK = "https://www.moonpay.com/legal/risk"
    const val PRICING_DISCLOSURE = "https://www.moonpay.com/legal/europe_pricing_disclosure"
    const val PRICES_TITLE = "moonpay.com/enterprise/prices"
    const val PRICES = "https://www.moonpay.com/enterprise/prices"
    const val WHITEPAPER_TITLE = "circle.com/legal/mica-eurc-whitepaper"
    const val WHITEPAPER = "https://www.circle.com/legal/mica-eurc-whitepaper"
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoonpayEurDisclaimerPreview() {
    TangemThemePreviewRedesign {
        MoonpayEurDisclaimer(onLinkClick = {}, modifier = Modifier.padding(16.dp))
    }
}