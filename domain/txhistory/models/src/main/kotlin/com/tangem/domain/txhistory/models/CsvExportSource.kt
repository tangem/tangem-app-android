package com.tangem.domain.txhistory.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Which button started the export, it is kept with the loading so that the loading that goes on after a kill knows it */
@Serializable
enum class CsvExportSource {

    /** The export of the wallet that was not exported yet */
    @SerialName("upload")
    Upload,

    /** An export that follows another one of the wallet, a finished one or a failed one: it begins anew or goes on */
    @SerialName("export_again")
    ExportAgain,
}