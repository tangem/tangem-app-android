package com.tangem.core.navigation.impl.email

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ShareCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.core.decompose.utils.ForegroundActivityProvider
import com.tangem.core.navigation.email.EmailSender
import com.tangem.utils.logging.TangemLogger

/**
 * Implementation of email sender for Android
 *
[REDACTED_AUTHOR]
 */
internal class AndroidEmailSender(
    private val messageTruncator: EmailMessageTruncator,
    private val foregroundActivityProvider: ForegroundActivityProvider,
) : EmailSender {

    override fun send(email: EmailSender.Email): Either<EmailSender.NoEmailApp, Unit> {
        val activity = foregroundActivityProvider.foregroundActivity

        if (activity == null) {
            TangemLogger.e("Foreground activity not found")
            return Unit.right()
        }

        val originalIntent = createEmailShareIntent(activity, email)
        val emailFilterIntent = Intent(Intent.ACTION_SENDTO, "mailto:".toUri())

        val packageManager = activity.packageManager
        val originalIntentResults = packageManager.queryIntentActivities(originalIntent, 0)
        val emailFilterIntentResults = packageManager.queryIntentActivities(emailFilterIntent, 0)

        val targetedIntents = originalIntentResults
            .filter { originalResult ->
                emailFilterIntentResults.any {
                    originalResult.activityInfo.packageName == it.activityInfo.packageName
                }
            }
            .map {
                createEmailShareIntent(activity, email).apply { setPackage(it.activityInfo.packageName) }
            }
            .toMutableList()

        if (targetedIntents.isEmpty()) {
            TangemLogger.e("No email app found")
            return EmailSender.NoEmailApp.left()
        }

        try {
            val chooserIntent = Intent.createChooser(targetedIntents.removeAt(0), "Send mail...").apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, targetedIntents.toTypedArray())
            }

            ContextCompat.startActivity(activity, chooserIntent, null)
        } catch (ex: Exception) {
            TangemLogger.e("Failed to send email: $ex")
        }

        return Unit.right()
    }

    private fun createEmailShareIntent(activity: AppCompatActivity, email: EmailSender.Email): Intent {
        val builder = ShareCompat.IntentBuilder(activity)
            .setType("message/rfc822")
            .setEmailTo(arrayOf(email.address))
            .setSubject(email.subject)
            .setText(messageTruncator.truncate(email.message))

        email.attachment?.let { file ->
            builder.setStream(
                FileProvider.getUriForFile(activity, "${activity.packageName}.provider", file),
            )
        }

        return builder.intent
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}