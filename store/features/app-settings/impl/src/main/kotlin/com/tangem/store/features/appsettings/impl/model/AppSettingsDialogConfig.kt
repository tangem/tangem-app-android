package com.tangem.store.features.appsettings.impl.model

import kotlinx.serialization.Serializable

@Serializable
internal sealed interface AppSettingsDialogConfig {

    @Serializable
    data class ThemeModeSelector(val selectedModeIndex: Int) : AppSettingsDialogConfig
}