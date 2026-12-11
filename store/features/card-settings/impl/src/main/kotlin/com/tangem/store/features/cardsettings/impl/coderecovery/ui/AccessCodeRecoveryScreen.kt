package com.tangem.store.features.cardsettings.impl.coderecovery.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.store.features.cardsettings.impl.common.DetailsMainButton
import com.tangem.store.features.cardsettings.impl.common.DetailsRadioButtonElement
import com.tangem.store.features.cardsettings.impl.common.ScreenTitle
import com.tangem.store.features.cardsettings.impl.common.SettingsScreensScaffold
import com.tangem.store.features.cardsettings.impl.coderecovery.ui.state.AccessCodeRecoveryUM

@Composable
internal fun AccessCodeRecoveryScreen(state: AccessCodeRecoveryUM, onBackClick: () -> Unit) {
    SettingsScreensScaffold(
        onBackClick = onBackClick,
        content = { AccessCodeRecoveryOptions(state = state) },
    )
}

@Composable
internal fun AccessCodeRecoveryOptions(state: AccessCodeRecoveryUM) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        ScreenTitle(
            titleRes = R.string.card_settings_access_code_recovery_title,
            Modifier.padding(bottom = 36.dp),
        )

        DetailsRadioButtonElement(
            title = stringResourceSafe(id = R.string.common_enabled),
            subtitle = stringResourceSafe(id = R.string.card_settings_access_code_recovery_enabled_description),
            isSelected = state.isEnabledSelection,
            onClick = { state.onOptionClick(true) },
        )
        DetailsRadioButtonElement(
            title = stringResourceSafe(id = R.string.common_disabled),
            subtitle = stringResourceSafe(id = R.string.card_settings_access_code_recovery_disabled_description),
            isSelected = !state.isEnabledSelection,
            onClick = { state.onOptionClick(false) },
        )

        Spacer(modifier = Modifier.weight(1f))

        DetailsMainButton(
            title = stringResourceSafe(id = R.string.common_save_changes),
            enabled = state.isSaveChangesEnabled,
            onClick = { state.onSaveChangesClick() },
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}