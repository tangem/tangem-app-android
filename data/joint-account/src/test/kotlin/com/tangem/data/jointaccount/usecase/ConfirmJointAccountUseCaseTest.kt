package com.tangem.data.jointaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.core.TangemSdkError
import com.tangem.domain.jointaccount.fetcher.SingleJointAccountListFetcher
import com.tangem.domain.jointaccount.usecase.ConfirmJointAccountUseCase
import com.tangem.data.jointaccount.safe.DefaultSafeAddressCalculator
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointAccountConfig
import com.tangem.domain.jointaccount.model.JointAccountConfirmationError
import com.tangem.domain.jointaccount.model.JointAccountConfirmationPayload
import com.tangem.domain.jointaccount.model.JointAccountFlowError
import com.tangem.domain.jointaccount.model.JointAccountSignInput
import com.tangem.domain.jointaccount.model.JointAccountSignResult
import com.tangem.domain.jointaccount.repository.JointAccountRepository
import com.tangem.domain.jointaccount.signing.JointAccountSigner
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.CryptoPortfolioIcon
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.logging.TangemLogger
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ConfirmJointAccountUseCaseTest {

    private val repository: JointAccountRepository = mockk()
    private val signer: JointAccountSigner = mockk()
    private val fetcher: SingleJointAccountListFetcher = mockk()
    private val supplier: SingleJointAccountListSupplier = mockk()
    private val onConfirmed: (JointAccount) -> Unit = mockk(relaxed = true)

    private val useCase = ConfirmJointAccountUseCase(
        repository = repository,
        signer = signer,
        fetcher = fetcher,
        supplier = supplier,
        safeAddressCalculator = DefaultSafeAddressCalculator(),
    )

    private val account = MockAccounts.createJointAccount(
        ownerKeyIndex = 3,
        name = "Family",
        icon = CryptoPortfolioIcon.ofCustomAccount(
            value = CryptoPortfolioIcon.Icon.Star,
            color = CryptoPortfolioIcon.Color.Azure,
        ),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository, signer, fetcher, supplier, onConfirmed)
        coEvery { fetcher.invoke(params = any()) } returns Unit.right()
        coEvery { signer.sign(userWalletId = any(), input = any()) } returns signResult().right()
        coEvery { repository.confirm(any(), any(), any()) } returns jointAccount().right()
    }

    @Test
    fun `GIVEN confirming account WHEN invoke THEN signed payload is sent and the list refreshed`() = runTest {
        // Arrange
        val jointAccount = jointAccount(safeAddress = computedSafeAddress())
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))
        val inputSlot = slot<JointAccountSignInput>()
        coEvery { signer.sign(userWalletId = MockAccounts.userWalletId, input = capture(inputSlot)) } returns
            signResult().right()
        val payloadSlot = slot<JointAccountConfirmationPayload>()
        val confirmed = jointAccount(status = JointAccount.Status.ACTIVE)
        coEvery {
            repository.confirm(
                userWalletId = MockAccounts.userWalletId,
                payload = capture(payloadSlot),
                signature = SIGNATURE,
            )
        } returns confirmed.right()

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(confirmed.right())
        assertThat(inputSlot.captured.derivationIndex.value).isEqualTo(3)
        val expectedPayload = JointAccountConfirmationPayload(
            config = JointAccountConfig(
                name = "Family",
                icon = "Star",
                iconColor = "Azure",
                membersCount = 2,
                threshold = 2,
            ),
            safeAddress = computedSafeAddress().lowercase(),
        )
        assertThat(payloadSlot.captured).isEqualTo(expectedPayload)
        // The signed payload and the sent payload are one and the same object of values
        assertThat(inputSlot.captured.makePayload(OWNER_ADDRESS)).isEqualTo(expectedPayload)
        coVerifyOrder {
            onConfirmed(confirmed)
            fetcher.invoke(params = SingleJointAccountListFetcher.Params(MockAccounts.userWalletId))
        }
    }

    @Test
    fun `GIVEN the SafeL2 address of the composition WHEN invoke THEN AddressMismatch and the card is never asked`() =
        runTest {
            // Arrange
            val safeL2Address = DefaultSafeAddressCalculator()
                .compute(owners = listOf(OWNER_ADDRESS, MEMBER_ADDRESS), threshold = 2, singleton = SAFE_L2_SINGLETON)
                .getOrNull()!!
            val jointAccount = jointAccount(safeAddress = safeL2Address)
            every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))

            // Act
            val actual = useCase(account = account, onConfirmed = onConfirmed)

            // Assert
            assertThat(actual).isEqualTo(JointAccountConfirmationError.AddressMismatch.left())
            coVerify(exactly = 0) { signer.sign(any(), any()) }
        }

    @Test
    fun `GIVEN a checksummed safe address WHEN invoke THEN the lower-case spelling is signed and sent`() = runTest {
        // Arrange — the backend compares the canonical payload byte by byte and only knows the lower-case form
        val checksummed = computedSafeAddress()
        val jointAccount = jointAccount(safeAddress = checksummed)
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))
        val inputSlot = slot<JointAccountSignInput>()
        coEvery { signer.sign(userWalletId = MockAccounts.userWalletId, input = capture(inputSlot)) } returns
            signResult().right()
        val payloadSlot = slot<JointAccountConfirmationPayload>()
        coEvery { repository.confirm(any(), capture(payloadSlot), any()) } returns jointAccount.right()

        // Act
        useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(checksummed).isNotEqualTo(checksummed.lowercase())
        assertThat(payloadSlot.captured.safeAddress).isEqualTo(checksummed.lowercase())
        // The signed payload carries the same spelling as the one sent
        assertThat(inputSlot.captured.makePayload(OWNER_ADDRESS)).isEqualTo(payloadSlot.captured)
    }

    @Test
    fun `GIVEN backend address matches no singleton WHEN invoke THEN AddressMismatch and the card is never asked`() =
        runTest {
            // Arrange
            val jointAccount = jointAccount(safeAddress = DEAD_ADDRESS)
            every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))

            // Act
            val actual = useCase(account = account, onConfirmed = onConfirmed)

            // Assert
            assertThat(actual).isEqualTo(JointAccountConfirmationError.AddressMismatch.left())
            coVerify(exactly = 0) { signer.sign(any(), any()) }
        }

    @Test
    fun `GIVEN pending account WHEN invoke THEN NotReadyForConfirmation`() = runTest {
        // Arrange
        val jointAccount = jointAccount(status = JointAccount.Status.PENDING)
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountConfirmationError.NotReadyForConfirmation.left())
        coVerify(exactly = 0) { signer.sign(any(), any()) }
    }

    @Test
    fun `GIVEN a free slot WHEN invoke THEN NotReadyForConfirmation`() = runTest {
        // Arrange — the button state may be stale by the time of the tap, so the gate is repeated here
        val jointAccount = jointAccount().let { it.copy(members = it.members.take(1)) }
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountConfirmationError.NotReadyForConfirmation.left())
    }

    @Test
    fun `GIVEN no safe address yet WHEN invoke THEN NotReadyForConfirmation`() = runTest {
        // Arrange
        val jointAccount = jointAccount(safeAddress = null)
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountConfirmationError.NotReadyForConfirmation.left())
    }

    @Test
    fun `GIVEN no matching joint account WHEN invoke THEN AccountNotFound`() = runTest {
        // Arrange
        val foreign = jointAccount().copy(cryptoAccountId = "f".repeat(n = 64))
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(foreign))

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountConfirmationError.AccountNotFound.left())
    }

    @Test
    fun `GIVEN the tapped wallet is a plain member WHEN invoke THEN its signature is sent`() = runTest {
        // Arrange — every member confirms, not only the creator
        val jointAccount = jointAccount()
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))
        coEvery { signer.sign(any(), any()) } returns signResult(ownerAddress = MEMBER_ADDRESS).right()

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(jointAccount.right())
        coVerify(exactly = 1) { repository.confirm(MockAccounts.userWalletId, any(), SIGNATURE) }
    }

    @Test
    fun `GIVEN the tapped wallet is not a member WHEN invoke THEN NotMember and nothing is sent`() = runTest {
        // Arrange — the backend would reject the signature with 403 anyway, the check only fails fast
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount()))
        coEvery { signer.sign(any(), any()) } returns signResult(ownerAddress = DEAD_ADDRESS).right()

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountConfirmationError.NotMember.left())
        coVerify(exactly = 0) { repository.confirm(any(), any(), any()) }
    }

    @Test
    fun `GIVEN a member address no Safe accepts WHEN invoke THEN Failed and the card is never asked`() = runTest {
        // Arrange — a composition no Safe can be deployed from is a distinct failure, not a mismatch
        val jointAccount = jointAccount().let { broken ->
            broken.copy(
                members = broken.members.map { it.copy(address = "not-an-address") },
            )
        }
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(JointAccountFlowError.Failed::class.java)
        coVerify(exactly = 0) { signer.sign(any(), any()) }
    }

    @Test
    fun `GIVEN card session dismissed WHEN invoke THEN UserCancelled and nothing is sent`() = runTest {
        // Arrange
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount()))
        coEvery { signer.sign(any(), any()) } returns TangemSdkError.UserCancelled().left()

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.UserCancelled.left())
        coVerify(exactly = 0) { repository.confirm(any(), any(), any()) }
    }

    @Test
    fun `GIVEN confirmation request fails WHEN invoke THEN Failed`() = runTest {
        // Arrange
        val cause = IllegalStateException("500")
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount()))
        coEvery { repository.confirm(any(), any(), any()) } returns cause.left()

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(JointAccountFlowError.Failed(cause = cause).left())
        verify(exactly = 0) { onConfirmed(any()) }
        coVerify(exactly = 0) { fetcher.invoke(params = any()) }
    }

    @Test
    fun `GIVEN refresh fails after confirmation WHEN invoke THEN still a success`() = runTest {
        // Arrange — the signature is recorded on the backend; failing here would push the user into a pointless retry
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns
            flowOf(listOf(jointAccount()))
        coEvery { fetcher.invoke(params = any()) } returns IllegalStateException("no network").left()

        // Act
        val actual = useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        assertThat(actual).isEqualTo(jointAccount().right())
    }

    /**
     * Every refusal reaches the user as the same generic dialog, so the log is the only place the reason
     * survives — and the only thing a support request carries. The address must reach it unsanitized: the
     * sanitizer replaces every hex run of 8 or more characters in the exported file.
     */
    @Test
    fun `GIVEN backend address matches no singleton WHEN invoke THEN both addresses are logged unsanitized`() =
        runTest {
            // Arrange
            mockkObject(TangemLogger)
            val jointAccount = jointAccount(safeAddress = DEAD_ADDRESS)
            every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount))
            val message = slot<String>()
            val shouldSanitize = slot<Boolean>()
            every { TangemLogger.e(capture(message), any(), capture(shouldSanitize)) } just Runs

            // Act
            useCase(account = account, onConfirmed = onConfirmed)

            // Assert
            assertThat(message.captured).contains(DEAD_ADDRESS)
            assertThat(message.captured).contains(computedSafeAddress())
            assertThat(shouldSanitize.captured).isFalse()
            unmockkObject(TangemLogger)
        }

    @Test
    fun `GIVEN confirming account WHEN invoke THEN nothing is logged`() = runTest {
        // Arrange
        mockkObject(TangemLogger)
        every { supplier.invoke(userWalletId = MockAccounts.userWalletId) } returns flowOf(listOf(jointAccount()))

        // Act
        useCase(account = account, onConfirmed = onConfirmed)

        // Assert
        verify(exactly = 0) { TangemLogger.e(any(), any(), any()) }
        unmockkObject(TangemLogger)
    }

    private fun jointAccount(
        status: JointAccount.Status = JointAccount.Status.CONFIRMING,
        safeAddress: String? = computedSafeAddress(),
    ): JointAccount {
        return JointAccount(
            cryptoAccountId = account.accountId.value,
            membersCount = 2,
            threshold = 2,
            safeAddress = safeAddress,
            status = status,
            members = listOf(
                JointAccount.Member(name = "Alice", address = OWNER_ADDRESS, role = JointAccount.Role.CREATOR),
                JointAccount.Member(name = "Bob", address = MEMBER_ADDRESS, role = JointAccount.Role.MEMBER),
            ),
            source = StatusSource.ACTUAL,
        )
    }

    private fun computedSafeAddress(): String {
        return DefaultSafeAddressCalculator()
            .compute(owners = listOf(OWNER_ADDRESS, MEMBER_ADDRESS), threshold = 2)
            .getOrNull()!!
    }

    private fun signResult(ownerAddress: String = OWNER_ADDRESS) = JointAccountSignResult(
        ownerAddress = ownerAddress,
        canonicalPayload = byteArrayOf(1, 2, 3),
        signature = SIGNATURE,
        derivedKeys = emptyMap(),
    )

    private companion object {
        const val SAFE_L2_SINGLETON = "0xEdd160fEBBD92E350D4D398fb636302fccd67C7e"
        const val OWNER_ADDRESS = "0x7e5f4552091a69125d5DfCb7b8C2659029395Bdf"
        const val MEMBER_ADDRESS = "0x2B5AD5c4795c026514f8317c7a215E218DcCD6cF"
        const val DEAD_ADDRESS = "0x000000000000000000000000000000000000dEaD"
        const val SIGNATURE = "0xdeadbeef"
    }
}