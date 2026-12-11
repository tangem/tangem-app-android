package com.tangem.tap.domain.userWalletList.repository

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.right
import com.tangem.common.*
import com.tangem.common.core.TangemSdkError
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.Basic
import com.tangem.core.analytics.utils.TrackingContextProxy
import com.tangem.core.res.R
import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.store.datasource.preferences.StorePreferencesKeys
import com.tangem.datasource.local.preferences.utils.getSyncOrDefault
import com.tangem.domain.appsflyer.usecase.ClearReferralInstallUseCase
import com.tangem.domain.common.wallets.MobileWalletOrigin
import com.tangem.domain.common.wallets.UserWalletSelectedHandler
import com.tangem.domain.common.wallets.UserWalletTransformAction
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.UserWalletsListRepository.LockMethod
import com.tangem.domain.common.wallets.hotWalletsCount
import com.tangem.domain.common.wallets.isHotWalletsLimitReached
import com.tangem.domain.common.wallets.error.*
import com.tangem.domain.hotwallet.repository.HotWalletRepository
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.isImported
import com.tangem.domain.models.wallet.isLocked
import com.tangem.domain.wallets.analytics.WalletSettingsAnalyticEvents
import com.tangem.domain.wallets.backup.SeenWalletCardReporter
import com.tangem.domain.wallets.builder.UserWalletIdBuilder
import com.tangem.domain.wallets.hot.HotWalletAccessCodeAttemptsRepository
import com.tangem.domain.wallets.hot.HotWalletPasswordRequester
import com.tangem.domain.wallets.registration.WalletRegistrationTrigger
import com.tangem.domain.wallets.usecase.GetCompletedBackupsUseCase
import com.tangem.domain.wallets.usecase.IsWalletBackedUpUseCase
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.sdk.api.TangemSdkManager
import com.tangem.tap.domain.userWalletList.model.UserWalletEncryptionKey
import com.tangem.tap.domain.userWalletList.utils.*
import com.tangem.utils.Provider
import com.tangem.utils.ProviderSuspend
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.extensions.addOrReplace
import com.tangem.utils.extensions.indexOfFirstOrNull
import com.tangem.utils.logging.TangemLogger
import dagger.Lazy
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Suppress("LongParameterList", "LargeClass")
internal class DefaultUserWalletsListRepository(
    private val publicInformationRepository: UserWalletsPublicInformationRepository,
    private val sensitiveInformationRepository: UserWalletsSensitiveInformationRepository,
    private val selectedUserWalletRepository: SelectedUserWalletRepository,
    private val passwordRequester: HotWalletPasswordRequester,
    private val userWalletEncryptionKeysRepository: UserWalletEncryptionKeysRepository,
    private val tangemSdkManagerProvider: Provider<TangemSdkManager>,
    private val savePersistentInformation: ProviderSuspend<Boolean>,
    private val appPreferencesStore: AppPreferencesStore,
    private val storePreferencesKeys: StorePreferencesKeys,
    private val hotWalletAccessCodeAttemptsRepository: HotWalletAccessCodeAttemptsRepository,
    private val tangemHotSdk: TangemHotSdk,
    private val trackingContextProxy: TrackingContextProxy,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val hotWalletRepository: HotWalletRepository,
    private val clearReferralInstallUseCase: ClearReferralInstallUseCase,
    private val userWalletSelectedHandler: Lazy<UserWalletSelectedHandler>,
    private val isWalletBackedUpUseCase: IsWalletBackedUpUseCase,
    private val getCompletedBackupsUseCase: GetCompletedBackupsUseCase,
    private val walletRegistrationTrigger: Lazy<WalletRegistrationTrigger>,
    private val seenWalletCardReporter: Lazy<SeenWalletCardReporter>,
) : UserWalletsListRepository {

    override val userWallets = MutableStateFlow<List<UserWallet>?>(null)
    override val selectedUserWallet = MutableStateFlow<UserWallet?>(null)

    private val mutex = Mutex()

    override suspend fun load() {
        mutex.withLock {
            if (userWallets.value != null) return

            if (savePersistentInformation().not()) {
                // If we don't save persistent information, we don't need to load user wallets
                // and we should clear any existing data
                clearPersistentData()
                updateWallets { emptyList() }
                return
            }

            val unsecuredEncryptionKeys = userWalletEncryptionKeysRepository.getAllUnsecured()

            publicInformationRepository.getAll()
                .map { it.toUserWallets() }
                .flatMap { wallets ->
                    sensitiveInformationRepository.getAll(unsecuredEncryptionKeys)
                        .map { wallets.updateWith(it) }
                }
                .doOnSuccess { loadedWallets ->
                    // Before publishing: a save racing the backfill must not take the first-wallet slot
                    loadedWallets.firstOrNull { it is UserWallet.Hot }?.let { rememberFirstMobileWallet(it.walletId) }
                    val selectedUserWalletId = selectedUserWalletRepository.get()
                    val initialSelection = loadedWallets.firstOrNull { it.walletId == selectedUserWalletId }
                        ?: loadedWallets.firstOrNull()?.also {
                            selectedUserWalletRepository.set(it.walletId)
                        }
                    setSelectedUserWallet(initialSelection)
                    userWallets.value = loadedWallets
                }
        }
    }

    override suspend fun userWalletsSync(): List<UserWallet> {
        load()
        return requireNotNull(userWallets.value) {
            "This should never happen"
        }
    }

    override suspend fun selectedUserWalletSync(): UserWallet? {
        load()
        return selectedUserWallet.value
    }

    override suspend fun select(userWalletId: UserWalletId): Either<SelectWalletError, UserWallet> = either {
        val userWallet = userWallets.value?.find { it.walletId == userWalletId }
            ?: raise(SelectWalletError.UnableToSelectUserWallet)
        selectedUserWalletRepository.set(userWalletId)
        setSelectedUserWallet(userWallet)
        userWallet
    }

    override suspend fun saveWithoutLock(
        userWallet: UserWallet,
        canOverride: Boolean,
        mobileWalletOrigin: MobileWalletOrigin,
    ): Either<SaveWalletError, UserWallet> = either {
        if (canOverride.not() && userWallets.value?.any { it.walletId == userWallet.walletId } == true) {
            // the wallet was rebuilt from a fresh scan — reconcile the stored card state before rejecting
            (userWallet as? UserWallet.Cold)?.let { refreshStoredCardState(scanResponse = it.scanResponse) }
            raise(SaveWalletError.WalletAlreadySaved(messageId = R.string.user_wallet_list_error_wallet_already_saved))
        }

        if (isHotWalletsLimitReachedFor(userWallet)) raise(SaveWalletError.HotWalletsLimitReached(messageId = null))

        val isFirstWallet = userWallets.value?.isEmpty() == true

        if (savePersistentInformation()) {
            publicInformationRepository.save(userWallet, canOverride)
            if (userWallet.isLocked.not()) {
                sensitiveInformationRepository.save(userWallet, userWallet.encryptionKey)
            }
        }

        val oldUserWallet = userWalletsSync().find { it.walletId == userWallet.walletId }

        if (oldUserWallet != null) {
            checkForUpgradeAndDeleteHotWalletIfNeeded(
                newUserWallet = userWallet,
                oldUserWallet = oldUserWallet,
            )
        }

        // update the userWallets state and add if it doesn't exist
        updateWallets { currentWallets ->
            val wallets = currentWallets.orEmpty()
            wallets.addOrReplace(userWallet) { it.walletId == userWallet.walletId }
        }

        if (oldUserWallet == null && userWallet is UserWallet.Hot) {
            rememberFirstMobileWallet(userWallet.walletId)
            // A newly added hot wallet is registered with the Tangem Auth Service right away, while its
            // unlock context is fresh (fire-and-forget, idempotent per walletId).
            walletRegistrationTrigger.get().onMobileWalletCreated(userWallet, mobileWalletOrigin)
        }

        if (oldUserWallet == null && userWallet is UserWallet.Cold) {
            seenWalletCardReporter.get().report(userWallet = userWallet, isNewWallet = true)
        }

        if (isFirstWallet) {
            onFirstWalletCreated()
        }

        // update the selectedUserWallet state if it is the only wallet
        if (userWallets.value?.size == 1) {
            selectedUserWalletRepository.set(userWallet.walletId)
            setSelectedUserWallet(userWallet)
        }

        userWallet
    }

    override suspend fun setLock(
        userWalletId: UserWalletId,
        lockMethod: LockMethod,
        changeUnsecured: Boolean,
    ): Either<SetLockError, Unit> = either {
        val userWallet = userWallets.value?.find { it.walletId == userWalletId }
            ?: raise(SetLockError.UserWalletNotFound)

        val encryptionKey = userWallet.encryptionKey
            ?: raise(SetLockError.UserWalletLocked)

        runSuspendCatching {
            userWalletEncryptionKeysRepository.save(
                encryptionKey = UserWalletEncryptionKey(
                    walletId = userWalletId,
                    encryptionKey = encryptionKey,
                ),
                removeUnsecured = changeUnsecured,
                method = when (lockMethod) {
                    is LockMethod.AccessCode -> {
                        UserWalletEncryptionKeysRepository.EncryptionMethod.Password(lockMethod.accessCode)
                    }
                    LockMethod.Biometric -> {
                        UserWalletEncryptionKeysRepository.EncryptionMethod.Biometric
                    }
                    LockMethod.NoLock -> {
                        if (userWallet is UserWallet.Cold) {
                            raise(SetLockError.UserWalletNotFound)
                        }

                        UserWalletEncryptionKeysRepository.EncryptionMethod.Unsecured
                    }
                },
            )
        }.onFailure { raise(SetLockError.UnableToSetLock(it)) }
    }

    override suspend fun removeBiometricLock(userWalletId: UserWalletId) {
        userWalletEncryptionKeysRepository.removeBiometricKey(userWalletId)
    }

    override suspend fun delete(userWalletIds: List<UserWalletId>): Either<DeleteWalletError, Unit> = either {
        if (userWalletIds.isEmpty()) return Unit.right()

        publicInformationRepository.delete(userWalletIds)
            .doOnFailure {
                raise(DeleteWalletError.UnableToDelete)
            }
        sensitiveInformationRepository.delete(userWalletIds)
            .doOnFailure {
                raise(DeleteWalletError.UnableToDelete)
            }

        userWalletEncryptionKeysRepository.delete(userWalletIds)

        removeHotWalletsFromSDKAndRepos(userWalletIds)

        val currentWallets = userWallets.value
        val currentSelected = selectedUserWallet.value
        val updatedWallets = currentWallets?.filter { userWalletIds.contains(it.walletId).not() }
        val newSelected = if (currentSelected == null) {
            null
        } else {
            updatedWallets?.findAvailableUserWallet(
                currentWallets.indexOfFirstOrNull { it.walletId == currentSelected.walletId } ?: 0,
            )
        }

        if (currentSelected != null) {
            if (newSelected == null) {
                onAllWalletsDeleted()
            }
            selectedUserWalletRepository.set(newSelected?.walletId)
            setSelectedUserWallet(newSelected)
        }
        userWallets.value = updatedWallets

        if (updatedWallets?.isEmpty() == true) {
            trackingContextProxy.eraseContext()
        }
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    override suspend fun unlock(
        userWalletId: UserWalletId,
        unlockMethod: UserWalletsListRepository.UnlockMethod,
    ): Either<UnlockWalletError, Unit> = either {
        val userWallet = userWallets.value?.find { it.walletId == userWalletId }
            ?: raise(UnlockWalletError.UserWalletNotFound)

        if (userWallet.isLocked.not()) {
            raise(UnlockWalletError.AlreadyUnlocked)
        }

        when (unlockMethod) {
            UserWalletsListRepository.UnlockMethod.Biometric -> {
                unlockAllWallets().bind()
                trackSignInEvent(userWallet, AnalyticsParam.SignInType.Biometric)
                select(userWalletId)
            }
            UserWalletsListRepository.UnlockMethod.AccessCode -> {
                if (userWallet !is UserWallet.Hot) {
                    raise(UnlockWalletError.UnableToUnlock.Empty)
                }

                var accessCode: CharArray? = null
                val encryptionKey = requestPasswordRecursive(
                    hotWalletId = userWallet.hotWalletId,
                    block = { password ->
                        runSuspendCatching {
                            userWalletEncryptionKeysRepository.getEncryptedWithPassword(userWalletId, password)
                        }.onFailure { error ->
                            raise(UnlockWalletError.UnableToUnlock.RawException(error))
                        }.getOrNull()
                            ?.also { accessCode = password.copyOf() }
                    },
                    biometryFallback = {
                        unlock(userWalletId, UserWalletsListRepository.UnlockMethod.Biometric)
                    },
                ).bind()

                if (encryptionKey == null) {
                    return@either
                }

                removePasswordAttempts(userWallet)

                sensitiveInformationRepository.getAll(listOf(encryptionKey))
                    .doOnSuccess { sensitiveInfo ->
                        updateWallets { it?.updateWith(sensitiveInfo) }
                        trackSignInEvent(userWallet, AnalyticsParam.SignInType.AccessCode)
                        registerUnlockedMobileWallet(userWallet.walletId, accessCode)
                    }
                    .doOnFailure { error -> raise(UnlockWalletError.UnableToUnlock.RawException(error)) }
            }
            is UserWalletsListRepository.UnlockMethod.Scan -> {
                if (userWallet !is UserWallet.Cold) {
                    raise(UnlockWalletError.UnableToUnlock.Empty)
                }

                val scanResponse = unlockMethod.scanResponse ?: run {
                    val tangemSdkManager = tangemSdkManagerProvider()
                    val result = tangemSdkManager.scanProduct(
                        shouldCheckIsAlreadyActivated = false,
                        source = unlockMethod.source,
                    )
                    when (result) {
                        is CompletionResult.Failure -> raise(UnlockWalletError.UserCancelled)
                        is CompletionResult.Success -> result.data
                    }
                }

                val expectedId = UserWalletIdBuilder.scanResponse(scanResponse).build()

                if (expectedId != userWallet.walletId) {
                    raise(UnlockWalletError.ScannedCardWalletNotMatched)
                }

                refreshStoredCardState(scanResponse)

                val encryptionKey = UserWalletEncryptionKey(
                    walletId = userWallet.walletId,
                    encryptionKey = scanResponse.encryptionKey ?: raise(UnlockWalletError.UnableToUnlock.Empty),
                )

                sensitiveInformationRepository.getAll(listOf(encryptionKey))
                    .doOnSuccess { sensitiveInfo ->
                        updateWallets { wallets ->
                            wallets?.updateWith(walletIdToSensitiveInformation = sensitiveInfo)
                        }
                        trackSignInEvent(userWallet, AnalyticsParam.SignInType.Card)
                    }
                    .doOnFailure { error -> raise(UnlockWalletError.UnableToUnlock.RawException(error)) }
            }
        }
    }

    override suspend fun unlockAllWallets(): Either<UnlockWalletError, Unit> = either {
        val userWallets = userWalletsSync().filter { it.isLocked }

        if (userWallets.isEmpty()) {
            return@either
        }

        val biometricKeys = runSuspendCatching {
            userWalletEncryptionKeysRepository.getAllBiometric()
        }.getOrElse { exception ->
            catchBiometricException(exception)
        }

        val unsecuredKeys = userWalletEncryptionKeysRepository.getAllUnsecured()
        val allKeys = (biometricKeys + unsecuredKeys).distinct()
        val unlockedWalletsIds = allKeys.map { it.walletId }

        val unlockedWallets = unlockedWalletsIds.mapNotNull { id ->
            userWallets.firstOrNull { it.walletId == id }
        }

        // Remove all password attempts for unlocked hot wallets
        unlockedWallets.forEach {
            removePasswordAttempts(it)
        }

        // if we cant unlock any of the locked wallets, return error
        // (isLocked remains `true` here because we haven't updated the wallets yet)
        if (unlockedWallets.any { it.isLocked }.not()) {
            raise(UnlockWalletError.UnableToUnlock.Empty)
        }

        sensitiveInformationRepository.getAll(allKeys)
            .doOnSuccess { sensitiveInfo ->
                updateWallets { wallets -> wallets?.updateWith(sensitiveInfo) }
                selectedUserWallet.value?.let {
                    trackSignInEvent(it, AnalyticsParam.SignInType.Biometric)
                }
                registerUnlockedMobileWallets(unlockedWalletsIds)
            }
            .doOnFailure { error -> raise(UnlockWalletError.UnableToUnlock.RawException(error)) }
    }

    override suspend fun lockAllWallets(): Either<LockWalletsError, Unit> = either {
        val unsecuredWalletIds = userWalletEncryptionKeysRepository.getAllUnsecured().map { it.walletId }.toSet()

        if (unsecuredWalletIds.size == userWallets.value?.size) {
            raise(LockWalletsError.NothingToLock)
        }

        updateWallets { wallets ->
            wallets?.map { wallet ->
                if (wallet.walletId !in unsecuredWalletIds) {
                    wallet.lock()
                } else {
                    wallet
                }
            }
        }
    }

    override suspend fun clearPersistentData() {
        publicInformationRepository.clear()
        sensitiveInformationRepository.clear()
        userWalletEncryptionKeysRepository.clear()
    }

    override suspend fun hasSecuredWallets(): Boolean {
        val userWallets = userWalletsSync()
        val unsecuredWalletIds = userWalletEncryptionKeysRepository.getAllUnsecured().map { it.walletId }.toSet()
        return userWallets.any { it.walletId !in unsecuredWalletIds }
    }

    override suspend fun transform(action: UserWalletTransformAction) {
        val wallets = userWalletsSync()
        val walletsMap = wallets.associateBy { it.walletId }
        val transformedWallets = action.transform(wallets)
        val transformedWalletsMap = transformedWallets.associateBy { it.walletId }

        require(walletsMap.keys == transformedWalletsMap.keys) {
            "The transformation action must not change the set of wallet IDs." +
                "Original IDs: ${walletsMap.keys}, Transformed IDs: ${transformedWalletsMap.keys}"
        }

        updateWallets { transformedWallets }

        withContext(NonCancellable) {
            if (savePersistentInformation()) {
                publicInformationRepository.transform {
                    transformedWallets.map { wallet -> wallet.publicInformation }
                }

                val changedSensitiveInfoWallets = wallets.filter { wallet ->
                    val transformedWallet = transformedWalletsMap[wallet.walletId]
                    transformedWallet != null && transformedWallet.sensitiveInformation != wallet.sensitiveInformation
                }

                changedSensitiveInfoWallets.forEach { wallet ->
                    if (wallet.isLocked.not()) {
                        sensitiveInformationRepository.save(wallet, wallet.encryptionKey)
                    }

                    checkForUpgradeAndDeleteHotWalletIfNeeded(
                        newUserWallet = wallet,
                        oldUserWallet = walletsMap[wallet.walletId] ?: error("This should never happen"),
                    )
                }
            }
        }
    }

    /**
     * Refreshes the persisted card state of an already saved wallet from a freshly scanned card.
     *
     * Heals a stale backup status — e.g. when backup was finalized on another device or the app was
     * terminated before the post-backup update was persisted. A scan of the same physical card is
     * the ground truth and is applied as is. A scan of another card of the same wallet refreshes the
     * state too, except when the stored card is [CardDTO.BackupStatus.CardLinked] — its backup is in
     * progress, so the status is preserved until the same card is scanned again.
     */
    private suspend fun refreshStoredCardState(scanResponse: ScanResponse) {
        val walletId = UserWalletIdBuilder.scanResponse(scanResponse).build() ?: return
        val storedWallet = userWallets.value?.find { it.walletId == walletId } as? UserWallet.Cold ?: return

        // reported before the stored card is reconciled: a scan of another card of the wallet does not replace it
        seenWalletCardReporter.get().report(
            userWallet = storedWallet.copy(scanResponse = scanResponse),
            isNewWallet = false,
        )

        val storedCard = storedWallet.scanResponse.card
        val scannedCard = scanResponse.card

        val isUpToDate = storedCard.backupStatus == scannedCard.backupStatus &&
            storedCard.isAccessCodeSet == scannedCard.isAccessCodeSet
        if (isUpToDate) return

        // another card of the wallet must not override the stored card's in-progress backup state
        val isAnotherCard = storedCard.cardId != scannedCard.cardId
        val isBackupInProgress = storedCard.backupStatus is CardDTO.BackupStatus.CardLinked
        if (isAnotherCard && isBackupInProgress) return

        val updatedWallet = storedWallet.copy(
            scanResponse = storedWallet.scanResponse.copy(
                card = storedCard.copy(
                    backupStatus = scannedCard.backupStatus,
                    isAccessCodeSet = scannedCard.isAccessCodeSet,
                ),
            ),
        )

        if (savePersistentInformation()) {
            publicInformationRepository.save(updatedWallet, canOverride = true)
        }

        updateWallets { wallets ->
            wallets?.addOrReplace(updatedWallet) { it.walletId == walletId }
        }
    }

    private suspend fun checkForUpgradeAndDeleteHotWalletIfNeeded(
        newUserWallet: UserWallet,
        oldUserWallet: UserWallet,
    ) {
        if (newUserWallet.walletId == oldUserWallet.walletId &&
            oldUserWallet is UserWallet.Hot && newUserWallet is UserWallet.Cold
        ) {
            trackWalletUpgradeEvent()
            removeHotWalletsFromSDKAndRepos(walletIds = listOf(oldUserWallet.walletId))
            // When upgrading from Hot to Cold, if biometric lock is available, set it
            if (hasBiometry()) {
                setLock(newUserWallet.walletId, LockMethod.Biometric, changeUnsecured = true)
            }
            // Remove any encryption keys related to the old hot wallet
            userWalletEncryptionKeysRepository.removeEncryptedWithPasswordKey(oldUserWallet.walletId)
            userWalletEncryptionKeysRepository.removeUnsecuredKey(oldUserWallet.walletId)
        }
    }

    private suspend fun rememberFirstMobileWallet(userWalletId: UserWalletId) {
        runSuspendCatching { hotWalletRepository.rememberFirstMobileWallet(userWalletId) }
            .onFailure { TangemLogger.e("Unable to remember the first mobile wallet", it) }
    }

    private suspend fun removeHotWalletsFromSDKAndRepos(walletIds: List<UserWalletId>) {
        val hotWalletsToDelete = userWalletsSync()
            .filterIsInstance<UserWallet.Hot>()
            .filter { walletIds.contains(it.walletId) }

        hotWalletsToDelete.forEach { wallet ->
            hotWalletRepository.setAccessCodeSkipped(wallet.walletId, false) // In case the wallet is added again
            hotWalletRepository.setBalanceThresholdReached(wallet.walletId, isReached = false)
            tangemHotSdk.delete(wallet.hotWalletId)
        }
    }

    /**
     * Retries mobile registration for the now-unlocked hot wallets among [unlockedWalletIds]. Unlock
     * is the only point where Password/Biometry wallets gain a silent signing context, so a
     * registration that failed at creation is re-attempted here. Fire-and-forget, idempotent per wallet.
     */
    private fun registerUnlockedMobileWallets(unlockedWalletIds: Collection<UserWalletId>) {
        val unlockedHotWallets = userWallets.value
            ?.filterIsInstance<UserWallet.Hot>()
            ?.filter { it.walletId in unlockedWalletIds && !it.isLocked }
            .orEmpty()
        if (unlockedHotWallets.isNotEmpty()) {
            walletRegistrationTrigger.get().onMobileWalletsUnlocked(unlockedHotWallets)
        }
    }

    private fun registerUnlockedMobileWallet(unlockedWalletId: UserWalletId, accessCode: CharArray?) {
        if (accessCode == null) {
            registerUnlockedMobileWallets(listOf(unlockedWalletId))
            return
        }
        val unlockedHotWallet = userWallets.value
            ?.filterIsInstance<UserWallet.Hot>()
            ?.find { it.walletId == unlockedWalletId && !it.isLocked }
            ?: return
        walletRegistrationTrigger.get().onMobileWalletUnlockedWithAccessCode(
            userWallet = unlockedHotWallet,
            accessCode = HotAuth.Password(accessCode),
        )
    }

    private suspend fun requestPasswordRecursive(
        hotWalletId: HotWalletId,
        block: suspend (CharArray) -> UserWalletEncryptionKey?,
        biometryFallback: suspend () -> Either<UnlockWalletError, Unit>,
    ): Either<UnlockWalletError, UserWalletEncryptionKey?> {
        val attemptRequest = HotWalletPasswordRequester.AttemptRequest(
            hotWalletId = hotWalletId,
            isAuthMode = true, // In auth mode user wallet can be deleted after 30 failed attempts
            hasBiometry = hasBiometry(),
        )
        return when (val result = passwordRequester.requestPassword(attemptRequest)) {
            HotWalletPasswordRequester.Result.Dismiss -> {
                passwordRequester.dismiss()
                UnlockWalletError.UserCancelled.left()
            }
            is HotWalletPasswordRequester.Result.EnteredPassword -> {
                val decrypted = block(result.password.value)
                if (decrypted == null) {
                    passwordRequester.wrongPassword(attemptRequest)
                    // Too many wrong codes delete the wallet; re-requesting would dismiss another wallet's dialog
                    if (isHotWalletDeleted(hotWalletId)) {
                        UnlockWalletError.UserCancelled.left()
                    } else {
                        requestPasswordRecursive(hotWalletId, block, biometryFallback)
                    }
                } else {
                    passwordRequester.successfulAuthentication(attemptRequest)
                    passwordRequester.dismiss()
                    decrypted.right()
                }
            }
            HotWalletPasswordRequester.Result.UseBiometry -> {
                biometryFallback()
                    .onRight {
                        passwordRequester.successfulAuthentication(attemptRequest)
                        passwordRequester.dismiss()
                    }
                    .map { null }
            }
        }
    }

    private suspend fun isHotWalletDeleted(hotWalletId: HotWalletId): Boolean =
        userWalletsSync().none { it is UserWallet.Hot && it.hotWalletId == hotWalletId }

    private suspend fun removePasswordAttempts(userWallet: UserWallet) {
        if (userWallet is UserWallet.Hot) {
            hotWalletAccessCodeAttemptsRepository.resetAttempts(userWallet.hotWalletId)
        }
    }

    private suspend fun hasBiometry(): Boolean {
        val isBiometricAuthenticationUsed = appPreferencesStore.getSyncOrDefault(
            key = storePreferencesKeys.useBiometricAuthenticationKey,
            default = false,
        )

        return tangemSdkManagerProvider.invoke().canUseBiometry && isBiometricAuthenticationUsed
    }

    /**
     * Writes [userWallet] into [selectedUserWallet] and invokes [userWalletSelectedHandler] when
     * the selected [UserWalletId] actually changes. Same-id refreshes stay silent.
     */
    private suspend fun setSelectedUserWallet(userWallet: UserWallet?) {
        val previousId = selectedUserWallet.value?.walletId
        selectedUserWallet.value = userWallet
        if (userWallet != null && previousId != userWallet.walletId) {
            userWalletSelectedHandler.get().invoke(userWallet)
        }
    }

    private suspend fun isHotWalletsLimitReachedFor(userWallet: UserWallet): Boolean {
        if (userWallet !is UserWallet.Hot) return false

        val currentWallets = userWalletsSync()
        val isNewWallet = currentWallets.none { it.walletId == userWallet.walletId }
        return isNewWallet && currentWallets.isHotWalletsLimitReached()
    }

    private fun updateWallets(block: (List<UserWallet>?) -> List<UserWallet>?) {
        userWallets.update { wallets ->
            val updated = block(wallets)
            selectedUserWallet.update { currentSelected ->
                if (currentSelected == null) return@update null
                updated?.find { it.walletId == currentSelected.walletId }
            }
            updated
        }
    }

    private fun Raise<UnlockWalletError>.catchBiometricException(ex: Throwable): Nothing {
        val reason = when (ex) {
            is TangemSdkError.AuthenticationLockout ->
                UnlockWalletError.UnableToUnlock.Reason.BiometricsAuthenticationLockout(isPermanent = false)
            is TangemSdkError.AuthenticationPermanentLockout ->
                UnlockWalletError.UnableToUnlock.Reason.BiometricsAuthenticationLockout(isPermanent = true)
            is TangemSdkError.KeystoreInvalidated ->
                UnlockWalletError.UnableToUnlock.Reason.AllKeysInvalidated
            is TangemSdkError.AuthenticationUnavailable ->
                UnlockWalletError.UnableToUnlock.Reason.BiometricsAuthenticationDisabled

            is TangemSdkError.AuthenticationCanceled,
            is TangemSdkError.AuthenticationAlreadyInProgress,
            -> raise(UnlockWalletError.UserCancelled)

            else -> raise(UnlockWalletError.UnableToUnlock.RawException(ex))
        }

        raise(UnlockWalletError.UnableToUnlock.WithReason(reason))
    }

    /**
     * Find the nearest available wallet that can be selected
     *
     * Example:
     * Number with *n* is previous selected wallet with index [prevSelectedIndex].
     *
     * 1. [*1*, 2, 3, 4] => delete 1 => [2, 3, 4] => find and select => [*2*, 3, 4]
     * 2. [1, *2*, 3, 4] => delete 2 => [1, 3, 4] => find and select => [1, *3*, 4]
     * 3. [1, 2, *3*, 4] => delete 3 => [1, 2, 4] => find and select => [1, 2, *4*]
     * 4. [1, 2, 3, *4*] => delete 4 => [1, 2, 3] => find and select => [1, 2, *3*]
     *
     * @receiver list of user wallets without deleted wallet
     */
    private fun List<UserWallet>.findAvailableUserWallet(prevSelectedIndex: Int): UserWallet? {
        if (prevSelectedIndex == 0) return firstOrNull { !it.isLocked } ?: firstOrNull()

        if (prevSelectedIndex in indices && !this[prevSelectedIndex].isLocked) return this[prevSelectedIndex]

        for (offset in 1..size) {
            val rightIndex = prevSelectedIndex + offset
            if (rightIndex in indices && !this[rightIndex].isLocked) return this[rightIndex]

            val leftIndex = prevSelectedIndex - offset
            if (leftIndex in indices && !this[leftIndex].isLocked) return this[leftIndex]
        }

        return lastOrNull()
    }

    private suspend fun trackSignInEvent(userWallet: UserWallet, type: AnalyticsParam.SignInType) {
        trackingContextProxy.addContext(userWallet)
        analyticsEventHandler.send(
            event = Basic.SignedIn(
                signInType = type,
                walletsCount = userWallets.value?.size ?: 0,
                mobileWalletsCount = userWallets.value?.hotWalletsCount() ?: 0,
                isImported = userWallet.isImported(),
                isBackedUp = isWalletBackedUpUseCase(userWallet),
                completedBackups = getCompletedBackupsUseCase(userWallet),
            ),
        )
    }

    private fun trackWalletUpgradeEvent() {
        analyticsEventHandler.send(event = WalletSettingsAnalyticEvents.WalletUpgraded())
    }

    private suspend fun onFirstWalletCreated() {
        // reset the referral attribution (set from AF deeplink) after creating a new wallet
        clearReferralInstallUseCase()
    }

    private suspend fun onAllWalletsDeleted() {
        // reset the referral attribution (set from AF deeplink) after removing the last wallet
        clearReferralInstallUseCase()
        appPreferencesStore.editData { it.remove(storePreferencesKeys.usedeskClientIdKey) }
    }
}