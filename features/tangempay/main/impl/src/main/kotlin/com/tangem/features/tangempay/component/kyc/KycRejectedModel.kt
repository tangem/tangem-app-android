package com.tangem.features.tangempay.component.kyc

import androidx.compose.runtime.Stable
import androidx.compose.ui.text.style.TextDecoration
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.R
import com.tangem.core.ui.components.bottomsheets.message.*
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.styledResourceReference
import com.tangem.core.ui.message.bottomSheetMessage
import com.tangem.core.ui.res.TangemTheme
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@Stable
@ModelScoped
internal class KycRejectedModel @Inject constructor(
    paramsContainer: ParamsContainer,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    private val params = paramsContainer.require<KycRejectedComponent.Params>()

    val uiState: StateFlow<MessageBottomSheetUM>
        field = MutableStateFlow(getInitialState())

    private fun getInitialState(): MessageBottomSheetUM {
        return bottomSheetMessage {
            infoBlock {
                icon(R.drawable.ic_heart_broken_32) {
                    type = MessageBottomSheetUM.Icon.Type.Warning
                    backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Warning
                }
                title = resourceReference(R.string.tangempay_kyc_rejected)
                body = combinedReference(
                    resourceReference(R.string.tangempay_kyc_rejected_description),
                    stringReference(" "),
                    styledResourceReference(
                        id = R.string.tangempay_kyc_rejected_description_span,
                        spanStyleReference = {
                            TangemTheme.typography.body2.copy(TangemTheme.colors3.text.accent.blue).toSpanStyle()
                                .copy(textDecoration = TextDecoration.None)
                        },
                        onClick = {
                            params.callback.onClickYourProfile(userWalletId = params.walletId)
                            onDismiss()
                        },
                    ),
                )
            }
            primaryButton {
                text = resourceReference(R.string.tangempay_go_to_support)
                onClick = {
                    params.callback.onClickGoToSupport(userWalletId = params.walletId, customerId = params.customerId)
                    onDismiss()
                }
            }
            secondaryButton {
                text = resourceReference(R.string.tangempay_kyc_rejected_button_text)
                onClick = {
                    params.callback.onClickHideKyc(userWalletId = params.walletId)
                    onDismiss()
                }
            }
        }.messageBottomSheetUM
    }

    fun onDismiss() {
        params.callback.onKycRejectedDismiss()
    }
}