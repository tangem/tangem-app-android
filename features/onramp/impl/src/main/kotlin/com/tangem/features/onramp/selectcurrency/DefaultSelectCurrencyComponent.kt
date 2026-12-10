package com.tangem.features.onramp.selectcurrency

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.features.onramp.selectcurrency.model.OnrampSelectCurrencyModel
import com.tangem.features.onramp.selectcurrency.ui.OnrampCurrencyList
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultSelectCurrencyComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted params: SelectCurrencyComponent.Params,
) : SelectCurrencyComponent, AppComponentContext by context {

    private val model: OnrampSelectCurrencyModel = getOrCreateModel(params)

    override fun dismiss() {
        model.dismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.state.collectAsStateWithLifecycle()
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
        val bottomSheetConfig = remember(key1 = this) {
            TangemBottomSheetConfig(
                isShown = true,
                onDismissRequest = ::dismiss,
                content = TangemBottomSheetConfigContent.Empty,
            )
        }
        TangemModal<TangemBottomSheetConfigContent.Empty>(
            config = bottomSheetConfig,
            scrollableContent = false,
            title = {
                TangemModal.TopNavigation(endButton = { TangemButton.Close(onClick = ::dismiss) })
            },
            content = {
                OnrampCurrencyList(
                    state = state,
                    modifier = Modifier.modalHeightFromMeasure(isFullHeight = true),
                )
            },
        )
    }

    @AssistedFactory
    interface Factory : SelectCurrencyComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: SelectCurrencyComponent.Params,
        ): DefaultSelectCurrencyComponent
    }
}