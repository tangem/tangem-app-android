package com.tangem.data.txhistory.repository.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.data.txhistory.repository.createEarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionErrorCodeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStepDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionTypeDto
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import com.tangem.test.mock.MockAccounts
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Test

internal class EarnVaultTransactionEntityConverterTest {

    private val converter = EarnVaultTransactionEntityConverter()

    @Test
    fun `GIVEN full dto of wrapNative market WHEN convert THEN entity carries dto and market fields`() {
        // Arrange
        val dto = createEarnVaultTransactionDto(
            id = "w1",
            type = EarnVaultTransactionTypeDto.WITHDRAW,
            amount = "1000000000000000000",
            receivedAmount = "990000000000000000",
            status = EarnVaultTransactionStatusDto.COMPLETED,
            txHash = "0xmain",
            submittedAt = "2026-11-27T10:00:00.000Z",
            confirmedAt = "2026-11-27T10:01:00.000Z",
            completedAt = "2026-11-30T10:00:00.000Z",
            expectedBy = "2026-11-30T10:00:00.000Z",
            steps = listOf(
                EarnVaultTransactionStepDto(stepType = EarnVaultStepTypeDto.APPROVE, txHash = "0xstep1"),
                EarnVaultTransactionStepDto(stepType = EarnVaultStepTypeDto.UNKNOWN, txHash = null),
                EarnVaultTransactionStepDto(stepType = EarnVaultStepTypeDto.REDEEM, txHash = "0xstep2"),
            ),
            settlementTxHash = "0xsettle",
            withdrawMode = EarnVaultModeDto.QUEUED,
        )
        val market = MockEarnVault.createMarket(vaultId = "gteth", networkId = "ethereum")
            .copy(wrappedTokenAddress = "0xweth")

        // Act
        val actual = converter.convert(
            EarnVaultTransactionEntityConverter.Input(
                dto = dto,
                userWalletId = WALLET_ID,
                address = "0xAbC",
                market = market,
            ),
        )

        // Assert
        val expected = EarnVaultTransactionEntity(
            id = "w1",
            userWalletId = WALLET_ID.stringValue,
            networkId = "ethereum",
            address = "0xabc",
            vaultId = "gteth",
            type = "WITHDRAW",
            status = "COMPLETED",
            errorCode = null,
            amount = "1000000000000000000",
            receivedAmount = "990000000000000000",
            txHash = "0xmain",
            stepTxHashes = "0xstep1,0xstep2",
            settlementTxHash = "0xsettle",
            withdrawMode = "QUEUED",
            submittedAtMillis = 1_795_773_600_000L,
            expectedByMillis = 1_796_032_800_000L,
            tokenContractAddress = null,
            wrappedTokenAddress = "0xweth",
            tokenDecimals = 18,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN market without wrapNative WHEN convert THEN no wrapped token and token address taken from market`() {
        // Arrange
        val dto = createEarnVaultTransactionDto(
            amount = "5",
            status = EarnVaultTransactionStatusDto.SUBMITTED,
            txHash = null,
            errorCode = EarnVaultTransactionErrorCodeDto.DROPPED,
        )
        val market = MockEarnVault.createMarket(contractAddress = "0xusdc", decimals = 6)
            .copy(wrappedTokenAddress = "0xweth")

        // Act
        val actual = converter.convert(EarnVaultTransactionEntityConverter.Input(dto, WALLET_ID, "0xabc", market))

        // Assert
        val expected = EarnVaultTransactionEntity(
            id = "d1",
            userWalletId = WALLET_ID.stringValue,
            networkId = "ethereum",
            address = "0xabc",
            vaultId = "gteth",
            type = "DEPOSIT",
            status = "SUBMITTED",
            errorCode = "DROPPED",
            amount = "5",
            receivedAmount = null,
            txHash = null,
            stepTxHashes = "",
            settlementTxHash = null,
            withdrawMode = null,
            submittedAtMillis = 1_795_773_600_000L,
            expectedByMillis = null,
            tokenContractAddress = "0xusdc",
            wrappedTokenAddress = null,
            tokenDecimals = 6,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN malformed submittedAt WHEN convert THEN null`() {
        // Arrange
        val dto = createEarnVaultTransactionDto(submittedAt = "yesterday")

        // Act
        val actual = converter.convert(
            EarnVaultTransactionEntityConverter.Input(dto, WALLET_ID, "0xabc", MockEarnVault.createMarket()),
        )

        // Assert
        assertThat(actual).isNull()
    }

    private companion object {
        val WALLET_ID: UserWalletId = MockAccounts.userWalletId
    }
}