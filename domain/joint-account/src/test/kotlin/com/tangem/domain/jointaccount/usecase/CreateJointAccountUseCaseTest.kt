package com.tangem.domain.jointaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.TangemSdkError
import com.tangem.domain.account.fetcher.SingleAccountListFetcher
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountConfig
import com.tangem.domain.jointaccount.model.JointAccountCreationError
import com.tangem.domain.jointaccount.model.JointAccountCreationPayload
import com.tangem.domain.jointaccount.model.JointAccountCreationResult
import com.tangem.domain.jointaccount.model.JointAccountFlowError
import com.tangem.domain.jointaccount.model.JointAccountSignInput
import com.tangem.domain.jointaccount.model.JointAccountSignResult
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.signing.JointAccountSigner
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.DerivationIndex
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CreateJointAccountUseCaseTest {

    private val repository: JointAccountRepository = mockk()
    private val signer: JointAccountSigner = mockk()
    private val fetcher: SingleJointAccountListFetcher = mockk()
    private val supplier: SingleJointAccountListSupplier = mockk()
    private val accountListFetcher: SingleAccountListFetcher = mockk()

    private val useCase = CreateJointAccountUseCase(
        repository = repository,
        signer = signer,
        fetcher = fetcher,
        supplier = supplier,
        accountListFetcher = accountListFetcher,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, signer, fetcher, supplier, accountListFetcher)
        coEvery { fetcher.invoke(params = any()) } returns Unit.right()
        coEvery { accountListFetcher.invoke(params = any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN backend accepts WHEN invoke THEN account returned and the list refreshed`() = runTest {
        // Arrange
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 3
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        val payloadSlot = slot<JointAccountCreationPayload>()
        coEvery {
            repository.create(userWalletId = WALLET_ID, payload = capture(payloadSlot), signature = SIGNATURE)
        } returns JointAccountCreationResult.Created(account = account())

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(account().right())
        // The index read before the tap is the one the payload declares — the backend matches them
        assertThat(payloadSlot.captured.creator.derivation).isEqualTo(3)
        assertThat(payloadSlot.captured.creator.address).isEqualTo(OWNER_ADDRESS)
        assertThat(payloadSlot.captured.creator.name).isEqualTo(CREATOR_NAME)
        assertThat(payloadSlot.captured.config).isEqualTo(config())
        coVerify(exactly = 1) { fetcher.invoke(params = SingleJointAccountListFetcher.Params(WALLET_ID)) }
        // The wallet screen reads the row from the accounts document, so it is refetched alongside
        coVerify(exactly = 1) { accountListFetcher.invoke(params = SingleAccountListFetcher.Params(WALLET_ID)) }
    }

    @Test
    fun `GIVEN index read WHEN sign THEN the same index goes into the sign input`() = runTest {
        // Arrange
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 7
        val inputSlot = slot<JointAccountSignInput>()
        coEvery { signer.sign(WALLET_ID, capture(inputSlot)) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.Created(account = account())

        // Act
        useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(inputSlot.captured.derivationIndex.value).isEqualTo(7)
    }

    @Test
    fun `GIVEN creator already registered WHEN invoke THEN own account is resolved from the list`() = runTest {
        // Arrange
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.CreatorAlreadyRegistered
        // The backend returns checksummed addresses; the comparison must not depend on the case
        val own = account(memberAddress = OWNER_ADDRESS.lowercase())
        every { supplier.invoke(userWalletId = WALLET_ID) } returns flowOf(listOf(otherAccount(), own))

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(own.right())
        // The list is refreshed first — the existing account may be missing from the cached copy
        coVerify(exactly = 1) { fetcher.invoke(params = SingleJointAccountListFetcher.Params(WALLET_ID)) }
        coVerify(exactly = 1) { accountListFetcher.invoke(params = SingleAccountListFetcher.Params(WALLET_ID)) }
    }

    @Test
    fun `GIVEN creator already registered but no such account WHEN invoke THEN ExistingAccountNotFound`() = runTest {
        // Arrange
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.CreatorAlreadyRegistered
        every { supplier.invoke(userWalletId = WALLET_ID) } returns flowOf(listOf(otherAccount()))

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountCreationError.ExistingAccountNotFound.left())
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN index taken by another account of the wallet WHEN invoke THEN IndexTakenByAnotherAccount`(
        existing: JointAccount,
    ) = runTest {
        // Arrange — the same index gives the same owner address, so the older account is found by the member too
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.CreatorAlreadyRegistered
        every { supplier.invoke(userWalletId = WALLET_ID) } returns flowOf(listOf(existing))

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountCreationError.IndexTakenByAnotherAccount.left())
    }

    private fun provideTestModels() = listOf(
        account().copy(membersCount = 2),
        account().copy(threshold = 3),
        account(memberName = "Bob"),
        // Joined under the same index: same composition and name, but this wallet did not create it
        account(memberRole = JointAccount.Role.MEMBER),
    )

    @Test
    fun `GIVEN refresh fails on conflict WHEN invoke THEN Failed and not ExistingAccountNotFound`() = runTest {
        // Arrange — on the conflict path the refresh is the only source of the existing account, so blaming the
        // data for a network problem would send the user chasing a non-existent account
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.CreatorAlreadyRegistered
        val cause = IllegalStateException("no network")
        coEvery { fetcher.invoke(params = any()) } returns cause.left()

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
        verify(inverse = true) { supplier.invoke(userWalletId = any()) }
    }

    @Test
    fun `GIVEN account list refetch fails on conflict WHEN invoke THEN own account is still resolved`() = runTest {
        // Arrange — the joint list is the source of the account; the document only feeds the wallet screen row
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.CreatorAlreadyRegistered
        coEvery { accountListFetcher.invoke(params = any()) } returns IllegalStateException("no network").left()
        val own = account()
        every { supplier.invoke(userWalletId = WALLET_ID) } returns flowOf(listOf(own))

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(own.right())
    }

    @Test
    fun `GIVEN refresh fails after creation WHEN invoke THEN the created account is still returned`() = runTest {
        // Arrange — the account is registered; failing here would push the user into a retry that can only conflict
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        val created = account()
        coEvery { repository.create(any(), any(), any()) } returns JointAccountCreationResult.Created(created)
        coEvery { fetcher.invoke(params = any()) } returns IllegalStateException("no network").left()

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(created.right())
    }

    @Test
    fun `GIVEN account list refetch fails after creation WHEN invoke THEN the created account is still returned`() =
        runTest {
            // Arrange — the row on the wallet screen is best-effort; the document catches up on the next fetch
            coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
            coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
            val created = account()
            coEvery { repository.create(any(), any(), any()) } returns JointAccountCreationResult.Created(created)
            coEvery { accountListFetcher.invoke(params = any()) } returns IllegalStateException("no network").left()

            // Act
            val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

            // Assert
            assertThat(actual).isEqualTo(created.right())
        }

    @Test
    fun `GIVEN card session dismissed WHEN invoke THEN UserCancelled and nothing is created`() = runTest {
        // Arrange
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns TangemSdkError.UserCancelled().left()

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.UserCancelled.left())
        coVerify(exactly = 0) { repository.create(any(), any(), any()) }
        coVerify(exactly = 0) { accountListFetcher.invoke(params = any()) }
    }

    @Test
    fun `GIVEN negative index from the backend WHEN invoke THEN typed error and the card is never asked`() =
        runTest {
            // Arrange
            coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns -1

            // Act
            val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

            // Assert
            // Broken backend data must not crash the app on a failed requirement
            val expected = JointAccountFlowError.InvalidDerivationIndex(
                cause = DerivationIndex.Error.NegativeDerivationIndex(derivationIndex = -1),
            )
            assertThat(actual).isEqualTo(expected.left())
            coVerify(exactly = 0) { signer.sign(any(), any()) }
        }

    @Test
    fun `GIVEN index request fails WHEN invoke THEN Failed and the card is never asked`() = runTest {
        // Arrange
        val cause = IllegalStateException("no network")
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } throws cause

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
        coVerify(exactly = 0) { signer.sign(any(), any()) }
    }

    @Test
    fun `GIVEN creation request fails WHEN invoke THEN Failed`() = runTest {
        // Arrange
        val cause = IllegalStateException("500")
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } throws cause
        coEvery { repository.getStoredJointAccounts(WALLET_ID) } returns listOf(account())

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
    }

    @Test
    fun `GIVEN creation is rejected and the wallet is at the limit WHEN invoke THEN AccountsLimitReached`() = runTest {
        // Arrange
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns
            JointAccountCreationResult.Rejected(cause = IllegalStateException("400"))
        coEvery { repository.getStoredJointAccounts(WALLET_ID) } returns List(size = 20) { account() }

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountCreationError.AccountsLimitReached.left())
        coVerify(exactly = 1) { fetcher.invoke(params = SingleJointAccountListFetcher.Params(WALLET_ID)) }
    }

    @Test
    fun `GIVEN creation is rejected below the limit WHEN invoke THEN Failed`() = runTest {
        // Arrange
        val cause = IllegalStateException("400")
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } returns JointAccountCreationResult.Rejected(cause = cause)
        coEvery { repository.getStoredJointAccounts(WALLET_ID) } returns listOf(account())

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
    }

    @Test
    fun `GIVEN creation is rejected and the refetch fails WHEN invoke THEN Failed despite a full stored list`() =
        runTest {
            // Arrange
            val cause = IllegalStateException("400")
            coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
            coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
            coEvery { repository.create(any(), any(), any()) } returns
                JointAccountCreationResult.Rejected(cause = cause)
            coEvery { fetcher.invoke(params = any()) } returns IllegalStateException("no network").left()
            coEvery { repository.getStoredJointAccounts(WALLET_ID) } returns List(size = 20) { account() }

            // Act
            val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

            // Assert
            assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
        }

    @Test
    fun `GIVEN creation request throws and the wallet is at the limit WHEN invoke THEN Failed`() = runTest {
        // Arrange — a lost answer of the request that created the 20th account must not read as the limit
        val cause = IllegalStateException("timeout")
        coEvery { repository.getFreeOwnerDerivationIndex(WALLET_ID) } returns 0
        coEvery { signer.sign(WALLET_ID, any()) } returns signResult().right()
        coEvery { repository.create(any(), any(), any()) } throws cause
        coEvery { repository.getStoredJointAccounts(WALLET_ID) } returns List(size = 20) { account() }

        // Act
        val actual = useCase(userWalletId = WALLET_ID, config = config(), creatorName = CREATOR_NAME)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
    }

    private fun config() = JointAccountConfig(
        name = "Family",
        icon = "Star",
        iconColor = "Azure",
        membersCount = 3,
        threshold = 2,
    )

    private fun signResult() = JointAccountSignResult(
        ownerAddress = OWNER_ADDRESS,
        canonicalPayload = byteArrayOf(1, 2, 3),
        signature = SIGNATURE,
        derivedKeys = emptyMap(),
    )

    private fun account(
        memberAddress: String = OWNER_ADDRESS,
        memberName: String = "Alice",
        memberRole: JointAccount.Role = JointAccount.Role.CREATOR,
    ) = JointAccount(
        cryptoAccountId = "AA11",
        membersCount = 3,
        threshold = 2,
        safeAddress = null,
        status = JointAccount.Status.PENDING,
        members = listOf(
            JointAccount.Member(name = memberName, address = memberAddress, role = memberRole),
        ),
        source = StatusSource.ACTUAL,
    )

    private fun otherAccount() = account(memberAddress = "0x1111111111111111111111111111111111111111")

    private companion object {
        val WALLET_ID = UserWalletId("011121314151617181910A0B0C0D0E0F011121314151617181910A0B0C0D0E0F")
        const val OWNER_ADDRESS = "0x7e5f4552091a69125d5DfCb7b8C2659029395Bdf"
        const val SIGNATURE = "0xdeadbeef"
        const val CREATOR_NAME = " Alice "
    }
}