package com.tangem.features.earn.vault.impl.session

import arrow.core.getOrElse
import arrow.core.some
import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.account.toUM
import com.tangem.domain.account.status.model.AccountCryptoCurrencyStatus
import com.tangem.domain.models.account.AccountName
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class VaultSentResultsTest : VaultSessionTestBase() {

    private val sentResults = VaultSentResults(getAccountCurrencyStatusUseCase)

    @Test
    fun `GIVEN no market state WHEN deposit result built THEN default vault name and no chip`() = runTest {
        // Arrange
        val plan = depositPlan()

        // Act
        val actual = sentResults.sentResult(params, plan, state = null)

        // Assert
        assertThat(actual).isEqualTo(
            vaultDepositingResult(
                amount = amount,
                currency = currency,
                info = VaultDepositResultInfo(
                    vaultName = "ETH Enhanced Yield",
                    accountName = AccountName.DefaultMain.toUM().value,
                    rate = null,
                ),
            ),
        )
    }

    @Test
    fun `GIVEN currency held in a named account WHEN deposit result built THEN result names that account`() =
        runTest {
            // Arrange
            val savings = AccountName("Savings").getOrElse { error("The name is valid") }
            val accountStatus: AccountCryptoCurrencyStatus = mockk { every { account.accountName } returns savings }
            coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWallet.walletId, currency) } returns
                accountStatus.some()
            val plan = depositPlan()

            // Act
            val actual = sentResults.sentResult(params, plan, state = null)

            // Assert
            assertThat(actual).isEqualTo(
                vaultDepositingResult(
                    amount = amount,
                    currency = currency,
                    info = VaultDepositResultInfo(
                        vaultName = "ETH Enhanced Yield",
                        accountName = savings.toUM().value,
                        rate = null,
                    ),
                ),
            )
        }

    private suspend fun depositPlan(): VaultPlan =
        createSession().prepare(deposit, exactAmount, feeSelection).getOrNull() as VaultPlan
}