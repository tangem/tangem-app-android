package com.tangem.domain.feedback.repository

import arrow.core.Either
import com.tangem.domain.feedback.models.*
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWalletId
import java.io.File

interface FeedbackRepository {

    suspend fun getUserWalletMetaInfo(userWalletId: UserWalletId): WalletMetaInfo

    fun getUserWalletMetaInfo(scanResponse: ScanResponse): WalletMetaInfo

    fun getUserWalletsInfo(userWalletId: UserWalletId?): UserWalletsInfo

    suspend fun getBlockchainInfoList(userWalletId: UserWalletId): List<BlockchainInfo>

    fun getPhoneInfo(): PhoneInfo

    suspend fun getBlockchainInfo(userWalletId: UserWalletId, networkId: Network.ID): BlockchainInfo?

    fun saveBlockchainErrorInfo(error: BlockchainErrorInfo)

    fun getBlockchainErrorInfo(userWalletId: UserWalletId): BlockchainErrorInfo?

    fun getLogFile(): File?

    suspend fun getZipLogFile(infoLogs: String? = null, includeAppLog: Boolean = true): File?

    fun sendEmail(feedbackEmail: FeedbackEmail): Either<NoMailAppError, Unit>
}