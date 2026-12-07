package com.tangem.domain.tangempay.usecase.bankofframp

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.repository.BankOfframpRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class GetBankAccountsUseCaseTest {

    private val repository: BankOfframpRepository = mockk()
    private val useCase = GetBankAccountsUseCase(repository)

    @BeforeEach
    fun resetMocks() {
        clearMocks(repository)
    }

    @Test
    fun `GIVEN saved accounts WHEN invoke THEN backend order kept`() = runTest {
        // Arrange
        val accounts = listOf(
            bankAccount(id = "3", displayName = "saburo Arasaka"),
            bankAccount(id = "1", displayName = "Artem Toshmukhamedov"),
            bankAccount(id = "2", displayName = "Basit Didenko"),
        )
        coEvery { repository.getBankAccounts(TEST_USER_WALLET_ID) } returns accounts.right()

        // Act
        val actual = useCase(TEST_USER_WALLET_ID, includeSpeiRecipients = false)

        // Assert
        assertThat(actual).isEqualTo(accounts.right())
    }

    @Test
    fun `GIVEN SPEI recipient among saved accounts WHEN invoke without SPEI THEN only non-SPEI accounts returned`() =
        runTest {
            // Arrange
            val ach = bankAccount(id = "1", details = bankAccountDetails(rail = BankRail.ACH))
            val spei = bankAccount(id = "2", details = bankAccountDetails(rail = BankRail.SPEI))
            val unknownRail = bankAccount(id = "3", details = bankAccountDetails(rail = null))
            coEvery { repository.getBankAccounts(TEST_USER_WALLET_ID) } returns listOf(ach, spei, unknownRail).right()

            // Act
            val actual = useCase(TEST_USER_WALLET_ID, includeSpeiRecipients = false)

            // Assert
            assertThat(actual).isEqualTo(listOf(ach, unknownRail).right())
        }

    @Test
    fun `GIVEN SPEI recipient among saved accounts WHEN invoke with SPEI THEN every account returned in order`() =
        runTest {
            // Arrange
            val ach = bankAccount(id = "1", details = bankAccountDetails(rail = BankRail.ACH))
            val spei = bankAccount(id = "2", details = bankAccountDetails(rail = BankRail.SPEI))
            coEvery { repository.getBankAccounts(TEST_USER_WALLET_ID) } returns listOf(spei, ach).right()

            // Act
            val actual = useCase(TEST_USER_WALLET_ID, includeSpeiRecipients = true)

            // Assert
            assertThat(actual).isEqualTo(listOf(spei, ach).right())
        }

    @Test
    fun `GIVEN SEPA rail WHEN invoke THEN the EUR account's recipients requested and returned`() = runTest {
        // Arrange
        val sepa = bankAccount(id = "1", details = bankAccountDetails(rail = BankRail.SEPA))
        coEvery { repository.getBankAccounts(TEST_USER_WALLET_ID, BankRail.SEPA) } returns listOf(sepa).right()

        // Act
        val actual = useCase(TEST_USER_WALLET_ID, includeSpeiRecipients = false, rail = BankRail.SEPA)

        // Assert
        assertThat(actual).isEqualTo(listOf(sepa).right())
        coVerify(exactly = 1) { repository.getBankAccounts(TEST_USER_WALLET_ID, BankRail.SEPA) }
    }

    @Test
    fun `GIVEN repository error WHEN invoke THEN error is returned`() = runTest {
        // Arrange
        coEvery { repository.getBankAccounts(TEST_USER_WALLET_ID) } returns BankOfframpError.Unknown(cause = null).left()

        // Act
        val actual = useCase(TEST_USER_WALLET_ID, includeSpeiRecipients = false)

        // Assert
        assertThat(actual).isEqualTo(BankOfframpError.Unknown(cause = null).left())
    }
}