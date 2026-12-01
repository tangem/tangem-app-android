package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.joda.time.LocalDate
import org.joda.time.format.DateTimeFormat
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ReferralResponse(
    @Json(name = "conditions") val conditions: Conditions,
    @Json(name = "referral") val referral: Referral?,
    @Json(name = "expectedAwards") val expectedAwards: ExpectedAwards?,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Conditions(
        @Json(name = "discount") val discount: Discount,
        @Json(name = "awards") val awards: List<Award>,
        @Json(name = "tosLink") val tosLink: String,
    ) {

        @Serializable
        @JsonClass(generateAdapter = true)
        data class Discount(
            @Json(name = "amount") val amount: Int,
            @SerialName("type") @Json(name = "type") val discountType: String,
        )

        @Serializable
        @JsonClass(generateAdapter = true)
        data class Award(
            @Json(name = "amount") val amount: Int,
            @Json(name = "token") val token: Token,
        ) {

            @Serializable
            @JsonClass(generateAdapter = true)
            data class Token(
                @Json(name = "id") val id: String,
                @Json(name = "name") val name: String,
                @Json(name = "symbol") val symbol: String,
                @Json(name = "networkId") val networkId: String,
                @Json(name = "contractAddress") val contractAddress: String?,
                @Json(name = "decimalCount") val decimalCount: Int?,
            )
        }
    }

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Referral(
        @Json(name = "shareLink") val shareLink: String,
        @Json(name = "address") val address: String,
        @SerialName("promoCode") @Json(name = "promoCode") val promocode: String,
        @Json(name = "walletsPurchased") val walletsPurchased: Int,
        @Json(name = "termsAcceptedAt") val termsAcceptedAt: String?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class ExpectedAwards(
        @Json(name = "numberOfWallets") val numberOfWallets: Int,
        @Json(name = "list") val list: List<AwardItem>,
    ) {

        @Serializable
        @JsonClass(generateAdapter = true)
        data class AwardItem(
            @Json(name = "currency") val currency: String,
            @Serializable(with = PaymentDateSerializer::class)
            @Json(name = "paymentDate")
            val paymentDate: LocalDate,
            @Json(name = "amount") val amount: Int,
        )
    }
}

internal object PaymentDateSerializer : KSerializer<LocalDate> {

    private val formatter = DateTimeFormat.forPattern("yyyy-MM-dd")

    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("PaymentDate", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: LocalDate) {
        encoder.encodeString(formatter.print(value))
    }

    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString(), formatter)
}