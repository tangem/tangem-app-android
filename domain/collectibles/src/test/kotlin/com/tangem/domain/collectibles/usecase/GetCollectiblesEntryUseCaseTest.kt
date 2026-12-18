package com.tangem.domain.collectibles.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.collectibles.account.derivation.CollectiblesOwnerDeriver
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase.Entry
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coVerifyOrder
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlin.time.Duration.Companion.seconds

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetCollectiblesEntryUseCaseTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier = mockk()
    private val collectiblesAccountRepository: CollectiblesAccountRepository = mockk()
    private val collectiblesOwnerDeriver: CollectiblesOwnerDeriver = mockk()

    private val useCase = GetCollectiblesEntryUseCase(
        userWalletsListRepository = userWalletsListRepository,
        collectiblesAccountStatusSupplier = collectiblesAccountStatusSupplier,
        collectiblesAccountRepository = collectiblesAccountRepository,
        collectiblesOwnerDeriver = collectiblesOwnerDeriver,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            userWalletsListRepository,
            collectiblesAccountStatusSupplier,
            collectiblesAccountRepository,
            collectiblesOwnerDeriver,
        )
        coEvery { collectiblesAccountRepository.awaitAccountsDocument(any()) } just Runs
        every { collectiblesOwnerDeriver.canDeriveOwner(any()) } returns true
        every { collectiblesAccountRepository.getStatus(any()) } returns flowOf(null)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN wallets and a preferred wallet WHEN invoked THEN returns the entry`(model: EntryModel) = runTest {
        // Arrange
        val userWallets = model.wallets.map { spec ->
            spec.toUserWallet().also { every { collectiblesOwnerDeriver.canDeriveOwner(it) } returns spec.canDeriveOwner }
        }
        coEvery { userWalletsListRepository.userWalletsSync() } returns userWallets
        model.wallets.forEach { wallet ->
            val statuses = if (wallet.isVaultBeingRead) {
                flowOf(CollectiblesAccountStatusValue.Loading, wallet.status)
            } else {
                flowOf(wallet.status)
            }
            every { collectiblesAccountStatusSupplier(wallet.id) } returns statuses
        }

        // Act
        val actual = useCase(preferredWalletId = model.preferredWalletId)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN a just-added wallet WHEN invoked THEN the status is read once its accounts document is in`() = runTest {
        // Arrange
        stubSingleWallet()
        every { collectiblesAccountStatusSupplier(WALLET_A) } returns
            flowOf(CollectiblesAccountStatusValue.MissedDerivation)

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(Entry.None)
        coVerifyOrder {
            collectiblesAccountRepository.awaitAccountsDocument(WALLET_A)
            collectiblesAccountStatusSupplier(WALLET_A)
        }
    }

    @Test
    fun `GIVEN the document never arrives WHEN invoked THEN the status read so far is used`() = runTest {
        // Arrange
        stubSingleWallet()
        coEvery { collectiblesAccountRepository.awaitAccountsDocument(WALLET_A) } coAnswers { awaitCancellation() }
        every { collectiblesAccountStatusSupplier(WALLET_A) } returns
            MutableStateFlow(CollectiblesAccountStatusValue.NotOnboarded)

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(onboarding(WALLET_A))
    }

    @Test
    fun `GIVEN the document arrives after 6 seconds WHEN invoked THEN the status read after it is used`() = runTest {
        // Arrange
        stubSingleWallet()
        val statuses = MutableStateFlow<CollectiblesAccountStatusValue>(CollectiblesAccountStatusValue.NotOnboarded)
        coEvery { collectiblesAccountRepository.awaitAccountsDocument(WALLET_A) } coAnswers {
            delay(6.seconds)
            statuses.value = ONBOARDED
        }
        every { collectiblesAccountStatusSupplier(WALLET_A) } returns statuses

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(main(WALLET_A))
    }

    @Test
    fun `GIVEN an account whose status stays loading WHEN invoked THEN its main screen opens`() = runTest {
        // Arrange
        stubSingleWallet()
        every { collectiblesAccountStatusSupplier(WALLET_A) } returns
            MutableStateFlow(CollectiblesAccountStatusValue.Loading)

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(main(WALLET_A))
    }

    @Test
    fun `GIVEN a recorded account whose balance is still loading WHEN invoked THEN its main screen opens at once`() =
        runTest {
            // Arrange
            stubSingleWallet()
            every { collectiblesAccountStatusSupplier(WALLET_A) } returns
                MutableStateFlow(CollectiblesAccountStatusValue.Loading)
            every { collectiblesAccountRepository.getStatus(WALLET_A) } returns flowOf(ONBOARDED)

            // Act
            val actual = useCase()

            // Assert
            assertThat(actual).isEqualTo(main(WALLET_A))
            assertThat(testScheduler.currentTime).isEqualTo(0)
        }

    @Test
    fun `GIVEN an account only the backend lists WHEN its vault turns out missing THEN onboarding opens`() = runTest {
        // Arrange
        stubSingleWallet()
        every { collectiblesAccountStatusSupplier(WALLET_A) } returns
            flowOf(CollectiblesAccountStatusValue.Loading, CollectiblesAccountStatusValue.NotOnboarded)
        every { collectiblesAccountRepository.getStatus(WALLET_A) } returns
            flowOf(null, CollectiblesAccountStatusValue.NotOnboarded)

        // Act
        val actual = useCase()

        // Assert
        assertThat(actual).isEqualTo(onboarding(WALLET_A))
    }

    private fun stubSingleWallet() {
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(WalletSpec(id = WALLET_A).toUserWallet())
    }

    private fun provideTestModels() = listOf(
        EntryModel(
            name = "no wallets",
            wallets = emptyList(),
            expected = Entry.None,
        ),
        EntryModel(
            name = "only a locked wallet with an account",
            wallets = listOf(WalletSpec(id = WALLET_A, isLocked = true, status = ONBOARDED)),
            expected = Entry.None,
        ),
        EntryModel(
            name = "only a single-currency wallet",
            wallets = listOf(WalletSpec(id = WALLET_A, isMultiCurrency = false)),
            expected = Entry.None,
        ),
        EntryModel(
            name = "only a wallet that cannot hold the owner key",
            wallets = listOf(WalletSpec(id = WALLET_A, canDeriveOwner = false, status = ONBOARDED)),
            expected = Entry.None,
        ),
        EntryModel(
            name = "a wallet that cannot hold the owner key and an eligible one",
            wallets = listOf(WalletSpec(id = WALLET_A, canDeriveOwner = false), WalletSpec(id = WALLET_B)),
            expected = Entry.Open(userWalletId = WALLET_B, isOnboardingRequired = true),
        ),
        EntryModel(
            name = "the only eligible wallet awaits the address sync",
            wallets = listOf(WalletSpec(id = WALLET_A, status = CollectiblesAccountStatusValue.MissedDerivation)),
            expected = Entry.None,
        ),
        EntryModel(
            name = "one eligible wallet not onboarded",
            wallets = listOf(WalletSpec(id = WALLET_A)),
            expected = Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = true),
        ),
        EntryModel(
            name = "one eligible wallet onboarded",
            wallets = listOf(WalletSpec(id = WALLET_A, status = ONBOARDED)),
            expected = Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = false),
        ),
        EntryModel(
            name = "one eligible wallet awaiting the delegate update",
            wallets = listOf(
                WalletSpec(id = WALLET_A, status = CollectiblesAccountStatusValue.UpdateRequired(StatusSource.CACHE)),
            ),
            expected = Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = false),
        ),
        EntryModel(
            name = "the account is on a locked wallet and another wallet is unlocked",
            wallets = listOf(
                WalletSpec(id = WALLET_A, isLocked = true, status = ONBOARDED),
                WalletSpec(id = WALLET_B),
            ),
            expected = Entry.Open(userWalletId = WALLET_B, isOnboardingRequired = true),
        ),
        EntryModel(
            name = "several eligible wallets",
            wallets = listOf(WalletSpec(id = WALLET_A), WalletSpec(id = WALLET_B, status = ONBOARDED)),
            expected = Entry.ChooseWallet(options = listOf(onboarding(WALLET_A), main(WALLET_B))),
        ),
        EntryModel(
            name = "two eligible wallets, one awaiting the address sync",
            wallets = listOf(
                WalletSpec(id = WALLET_A, status = CollectiblesAccountStatusValue.MissedDerivation),
                WalletSpec(id = WALLET_B),
            ),
            expected = Entry.Open(userWalletId = WALLET_B, isOnboardingRequired = true),
        ),
        EntryModel(
            name = "three eligible wallets, one awaiting the address sync",
            wallets = listOf(
                WalletSpec(id = WALLET_A, status = CollectiblesAccountStatusValue.MissedDerivation),
                WalletSpec(id = WALLET_B),
                WalletSpec(id = WALLET_C, status = ONBOARDED),
            ),
            expected = Entry.ChooseWallet(options = listOf(onboarding(WALLET_B), main(WALLET_C))),
        ),
        EntryModel(
            name = "several eligible wallets and an enterable preferred one",
            wallets = listOf(WalletSpec(id = WALLET_A), WalletSpec(id = WALLET_B, status = ONBOARDED)),
            preferredWalletId = WALLET_B,
            expected = Entry.Open(userWalletId = WALLET_B, isOnboardingRequired = false),
        ),
        EntryModel(
            name = "several eligible wallets and an unknown preferred one",
            wallets = listOf(WalletSpec(id = WALLET_A), WalletSpec(id = WALLET_B)),
            preferredWalletId = WALLET_C,
            expected = Entry.ChooseWallet(options = listOf(onboarding(WALLET_A), onboarding(WALLET_B))),
        ),
        EntryModel(
            name = "several eligible wallets and a locked preferred one",
            wallets = listOf(
                WalletSpec(id = WALLET_A),
                WalletSpec(id = WALLET_B),
                WalletSpec(id = WALLET_C, isLocked = true, status = ONBOARDED),
            ),
            preferredWalletId = WALLET_C,
            expected = Entry.ChooseWallet(options = listOf(onboarding(WALLET_A), onboarding(WALLET_B))),
        ),
        EntryModel(
            name = "several eligible wallets and a preferred one awaiting the address sync",
            wallets = listOf(
                WalletSpec(id = WALLET_A),
                WalletSpec(id = WALLET_B, status = CollectiblesAccountStatusValue.MissedDerivation),
                WalletSpec(id = WALLET_C),
            ),
            preferredWalletId = WALLET_B,
            expected = Entry.ChooseWallet(options = listOf(onboarding(WALLET_A), onboarding(WALLET_C))),
        ),
        EntryModel(
            name = "the vault of a wallet without an account is still being read",
            wallets = listOf(WalletSpec(id = WALLET_A, isVaultBeingRead = true)),
            expected = Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = true),
        ),
        EntryModel(
            name = "the vault of an onboarded wallet is still being read",
            wallets = listOf(WalletSpec(id = WALLET_A, status = ONBOARDED, isVaultBeingRead = true)),
            expected = Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = false),
        ),
        EntryModel(
            name = "the vault of a wallet awaiting the address sync is still being read",
            wallets = listOf(
                WalletSpec(
                    id = WALLET_A,
                    status = CollectiblesAccountStatusValue.MissedDerivation,
                    isVaultBeingRead = true,
                ),
            ),
            expected = Entry.None,
        ),
        EntryModel(
            name = "one eligible wallet and an unknown preferred one",
            wallets = listOf(WalletSpec(id = WALLET_A)),
            preferredWalletId = WALLET_C,
            expected = Entry.Open(userWalletId = WALLET_A, isOnboardingRequired = true),
        ),
    )

    private fun onboarding(walletId: UserWalletId) = Entry.Open(userWalletId = walletId, isOnboardingRequired = true)

    private fun main(walletId: UserWalletId) = Entry.Open(userWalletId = walletId, isOnboardingRequired = false)

    private fun WalletSpec.toUserWallet(): UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns id
        every { this@mockk.isLocked } returns this@toUserWallet.isLocked
        every { this@mockk.isMultiCurrency } returns this@toUserWallet.isMultiCurrency
    }

    data class WalletSpec(
        val id: UserWalletId,
        val isLocked: Boolean = false,
        val isMultiCurrency: Boolean = true,
        val canDeriveOwner: Boolean = true,
        val status: CollectiblesAccountStatusValue = CollectiblesAccountStatusValue.NotOnboarded,
        val isVaultBeingRead: Boolean = false,
    )

    data class EntryModel(
        val name: String,
        val wallets: List<WalletSpec>,
        val preferredWalletId: UserWalletId? = null,
        val expected: Entry,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val WALLET_A = UserWalletId("aa")
        val WALLET_B = UserWalletId("bb")
        val WALLET_C = UserWalletId("cc")
        val ONBOARDED = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.CACHE)
    }
}