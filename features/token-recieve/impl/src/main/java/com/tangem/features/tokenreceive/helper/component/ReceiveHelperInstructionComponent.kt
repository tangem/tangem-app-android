package com.tangem.features.tokenreceive.helper.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.helper.model.ReceiveHelperInstructionModel
import com.tangem.features.tokenreceive.helper.ui.ReceiveHelperInstructionContent

internal class ReceiveHelperInstructionComponent(
    appComponentContext: AppComponentContext,
    params: Params,
) : AppComponentContext by appComponentContext, ComposableContentComponent {

    private val model: ReceiveHelperInstructionModel = getOrCreateModel(params = params)

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.state.collectAsStateWithLifecycle()
        state?.let { ReceiveHelperInstructionContent(state = it, modifier = modifier) }
    }

    data class Params(
        val config: TokenReceiveConfig,
        val tokenName: String,
        val address: String,
        val exchange: ReceiveHelperExchange,
        val callback: ModelCallback,
    )

    fun interface ModelCallback {
        fun onNeedHelpClick()
    }
}