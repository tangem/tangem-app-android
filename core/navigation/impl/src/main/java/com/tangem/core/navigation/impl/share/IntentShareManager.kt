package com.tangem.core.navigation.impl.share

import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.core.decompose.utils.withForegroundActivity
import com.tangem.core.navigation.share.ShareManager
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class IntentShareManager @Inject constructor(
    private val foregroundActivityProvider: ForegroundActivityProvider,
) : ShareManager {

    override val sharedTexts: SharedFlow<String>
        field = MutableSharedFlow<String>(extraBufferCapacity = 1)

    override fun shareText(text: String) {
        foregroundActivityProvider.withForegroundActivity { activity ->
            activity.startActivity(Intent.createChooser(sendIntent(text), null))
        }
    }

    override fun shareTrackedText(text: String) {
        foregroundActivityProvider.withForegroundActivity { activity ->
            val chooser = Intent.createChooser(
                sendIntent(text),
                null,
                shareResultSender(context = activity, text = text).intentSender,
            )
            activity.startActivity(chooser)
        }
    }

    override fun shareFile(file: File, mimeType: String) {
        foregroundActivityProvider.withForegroundActivity { activity ->
            runCatching {
                val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.provider", file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                activity.startActivity(Intent.createChooser(intent, null))
            }.onFailure { TangemLogger.e("Failed to share file ${file.name}", it) }
        }
    }

    /** Called by [ShareResultReceiver] once the user picks where to send [text] */
    fun onShareTargetChosen(text: String) {
        sharedTexts.tryEmit(text)
    }

    private fun sendIntent(text: String): Intent = Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_TEXT, text)
        type = "text/plain"
    }

    /**
     * One share sheet is open at a time, so one request code serves every share and [PendingIntent.FLAG_UPDATE_CURRENT]
     * puts the latest text in. The chooser fills in the picked target, so the intent stays mutable from Android 12 on.
     */
    private fun shareResultSender(context: Context, text: String): PendingIntent {
        val mutableFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

        return PendingIntent.getBroadcast(
            context,
            SHARE_RESULT_REQUEST_CODE,
            ShareResultReceiver.intent(context = context, text = text),
            PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
        )
    }

    private companion object {
        const val SHARE_RESULT_REQUEST_CODE = 0
    }
}