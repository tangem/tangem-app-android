package com.tangem.common.utils

import androidx.datastore.preferences.core.MutablePreferences
import com.tangem.store.datasource.preferences.StorePreferencesKeys

fun MutablePreferences.setFeedLastAutoOpenAt(millis: Long) {
    this[StorePreferencesKeys().shtorkaLastAutoOpenAtKey] = millis
}