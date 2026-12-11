package com.tangem.features.tangempay.common.kyc

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.ModalMessage
import com.tangem.core.ui.message.modalMessage
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_lightning_24
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.CloseMethod
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.ContactSupportClicked
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.EntryPoint
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.NoticeShown
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.Placement
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.PopupClosed
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.PopupShown
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.ProvideInformationClicked
import com.tangem.domain.tangempay.TangemPayKycAdditionalInfoAnalyticsEvents.Source
import com.tangem.domain.tangempay.model.KycAdditionalInfoAccount
import com.tangem.domain.tangempay.repository.KycAdditionalInfoPopupStore
import java.util.concurrent.atomic.AtomicBoolean

class KycAdditionalInfoNotice(
    private val account: KycAdditionalInfoAccount,
    private val popupStore: KycAdditionalInfoPopupStore,
    private val analytics: AnalyticsEventHandler,
    private val uiMessageSender: UiMessageSender,
    isOpenedFromPush: Boolean = false,
    private val onProvideInformation: () -> Unit,
    private val onContactSupport: () -> Unit,
) {

    private val accountType = account.accountType

    private var isRequired: Boolean = false

    private var isPushEntryPending: Boolean = isOpenedFromPush

    suspend fun onStatus(isRequired: Boolean, isPopupAllowed: Boolean) {
        val hasAppeared = isRequired && !this.isRequired
        this.isRequired = isRequired
        if (!isRequired) popupStore.reset(account)
        if (!hasAppeared) return

        val isFromPush = isPushEntryPending
        isPushEntryPending = false
        analytics.send(NoticeShown(accountType = accountType, placement = Placement.ACCOUNT_BLOCK))
        if (!isPopupAllowed) return

        val isMarked = popupStore.tryMarkShown(account)
        when {
            isFromPush -> showPopup(EntryPoint.PUSH)
            isMarked -> showPopup(EntryPoint.ACCOUNT_ENTRY)
        }
    }

    fun onBannerProvideInformationClick() {
        analytics.send(
            ProvideInformationClicked(
                accountType = accountType,
                source = Source.ACCOUNT_BLOCK,
                entryPoint = EntryPoint.ACCOUNT_BLOCK,
            ),
        )
        onProvideInformation()
    }

    private fun showPopup(entryPoint: EntryPoint) {
        analytics.send(PopupShown(accountType = accountType, entryPoint = entryPoint))
        uiMessageSender.send(createPopup(entryPoint))
    }

    private fun createPopup(entryPoint: EntryPoint): ModalMessage {
        val isResolved = AtomicBoolean(false)

        return modalMessage {
            status {
                variant = TangemModalStatus.Variant.Warning
                glyph(Icons.ic_lightning_24)
                title = resourceReference(R.string.tangempay_kyc_additional_info_title)
                description = resourceReference(R.string.tangempay_kyc_additional_info_popup_description)
            }
            secondaryButton {
                text = resourceReference(R.string.common_contact_support)
                onClick {
                    if (isResolved.compareAndSet(false, true)) {
                        analytics.send(ContactSupportClicked(accountType = accountType, entryPoint = entryPoint))
                        onContactSupport()
                        dismiss()
                    }
                }
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_kyc_additional_info_button)
                onClick {
                    if (isResolved.compareAndSet(false, true)) {
                        analytics.send(
                            ProvideInformationClicked(
                                accountType = accountType,
                                source = Source.POPUP,
                                entryPoint = entryPoint,
                            ),
                        )
                        onProvideInformation()
                        dismiss()
                    }
                }
            }
            onDismiss {
                if (isResolved.compareAndSet(false, true)) {
                    analytics.send(
                        PopupClosed(
                            accountType = accountType,
                            entryPoint = entryPoint,
                            closeMethod = CloseMethod.UNKNOWN,
                        ),
                    )
                }
            }
        }
    }
}