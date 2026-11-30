package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.wallet.UserWallet
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = false)
enum class WalletType {
    @SerialName("card")
    @Json(name = "card")
    COLD,

    @SerialName("mobile")
    @Json(name = "mobile")
    HOT,
    ;

    companion object {

        fun from(userWallet: UserWallet?): WalletType? {
            return when (userWallet) {
                is UserWallet.Cold -> COLD
                is UserWallet.Hot -> HOT
                null -> null
            }
        }
    }
}