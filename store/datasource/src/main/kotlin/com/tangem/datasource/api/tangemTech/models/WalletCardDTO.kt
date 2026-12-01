package com.tangem.datasource.api.tangemTech.models

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.StrictEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Card of a wallet with its backup state.
 *
 * @property cardId         card identifier
 * @property cardPublicKey  public key of the card
 * @property role           role of the card within the wallet, omitted when it is not known for certain
 * @property backupStatus   backup state of the card

 *                          e.g. `["secp256k1", "ed25519"]`. May be empty
 * @property errorCode      code of the error received while performing a card command, if any
 * @property errorMessage   text of the error received while performing a card command, if any
 */
@Serializable
@JsonClass(generateAdapter = true)
data class WalletCardDTO(
    @Json(name = "cardId") val cardId: String,
    @Json(name = "cardPublicKey") val cardPublicKey: String,
    @Json(name = "role") val role: Role? = null,
    @Json(name = "backupStatus") val backupStatus: BackupStatus,
    @Json(name = "curves") val curves: List<String>,
    @Json(name = "errorCode") val errorCode: String? = null,
    @Json(name = "errorMessage") val errorMessage: String? = null,
) {

    /** Role of a card within the wallet */
    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = Role.Serializer::class)
    @JsonClass(generateAdapter = false)
    enum class Role {
        @SerialName("primary")
        @Json(name = "primary")
        PRIMARY,

        @SerialName("backup1")
        @Json(name = "backup1")
        BACKUP_1,

        @SerialName("backup2")
        @Json(name = "backup2")
        BACKUP_2,
        ;

        object Serializer : StrictEnumSerializer<Role>(generatedSerializer())
    }

    /** Backup state of a card */
    @Serializable
    @JsonClass(generateAdapter = false)
    enum class BackupStatus {

        /** The card has not performed `LINK_PRIMARY_CARD` / `LINK_SECONDARY_CARDS` */
        @SerialName("noBackup")
        @Json(name = "noBackup")
        NO_BACKUP,

        /** `LINK_PRIMARY_CARD` / `LINK_SECONDARY_CARDS` are done, `READ_BACKUP_DATA` / `WRITE_BACKUP_DATA` are not */
        @SerialName("cardLinked")
        @Json(name = "cardLinked")
        CARD_LINKED,

        /** `READ_BACKUP_DATA` / `WRITE_BACKUP_DATA` completed successfully */
        @SerialName("active")
        @Json(name = "active")
        ACTIVE,
    }
}