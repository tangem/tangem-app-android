package com.tangem.features.callprotection.impl.detector

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import androidx.annotation.RequiresApi
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Detects a phone or messenger call through the global audio mode: telephony sets [AudioManager.MODE_RINGTONE]
 * while an incoming call rings and [AudioManager.MODE_IN_CALL] once it is answered, VoIP apps (WhatsApp,
 * Telegram, …) set [AudioManager.MODE_IN_COMMUNICATION]. Unlike `TelephonyManager` it needs no permission and
 * also sees messenger calls.
 *
 * A messenger that rings without the system call UI (Telegram by default) plays its own ringtone and keeps the
 * mode [AudioManager.MODE_NORMAL] until the call is answered, so a playing ringtone also counts as a call.
 * A messenger ringing on a muted phone only vibrates and stays undetected until the call is answered.
 */
internal class ActiveCallDetector @Inject constructor(
    @ApplicationContext context: Context,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private val audioManager: AudioManager = context.getSystemService(AudioManager::class.java)

    @OptIn(ExperimentalCoroutinesApi::class)
    val isCallActive: Flow<Boolean>
        get() {
            val modes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) modeChanges() else polledModes()
            return combine(modes.map(::isCallMode), isRingtonePlaying()) { isCallMode, isRingtonePlaying ->
                isCallMode || isRingtonePlaying
            }
                .distinctUntilChanged()
                .transformLatest { isCallActive ->
                    // A messenger stops its ringtone a moment before it switches the mode on answer
                    if (!isCallActive) delay(CALL_END_GRACE_PERIOD)
                    emit(isCallActive)
                }
                .distinctUntilChanged()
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

    private fun isRingtonePlaying(): Flow<Boolean> = callbackFlow {
        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
                trySend(configs.any(::isRingtone))
            }
        }
        audioManager.registerAudioPlaybackCallback(callback, null)
        trySend(audioManager.activePlaybackConfigurations.any(::isRingtone))
        awaitClose { audioManager.unregisterAudioPlaybackCallback(callback) }
    }.distinctUntilChanged()

    private fun isRingtone(config: AudioPlaybackConfiguration): Boolean =
        config.audioAttributes.usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE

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

    private companion object {
        val CALL_END_GRACE_PERIOD = 1.seconds
    }
}