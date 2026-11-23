package com.tangem.domain.feedback.models

import com.tangem.domain.models.wallet.UserWalletId

interface SupportChatInfoProvider {

    /**
     * @param subject what the chat is about, as the opening screen passed it, e.g. a failed tx id
     * @return the block as `key: value` lines, read at the moment the logs are attached
     */
    suspend fun getInfo(userWalletId: UserWalletId, subject: String?): String
}