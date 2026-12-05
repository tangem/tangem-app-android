package com.tangem.features.callprotection.impl.detector

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Detects a phone or messenger call through the global audio mode: telephony sets [AudioManager.MODE_RINGTONE]
 * while an incoming call rings and [AudioManager.MODE_IN_CALL] once it is answered, VoIP apps (WhatsApp,
 * Telegram, …) set [AudioManager.MODE_IN_COMMUNICATION]. Unlike `TelephonyManager` it needs no permission and
 * also sees messenger calls.
 */
internal class ActiveCallDetector @Inject constructor(
    @ApplicationContext context: Context,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)

    val isCallActive: Flow<Boolean>
        get() {
            val modes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modeChanges() else polledModes()
            return modes.map(::isCallMode).distinctUntilChanged()
        }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun modeChanges(): Flow<Int> = callbackFlow {
        val listener = AudioManager.OnModeChangedListener { mode -> trySend(mode) }
        audioManager.addOnModeChangedListener(Runnable::run, listener)
        trySend(audioManager.mode)
        awaitClose { audioManager.removeOnModeChangedListener(listener) }
    }

    // Before API 31 there is no mode-change callback
    private fun polledModes(): Flow<Int> = flow {
        while (true) {
            emit(audioManager.mode)
            delay(1.seconds)
        }
    }.flowOn(dispatchers.io)

    @Suppress("InlinedApi")
    private fun isCallMode(mode: Int): Boolean = when (mode) {
        AudioManager.MODE_RINGTONE,
        AudioManager.MODE_IN_CALL,
        AudioManager.MODE_IN_COMMUNICATION,
        AudioManager.MODE_CALL_SCREENING,
        AudioManager.MODE_CALL_REDIRECT,
        AudioManager.MODE_COMMUNICATION_REDIRECT,
        -> true
        else -> false
    }
}