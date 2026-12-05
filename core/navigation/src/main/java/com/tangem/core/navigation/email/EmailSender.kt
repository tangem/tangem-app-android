package com.tangem.core.navigation.email

import arrow.core.Either
import java.io.File

/**
 * Email sender
 *
[REDACTED_AUTHOR]
 */
interface EmailSender {

    /** Send [email], or return [NoEmailApp] if no installed app can send it */
    fun send(email: Email): Either<NoEmailApp, Unit>

    data class Email(
        val address: String,
        val subject: String,
        val message: String,
        val attachment: File? = null,
    )

    data object NoEmailApp
}