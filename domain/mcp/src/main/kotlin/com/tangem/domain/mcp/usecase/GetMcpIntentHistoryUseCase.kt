package com.tangem.domain.mcp.usecase

import arrow.core.Either
import com.tangem.domain.mcp.models.McpIntentHistoryPage
import com.tangem.domain.mcp.repository.McpRepository
import com.tangem.domain.models.wallet.UserWalletId
import javax.inject.Inject

/** Reads one page of the intents of the agent session [McpRepository] filters on the service. */
class GetMcpIntentHistoryUseCase @Inject constructor(
    private val mcpRepository: McpRepository,
) {

    suspend operator fun invoke(
        walletId: UserWalletId,
        sessionId: String,
        page: Int,
    ): Either<Throwable, McpIntentHistoryPage> =
        mcpRepository.getIntentHistory(walletId = walletId, sessionId = sessionId, page = page, limit = PAGE_SIZE)

    private companion object {
        const val PAGE_SIZE = 20
    }
}