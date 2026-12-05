package com.tangem.data.feedback

import arrow.core.Either
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.core.navigation.email.EmailSender
import com.tangem.data.feedback.converters.BlockchainInfoConverter
import com.tangem.data.feedback.converters.WalletMetaInfoConverter
import com.tangem.datasource.local.logs.AppLogsStore
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.domain.cloudbackup.repository.CloudBackupRepository
import com.tangem.domain.sociallogin.SocialLoginFeatureToggles
import com.tangem.domain.sociallogin.usecase.IsSocialBackupCompletedUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.feedback.models.*
import com.tangem.domain.feedback.repository.FeedbackRepository
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.utils.info.AppInfoProvider
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Implementation of [FeedbackRepository]
 *
 * @property appLogsStore app logs store
 * @property userWalletsListRepository repository for getting user wallets
 * @property walletManagersFacade wallet managers store
 * @property emailSender email sender
 * @property appInfoProvider app info provider
 *
[REDACTED_AUTHOR]
 */
@Suppress("LongParameterList")
internal class DefaultFeedbackRepository(
    private val appLogsStore: AppLogsStore,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val walletManagersFacade: WalletManagersFacade,
    private val emailSender: EmailSender,
    private val appInfoProvider: AppInfoProvider,
    private val cloudBackupRepository: CloudBackupRepository,
    private val isSocialBackupCompletedUseCase: IsSocialBackupCompletedUseCase,
    private val socialLoginFeatureToggles: SocialLoginFeatureToggles,
) : FeedbackRepository {

    private val blockchainsErrors = MutableStateFlow<Map<UserWalletId, BlockchainErrorInfo>>(emptyMap())

    override suspend fun getUserWalletMetaInfo(userWalletId: UserWalletId): WalletMetaInfo {
        val userWallet = getUserWalletById(userWalletId)
        return userWallet?.let { wallet ->
            val metaInfo = WalletMetaInfoConverter.convert(wallet)
            if (wallet is UserWallet.Hot) {
                val isCloudBackedUp = cloudBackupRepository.isBackedUp(wallet.walletId.stringValue)
                // while the feature is disabled the social line must not leak into the support email
                val isSocialBackedUp = if (socialLoginFeatureToggles.isSocialLoginEnabled) {
                    isSocialBackupCompletedUseCase(wallet.walletId)
                } else {
                    null
                }
                metaInfo.copy(
                    isHotWalletCloudBackedUp = isCloudBackedUp,
                    isHotWalletSocialBackedUp = isSocialBackedUp,
                )
            } else {
                metaInfo
            }
        } ?: WalletMetaInfo(userWalletId)
    }

    override fun getUserWalletMetaInfo(scanResponse: ScanResponse): WalletMetaInfo {
        return WalletMetaInfoConverter.convert(value = scanResponse)
    }

    override fun getUserWalletsInfo(userWalletId: UserWalletId?): UserWalletsInfo {
        return UserWalletsInfo(
            selectedUserWalletId = userWalletId?.stringValue ?: "card isn't activated",
            totalUserWallets = totalUserWallets(),
        )
    }

    override suspend fun getBlockchainInfoList(userWalletId: UserWalletId): List<BlockchainInfo> {
        return walletManagersFacade
            .getStoredWalletManagers(userWalletId = userWalletId)
            .map(BlockchainInfoConverter::convert)
    }

    override suspend fun getBlockchainInfo(userWalletId: UserWalletId, networkId: Network.ID): BlockchainInfo? {
        return walletManagersFacade
            .getStoredWalletManager(
                userWalletId = userWalletId,
                blockchain = networkId.toBlockchain(),
                derivationPath = networkId.derivationPath.value,
            )
            ?.let(BlockchainInfoConverter::convert)
    }

    override fun getPhoneInfo(): PhoneInfo {
        return PhoneInfo(
            phoneModel = appInfoProvider.device,
            osVersion = appInfoProvider.sdkVersion.toString(),
            appVersion = appInfoProvider.appVersion,
        )
    }

    override fun saveBlockchainErrorInfo(error: BlockchainErrorInfo) {
        val userWallet = userWalletsListRepository.selectedUserWallet.value ?: error("UserWallet is not selected")

        blockchainsErrors.update { map ->
            map.toMutableMap().apply {
                this[userWallet.walletId] = error
            }
        }
    }

    override fun getBlockchainErrorInfo(userWalletId: UserWalletId): BlockchainErrorInfo? {
        return blockchainsErrors.value[userWalletId].also {
            if (it == null) TangemLogger.e("Blockchain error info is null for $userWalletId")
        }
    }

    override fun getLogFile(): File? = appLogsStore.getFile()

    override suspend fun getZipLogFile(infoLogs: String?, includeAppLog: Boolean): File? {
        return appLogsStore.getZipFile(infoLogs = infoLogs, includeAppLog = includeAppLog)
    }

    override fun sendEmail(feedbackEmail: FeedbackEmail): Either<NoMailAppError, Unit> {
        return emailSender.send(
            email = EmailSender.Email(
                address = feedbackEmail.address,
                subject = feedbackEmail.subject,
                message = feedbackEmail.message,
                attachment = feedbackEmail.file,
            ),
        ).mapLeft { NoMailAppError(address = feedbackEmail.address, attachment = feedbackEmail.file) }
    }

    private suspend fun getUserWalletById(userWalletId: UserWalletId): UserWallet? {
        return userWalletsListRepository.userWalletsSync().find { it.walletId == userWalletId }
    }

    private fun totalUserWallets(): Int {
        return userWalletsListRepository.userWallets.value?.size ?: 0
    }
}