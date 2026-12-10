package com.tangem.features.onramp.selectcountry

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
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modal.modalHeightFromMeasure
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.features.onramp.impl.R
import com.tangem.features.onramp.selectcountry.model.OnrampSelectCountryModel
import com.tangem.features.onramp.selectcountry.ui.OnrampCountryList
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultSelectCountryComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted params: SelectCountryComponent.Params,
) : SelectCountryComponent, AppComponentContext by appComponentContext {

    private val model: OnrampSelectCountryModel = getOrCreateModel(params)

    override fun dismiss() {
        model.dismiss(isCountrySelected = false)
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
                TangemModal.TopNavigation(
                    title = resourceReference(R.string.tangempay_order_data_country),
                    onClose = ::dismiss,
                )
            },
            content = {
                OnrampCountryList(
                    state = state,
                    modifier = Modifier.modalHeightFromMeasure(isFullHeight = true),
                )
            },
        )
    }

    @AssistedFactory
    interface Factory : SelectCountryComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: SelectCountryComponent.Params,
        ): DefaultSelectCountryComponent
    }
}