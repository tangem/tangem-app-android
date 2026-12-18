package com.tangem.features.polymarket.impl.quickorder.ui

import android.content.res.Configuration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.placeprediction.entity.SLIPPAGE_PRESETS
import com.tangem.features.polymarket.impl.placeprediction.entity.SlippagePickerUM
import com.tangem.features.polymarket.impl.placeprediction.model.PlacePredictionSlippageIntents
import com.tangem.features.polymarket.impl.placeprediction.ui.SlippagePresetChip
import com.tangem.features.polymarket.impl.placeprediction.ui.SlippageValueSection
import com.tangem.features.polymarket.impl.placeprediction.ui.preview.PlacePredictionPreviewIntents

@Composable
internal fun PolymarketQuickOrderSlippageSheet(state: SlippagePickerUM, intents: PlacePredictionSlippageIntents) {
    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = intents::onBackClick,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        scrollableContent = false,
        title = {
            TangemModal.TopNavigation(
                title = resourceReference(R.string.prediction_place_slippage),
                onClose = intents::onBackClick,
            )
        },
    ) {
        Column(modifier = Modifier.weight(weight = 1f, fill = false)) {
            SlippagePicker(
                modifier = Modifier
                    .weight(weight = 1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                state = state,
                intents = intents,
            )
            TangemFooter(
                modifier = Modifier.fillMaxWidth(),
                windowInsets = TangemFooter.ModalWindowInsets,
                fadeVariant = TangemFade.Variant.Hard,
                fadeEnabled = false,
            ) {
                TangemButton(
                    modifier = Modifier.fillMaxWidth(),
                    size = TangemButton.Size.X12,
                    text = resourceReference(R.string.common_confirm),
                    isEnabled = state.isConfirmEnabled,
                    onClick = intents::onSlippageConfirmClick,
                )
            }
        }
    }
}

@Composable
private fun SlippagePicker(
    state: SlippagePickerUM,
    intents: PlacePredictionSlippageIntents,
    modifier: Modifier = Modifier,
) {
    val fieldHeight = with(LocalDensity.current) { TangemTheme.typography3.display.medium.lineHeight.toDp() }

    Column(
        modifier = modifier.padding(top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(space = 24.dp),
    ) {
        SlippageValueSection(
            state = state,
            onValueChange = intents::onSlippageValueChange,
            fieldModifier = Modifier.height(fieldHeight),
        )
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
        ) {
            SLIPPAGE_PRESETS.forEach { preset ->
                SlippagePresetChip(preset = preset, onClick = { intents.onSlippagePresetClick(preset.percent) })
            }
        }
        Text(
            modifier = Modifier.padding(horizontal = 16.dp),
            text = stringResourceSafe(R.string.prediction_place_slippage_sheet_description),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
        )
    }
}

@Preview(name = "Light", widthDp = 360, heightDp = 800)
@Preview(name = "Dark", widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketQuickOrderSlippageSheetPreview() {
    TangemThemePreviewRedesign {
        PolymarketQuickOrderSlippageSheet(
            state = SlippagePickerUM.of(value = "5"),
            intents = PlacePredictionPreviewIntents,
        )
    }
}