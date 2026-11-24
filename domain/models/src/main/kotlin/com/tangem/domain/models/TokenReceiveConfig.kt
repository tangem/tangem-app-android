package com.tangem.domain.models

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TokenReceiveConfig(
    @SerialName("shouldShowWarning") val shouldShowWarning: Boolean,
    @SerialName("cryptoCurrency") val cryptoCurrency: CryptoCurrency,
    @SerialName("userWalletId") val userWalletId: UserWalletId,
    @SerialName("showMemoDisclaimer") val shouldShowMemoDisclaimer: Boolean,
    @SerialName("receiveAddress") val receiveAddress: List<ReceiveAddressModel>,
    @SerialName("tokenReceiveNotification")
    val tokenReceiveNotification: List<TokenReceiveNotification> = emptyList(),
    @SerialName("asset") val asset: Asset = Asset.Currency,
    @SerialName("type") val type: TokenReceiveType = TokenReceiveType.Default,
    @SerialName("shouldShowCustomBadge") val shouldShowCustomBadge: Boolean = true,
    @SerialName("shouldShowReceiveHelper") val shouldShowReceiveHelper: Boolean = true,
)

@Serializable
data class ReceiveAddressModel(
    val displayType: DisplayType,
    val value: String,
) {
    enum class DisplayType {
        Default, Legacy, Ens, Dynamic,
    }
}

@Serializable
data class TokenReceiveNotification(
    val title: Int,
    val subtitle: Int,
    val formatArgs: List<String> = emptyList(),
    val isYieldSupplyNotification: Boolean = false,
)

enum class Asset {
    Currency, NFT
}

@Serializable
sealed class TokenReceiveType {

    /**
     * Default setting.
     * TokenReceiveComponent will use [CryptoCurrency] to get token icon and name
     */
    data object Default : TokenReceiveType()

    /**
     * Custom setting.
     * TokenReceiveComponent will use custom icon and name
     */
    data class Custom(
        val tokenIconUrl: String,
        val tokenName: String,
        val fallbackTint: Int,
        val fallbackBackground: Int,
    ) : TokenReceiveType()
}