package com.tangem.features.collectibles.impl.onboarding.ui.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.tangem.core.ui.extensions.TextReference
import kotlinx.collections.immutable.ImmutableList

/**
 * State of the Collectibles Onboarding screen: the marketing copy and the runtime flags.
 *
 * @property title headline above the benefit cards.
 * @property subtitle supporting paragraph under the headline.
 * @property benefits selling points, laid out two per row.
 * @property faq always-expanded question-and-answer blocks, in display order.
 * @property collectiblesTitle link title of the service's terms, spliced into the legal line above the CTA.
 * @property tangemTitle link title of the Tangem terms, spliced into the same legal line.
 * @property privacyTitle link title of the privacy notice, the third link of the legal line.
 * @property createAccountButtonText label of the CTA, hidden while [isCreatingAccount] is true.
 * @property isCreatingAccount drives the CTA's loader; while `true` the button ignores further taps.
 * @property signMode how the CTA signs: a hold, a card tap, or nothing before a wallet is chosen.
 * @property onCloseClick dismisses the screen from the top navigation.
 * @property onCreateAccountClick starts account creation.
 * @property onCollectiblesTermsClick opens the service's terms.
 * @property onTangemTermsClick opens the Tangem terms.
 * @property onPrivacyNoticeClick opens the privacy notice.
 */
@Immutable
internal data class CollectiblesOnboardingUM(
    val title: TextReference,
    val subtitle: TextReference,
    val benefits: ImmutableList<Benefit>,
    val faq: ImmutableList<FaqEntry>,
    val collectiblesTitle: TextReference,
    val tangemTitle: TextReference,
    val privacyTitle: TextReference,
    val createAccountButtonText: TextReference,
    val isCreatingAccount: Boolean,
    val signMode: SignMode,
    val onCloseClick: () -> Unit,
    val onCreateAccountClick: () -> Unit,
    val onCollectiblesTermsClick: () -> Unit,
    val onTangemTermsClick: () -> Unit,
    val onPrivacyNoticeClick: () -> Unit,
) {

    data class Benefit(val icon: ImageVector, val title: TextReference, val subtitle: TextReference)

    data class FaqEntry(val question: TextReference, val answer: TextReference)

    enum class SignMode {
        /** No wallet is chosen yet: the tap only opens the wallet chooser, so the CTA is a plain button. */
        None,
        Hold,
        CardTap,
    }
}