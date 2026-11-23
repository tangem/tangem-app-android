package com.tangem.data.collectibles

import androidx.datastore.core.DataStore
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeDataStore<T>(initial: T) : DataStore<T> {

    private val state = MutableStateFlow(initial)

    override val data = state

    override suspend fun updateData(transform: suspend (t: T) -> T): T {
        return transform(state.value).also { state.value = it }
    }
}