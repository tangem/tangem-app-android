package com.tangem.domain.walletconnect.model

import com.domain.blockaid.models.dapp.CheckDAppResult
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class WcSessionDTO(
    @SerialName("topic") val topic: String,
    @SerialName("walletId") val walletId: UserWalletId,
    @SerialName("accountId") val accountId: AccountId = AccountId.forMainCryptoPortfolio(walletId),
    @SerialName("url") val url: String?,
    @SerialName("securityStatus") val securityStatus: CheckDAppResult = CheckDAppResult.FAILED_TO_VERIFY,
    @SerialName("connectingTime") val connectingTime: Long? = null,
)

/**
 * keep in mind that [WcSessionDTO.topic] will be empty
 * you must associate it with SdkSession by [pairingTopic]
 */
@Serializable
data class WcPendingApprovalSessionDTO(
    @SerialName("pairingTopic") val pairingTopic: String,
    @SerialName("session") val session: WcSessionDTO,
    @SerialName("expiredTime") val expiredTime: Long,
)