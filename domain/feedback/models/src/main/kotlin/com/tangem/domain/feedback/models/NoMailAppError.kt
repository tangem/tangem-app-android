package com.tangem.domain.feedback.models

import java.io.File

data class NoMailAppError(val address: String, val attachment: File?)