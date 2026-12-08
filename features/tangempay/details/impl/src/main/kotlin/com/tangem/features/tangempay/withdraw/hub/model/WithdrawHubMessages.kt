package com.tangem.features.tangempay.withdraw.hub.model

import com.tangem.core.ui.R
import com.tangem.core.ui.components.bottomsheets.message.MessageBottomSheetUM
import com.tangem.core.ui.components.bottomsheets.message.icon
import com.tangem.core.ui.components.bottomsheets.message.infoBlock
import com.tangem.core.ui.components.bottomsheets.message.onClick
import com.tangem.core.ui.components.bottomsheets.message.primaryButton
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.BottomSheetMessage
import com.tangem.core.ui.message.bottomSheetMessage

internal object WithdrawHubMessages {

    fun createNothingToWithdrawMessage(): BottomSheetMessage = bottomSheetMessage {
        infoBlock {
            icon(R.drawable.img_attention_20) {
                backgroundType = MessageBottomSheetUM.Icon.BackgroundType.Attention
            }
            title = resourceReference(R.string.common_insufficient_balance)
            body = resourceReference(R.string.token_button_unavailability_reason_empty_balance_send)
        }
        primaryButton {
            text = resourceReference(R.string.common_got_it)
            onClick { closeBs() }
        }
    }
}