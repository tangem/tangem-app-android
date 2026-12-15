package com.tangem.domain.txhistory.models

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.io.File

/** Where the loading of the history for the CSV export of a wallet stands. It is stored as it is, as JSON */
@Serializable
sealed interface CsvHistoryLoadState {

    /** No loading has been started since the wallet appeared */
    @Serializable
    @SerialName("not_started")
    data object NotStarted : CsvHistoryLoadState

    /**
     * The loading is running, or it is waiting for the app to come back to the screen, or it was interrupted and a new
     * start goes on from where it stopped.
     *
     * @property userWalletId the wallet whose history is being loaded
     * @property source which button started it; a state stored without it reads as [CsvExportSource.Upload]
     */
    @Serializable
    @SerialName("in_progress")
    data class InProgress(
        val userWalletId: UserWalletId,
        val source: CsvExportSource = CsvExportSource.Upload,
    ) : CsvHistoryLoadState

    /**
     * The history could not be loaded at all: every address failed on every try. A new start goes on from where each
     * of them stopped.
     *
     * @property userWalletId the wallet whose history was being loaded
     */
    @Serializable
    @SerialName("failed")
    data class Failed(val userWalletId: UserWalletId) : CsvHistoryLoadState

    /**

     *
     * @property userWalletId the wallet the report is made for
     * @property file the CSV report; it lies in the private storage of the app, so other apps get it through a
     * `FileProvider`, not as a plain file URI

     */
    @Serializable
    @SerialName("completed")
    data class Completed(
        val userWalletId: UserWalletId,
        @Serializable(with = ReportFileSerializer::class) val file: File,
        val completedAtMillis: Long,
    ) : CsvHistoryLoadState
}

/** A report file is stored as its path */
internal object ReportFileSerializer : KSerializer<File> {

    override val descriptor = PrimitiveSerialDescriptor("ReportFile", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: File) = encoder.encodeString(value.absolutePath)

    override fun deserialize(decoder: Decoder): File = File(decoder.decodeString())
}