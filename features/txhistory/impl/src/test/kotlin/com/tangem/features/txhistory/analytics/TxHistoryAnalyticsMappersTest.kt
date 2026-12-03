package com.tangem.features.txhistory.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.models.network.TxInfo.TransactionStatus
import com.tangem.domain.models.network.TxInfo.TransactionType
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.features.txhistory.converter.TxDetailsConverterTestBase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.earn.MockEarnVault
import io.mockk.mockk
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class TxHistoryAnalyticsMappersTest : TxDetailsConverterTestBase() {

    internal data class TypeModel(val tx: TxHistoryInfo, val expected: String)
    internal data class StatusModel(val tx: TxHistoryInfo, val expected: String)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToAnalyticsType {

        @ParameterizedTest
        @ProvideTestModels
        fun toAnalyticsType(model: TypeModel) {
            // Act
            val actual = model.tx.toAnalyticsType()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            TypeModel(onChain(TransactionType.Transfer, isOutgoing = true), expected = "Send"),
            TypeModel(onChain(TransactionType.Transfer, isOutgoing = false), expected = "Receive"),
            TypeModel(onChain(TransactionType.Approve(amount = SdkAmount(currencySymbol = "USDT", value = null, decimals = 6), address = "0xspender")), expected = "Approve"),
            TypeModel(onChain(TransactionType.Swap), expected = "Swap"),
            TypeModel(onChain(TransactionType.Staking.Stake), expected = "Staking"),
            TypeModel(onChain(TransactionType.Staking.Unstake), expected = "Staking"),
            TypeModel(onChain(TransactionType.YieldSupply.Topup), expected = "Yield Supply"),
            TypeModel(onChain(TransactionType.Lending.Deposit), expected = "EnterProtocolByOwnerWithNative"),
            TypeModel(
                onChain(TransactionType.Lending.Withdraw(isEntire = false, requestedAmount = BigDecimal.ONE)),
                expected = "WithdrawNative",
            ),
            TypeModel(
                onChain(TransactionType.Lending.Withdraw(isEntire = false, requestedAmount = null)),
                expected = "WithdrawNative",
            ),
            TypeModel(
                onChain(TransactionType.Lending.Withdraw(isEntire = true, requestedAmount = null)),
                expected = "WithdrawAndDeactivateNative",
            ),
            TypeModel(onChain(TransactionType.IncentiveClaim), expected = "Incentive Claim"),
            TypeModel(onChain(TransactionType.AccountActivation), expected = "Account Activation"),
            TypeModel(onChain(TransactionType.GaslessFee), expected = "Gasless Fee"),
            TypeModel(onChain(TransactionType.Operation(name = "Mint")), expected = "Mint"),
            TypeModel(onChain(TransactionType.UnknownOperation), expected = "Unknown"),
            TypeModel(expressSwap(status = ExpressExchangeStatus.Finished), expected = "Swap"),
            TypeModel(expressOnramp(status = ExpressOnrampStatus.Finished), expected = "Onramp"),
            TypeModel(vaultTx(EarnVaultOperation.Type.DEPOSIT), expected = "Deposit"),
            TypeModel(vaultTx(EarnVaultOperation.Type.WITHDRAW), expected = "Withdraw"),
            TypeModel(vaultTx(EarnVaultOperation.Type.UNWRAP), expected = "Unwrap"),
            TypeModel(
                JointOperationTx.Transfer(operation = mockk(), transfer = mockk(), txInfo = null),
                expected = "Send",
            ),
            TypeModel(JointOperationTx.Yield(operation = mockk(), yield = mockk(), txInfo = null), expected = "Yield Supply"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToAnalyticsStatus {

        @ParameterizedTest
        @ProvideTestModels
        fun toAnalyticsStatus(model: StatusModel) {
            // Act
            val actual = model.tx.toAnalyticsStatus()

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StatusModel(onChain(TransactionType.Transfer, status = TransactionStatus.Confirmed), expected = "Confirmed"),
            StatusModel(onChain(TransactionType.Transfer, status = TransactionStatus.Unconfirmed), expected = "Pending"),
            StatusModel(onChain(TransactionType.Transfer, status = TransactionStatus.Failed), expected = "Failed"),
            StatusModel(expressSwap(status = ExpressExchangeStatus.Finished), expected = "Confirmed"),
            StatusModel(expressSwap(status = ExpressExchangeStatus.Waiting), expected = "Pending"),
            StatusModel(expressSwap(status = ExpressExchangeStatus.Failed), expected = "Failed"),
            StatusModel(expressSwap(status = ExpressExchangeStatus.Expired), expected = "Failed"),
            StatusModel(expressOnramp(status = ExpressOnrampStatus.Finished), expected = "Confirmed"),
            StatusModel(expressOnramp(status = ExpressOnrampStatus.WaitingForPayment), expected = "Pending"),
            StatusModel(expressOnramp(status = ExpressOnrampStatus.Failed), expected = "Failed"),
            StatusModel(vaultTx(status = EarnVaultOperation.Status.SUBMITTED), expected = "Pending"),
            StatusModel(vaultTx(status = EarnVaultOperation.Status.WITHDRAWAL_IN_PROGRESS), expected = "Pending"),
            StatusModel(vaultTx(status = EarnVaultOperation.Status.COMPLETED), expected = "Confirmed"),
            StatusModel(vaultTx(status = EarnVaultOperation.Status.RETURNED), expected = "Failed"),
            StatusModel(vaultTx(status = EarnVaultOperation.Status.FAILED), expected = "Failed"),
        )
    }

    private fun vaultTx(
        type: EarnVaultOperation.Type = EarnVaultOperation.Type.WITHDRAW,
        status: EarnVaultOperation.Status = EarnVaultOperation.Status.COMPLETED,
    ) = EarnVaultTx(
        operation = MockEarnVault.createEarnVaultOperation(type = type, status = status),
        isIncoming = type != EarnVaultOperation.Type.DEPOSIT,
        legs = emptyList(),
    )
}