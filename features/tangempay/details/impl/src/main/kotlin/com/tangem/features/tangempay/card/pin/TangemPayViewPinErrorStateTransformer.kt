package com.tangem.features.tangempay.card.pin

import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.components.bottomsheets.message.icon
import com.tangem.core.ui.components.bottomsheets.message.infoBlock
import com.tangem.core.ui.components.bottomsheets.message.messageBottomSheetUM
import com.tangem.core.ui.components.bottomsheets.message.onClick
import com.tangem.core.ui.components.bottomsheets.message.secondaryButton
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.utils.transformer.Transformer
import com.tangem.core.ui.R as CoreUiR

internal class TangemPayViewPinErrorStateTransformer : Transformer<TangemPayViewPinUM> {

    override fun transform(prevState: TangemPayViewPinUM): TangemPayViewPinUM {
        return TangemPayViewPinUM.Error(
            errorMessage = messageBottomSheetUM {
                infoBlock {
                    icon(CoreUiR.drawable.img_attention_20) {
                        backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
                    }
                    title = TextReference.Res(R.string.common_error)
                    body = TextReference.Res(R.string.common_unknown_error)
                }
                secondaryButton {
                    text = resourceReference(R.string.common_got_it)
                    onClick { prevState.onDismiss() }
                }
            },
            onDismiss = prevState.onDismiss,
        )
    }
}