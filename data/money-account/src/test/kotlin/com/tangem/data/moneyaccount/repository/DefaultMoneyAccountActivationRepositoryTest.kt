package com.tangem.data.moneyaccount.repository

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.TangemSdkError
import com.tangem.common.extensions.ByteArrayKey
import com.tangem.crypto.hdWallet.DerivationPath
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.model.MoneyAccountActivationError
import com.tangem.domain.tangempay.datasource.TangemPayAuthDataSource
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.model.MoneyAccountActivationData
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials
import com.tangem.domain.tangempay.model.TangemPayAuthTokens
import com.tangem.domain.tangempay.model.TangemPayInitialCredentials
import com.tangem.domain.wallets.derivations.DerivationsRepository
import com.tangem.operations.derivation.ExtendedPublicKeysMap
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class DefaultMoneyAccountActivationRepositoryTest {

    private val authDataSource: TangemPayAuthDataSource = mockk()
    private val derivationsRepository: DerivationsRepository = mockk(relaxUnitFun = true)
    private val onboardingRepository: OnboardingRepository = mockk(relaxUnitFun = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val dispatchers = TestingCoroutineDispatcherProvider()

    private val repository = DefaultMoneyAccountActivationRepository(
        authDataSource = authDataSource,
        derivationsRepository = derivationsRepository,
        onboardingRepository = onboardingRepository,
        userWalletsListRepository = userWalletsListRepository,
        dispatchers = dispatchers,
    )

    private val userWalletId = UserWalletId("011")
    private val derivationPath = DerivationPath("m/44'/60'/999997'/0/0")
    private val userWallet: UserWallet = mockk { every { walletId } returns userWalletId }

    private val derivedKeys: Map<ByteArrayKey, ExtendedPublicKeysMap> = mapOf(
        ByteArrayKey(byteArrayOf(1, 2, 3)) to ExtendedPublicKeysMap(emptyMap()),
    )
    private val initialCredentials = TangemPayInitialCredentials(
        customerWalletAddress = "0xCW",
        authTokens = TangemPayAuthTokens(
            accessToken = "access",
            expiresAt = 1L,
            refreshToken = "refresh",
            refreshExpiresAt = 2L,
            idempotencyKey = "key",
        ),
    )
    private val activationData = MoneyAccountActivationData(
        address = "0xVA",
        signature = "0xSIG",
        derivedKeys = derivedKeys,
        initialCredentials = initialCredentials,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(authDataSource, derivationsRepository, onboardingRepository, userWalletsListRepository)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(userWallet))
    }

    @Test
    fun `GIVEN datasource returns data WHEN activate THEN derived keys persisted`() = runTest {
        // Arrange
        coEvery { authDataSource.produceMoneyAccountData(userWallet, derivationPath) } returns activationData.right()

        // Act
        repository.activateMoneyAccount(userWalletId, derivationPath)

        // Assert
        coVerify(exactly = 1) { derivationsRepository.storeDerivedKeys(userWalletId, derivedKeys) }
    }

    @Test
    fun `GIVEN datasource returns data WHEN activate THEN initial credentials persisted`() = runTest {
        // Arrange
        coEvery { authDataSource.produceMoneyAccountData(userWallet, derivationPath) } returns activationData.right()

        // Act
        repository.activateMoneyAccount(userWalletId, derivationPath)

        // Assert
        coVerify(exactly = 1) { onboardingRepository.storeInitialCredentials(userWalletId, initialCredentials) }
    }

    @Test
    fun `GIVEN datasource returns data WHEN activate THEN deposit credentials returned`() = runTest {
        // Arrange
        coEvery { authDataSource.produceMoneyAccountData(userWallet, derivationPath) } returns activationData.right()

        // Act
        val actual = repository.activateMoneyAccount(userWalletId, derivationPath)

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountDepositCredentials(address = "0xVA", signature = "0xSIG").right())
    }

    @Test
    fun `GIVEN datasource returns error WHEN activate THEN returns unknown error AND nothing persisted`() = runTest {
        // Arrange
        val cause = IllegalStateException("nope")
        coEvery { authDataSource.produceMoneyAccountData(userWallet, derivationPath) } returns cause.left()

        // Act
        val actual = repository.activateMoneyAccount(userWalletId, derivationPath)

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountActivationError.Unknown.left())
        coVerify(exactly = 0) { onboardingRepository.storeInitialCredentials(any(), any()) }
        coVerify(exactly = 0) { derivationsRepository.storeDerivedKeys(any(), any()) }
    }

    @Test
    fun `GIVEN signed data WHEN saving it fails THEN returns persistence failed error`() = runTest {
        // Arrange
        coEvery { authDataSource.produceMoneyAccountData(userWallet, derivationPath) } returns activationData.right()
        coEvery { derivationsRepository.storeDerivedKeys(userWalletId, derivedKeys) } throws
            IllegalStateException("disk full")

        // Act
        val actual = repository.activateMoneyAccount(userWalletId, derivationPath)

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountActivationError.PersistenceFailed.left())
    }

    @Test
    fun `GIVEN user cancelled signing WHEN activate THEN returns user cancelled error`() = runTest {
        // Arrange
        coEvery { authDataSource.produceMoneyAccountData(userWallet, derivationPath) } returns TangemSdkError.UserCancelled().left()

        // Act
        val actual = repository.activateMoneyAccount(userWalletId, derivationPath)

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountActivationError.UserCancelled.left())
    }
}