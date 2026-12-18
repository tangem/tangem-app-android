package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.data.txhistory.type.accountActivationType
import com.tangem.data.txhistory.type.claimRewardsType
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.customToken
import com.tangem.data.txhistory.type.incentiveClaimType
import com.tangem.data.txhistory.type.restakeType
import com.tangem.data.txhistory.type.stakeType
import com.tangem.data.txhistory.type.stakeWithdrawType
import com.tangem.data.txhistory.type.tokenAmount
import com.tangem.data.txhistory.type.transferType
import com.tangem.data.txhistory.type.unstakeType
import com.tangem.data.txhistory.type.voteType
import com.tangem.data.txhistory.type.yieldDepositType
import com.tangem.data.txhistory.type.yieldExitType
import com.tangem.data.txhistory.type.yieldTopUpType
import com.tangem.data.txhistory.type.yieldWithdrawType
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class BlockpitTypeLinesTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Types {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a type WHEN type THEN its line`(model: TypeModel) {
            // Act
            val actual = BlockpitTypeLines.type(model.type)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Suppress("LongMethod")
        private fun provideTestModels() = listOf(
            TypeModel(
                transferType(coin("1"), isOutgoing = true, counterparty = SPENDER),
                "Type: Transfer (a plain transfer)",
            ),
            TypeModel(
                transferType(usdc("5"), isOutgoing = false, counterparty = null),
                "Type: Transfer (a plain transfer)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = usdc("5")),
                "Type: Approve (spender 0x1111…1111, token 0xa0b8…eb48, limit 5 USDC)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = usdc(value = null)),
                "Type: Approve (spender 0x1111…1111, token 0xa0b8…eb48, limit unlimited)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = usdc("0")),
                "Type: Approve (spender 0x1111…1111, token 0xa0b8…eb48, limit 0, revoked)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = null),
                "Type: Approve (spender 0x1111…1111, token 0xa0b8…eb48, limit unreadable, the token is unknown)",
            ),
            TypeModel(
                TxType.Swap(from = coin("1"), to = usdc("2000")),
                "Type: Swap (out 1 ETH, in 2000 USDC)",
            ),
            TypeModel(
                TxType.Swap(from = coin("1"), to = null),
                "Type: Swap (out 1 ETH, in unknown)",
            ),
            TypeModel(
                TxType.Swap(
                    from = coin("1"),
                    to = usdc("2000"),
                    heuristic = TxType.Swap.Heuristic(methodId = "0x07ed2379", methodName = "swap"),
                ),
                "Type: Swap, HEURISTIC: a guess by the method name and the legs (method 0x07ed2379, name swap), out " +
                    "1 ETH, in 2000 USDC",
            ),
            TypeModel(
                TxType.FeePayment,
                "Type: FeePayment (only the payment of the fee is visible in the transaction)",
            ),
            TypeModel(incentiveClaimType(), "Type: IncentiveClaim (Merkl rewards received)"),
            TypeModel(incentiveClaimType(usdc("3")), "Type: IncentiveClaim (Merkl rewards received)"),
            TypeModel(accountActivationType(), "Type: AccountActivation (the first payment created the account)"),
            TypeModel(
                accountActivationType(received = coin("30"), sender = SPENDER, reserve = coin("1")),
                "Type: AccountActivation (the first payment created the account)",
            ),
            TypeModel(
                TxType.ContractCall(methodId = "0xdeadbeef", methodName = "mint"),
                "Type: ContractCall (a contract call with no known meaning, method 0xdeadbeef, name mint)",
            ),
            TypeModel(
                TxType.ContractCall(methodId = null, methodName = null),
                "Type: ContractCall (a contract call with no known meaning, method none, name none)",
            ),
            TypeModel(stakeType(), "Type: Staking.Stake (a deposit to staking)"),
            TypeModel(stakeType(coin("1"), SPENDER), "Type: Staking.Stake (a deposit to staking)"),
            TypeModel(
                unstakeType(validatorAddress = SPENDER),
                "Type: Staking.Unstake (a withdrawal from staking is started)",
            ),
            TypeModel(
                stakeWithdrawType(coin("1"), SPENDER),
                "Type: Staking.Withdraw (a withdrawal from staking)",
            ),
            TypeModel(claimRewardsType(usdc("3")), "Type: Staking.ClaimRewards (staking rewards)"),
            TypeModel(
                restakeType(validatorAddress = SPENDER),
                "Type: Staking.Restake (the stake is moved to another validator)",
            ),
            TypeModel(
                voteType(
                    listOf(
                        TxType.Staking.Vote.Ballot(validatorAddress = SPENDER, count = 160),
                        TxType.Staking.Vote.Ballot(validatorAddress = TOKEN, count = 5),
                    ),
                ),
                "Type: Staking.Vote (a vote for validator 0x1111…1111)",
            ),
            TypeModel(
                voteType(listOf(TxType.Staking.Vote.Ballot(validatorAddress = TOKEN, count = null))),
                "Type: Staking.Vote (a vote for validator 0xa0b8…eb48)",
            ),
            TypeModel(voteType(), "Type: Staking.Vote (a vote for validator )"),
            TypeModel(
                yieldDepositType(tokenContract = TOKEN),
                "Type: Yield.Deposit (a deposit to yield: 0xa0b8…eb48)",
            ),
            TypeModel(
                yieldDepositType(tokenContract = null),
                "Type: Yield.Deposit (a deposit to yield: network coin)",
            ),
            TypeModel(
                stakeType(amount = usdc("5"), validatorAddress = SPENDER, reward = usdc("0.1")),
                "Type: Staking.Stake (a deposit to staking, which also paid out the rewards: 0.1 USDC, a row of their " +
                    "own, Staking)",
            ),
            TypeModel(yieldTopUpType(), "Type: Yield.TopUp (a top-up of the yield deposit)"),
            TypeModel(
                yieldTopUpType(amount = usdc("5"), moduleAddress = SPENDER),
                "Type: Yield.TopUp (a top-up of the yield deposit)",
            ),
            TypeModel(
                yieldExitType(tokenContract = TOKEN),
                "Type: Yield.Exit (an exit from yield, the whole deposit: 0xa0b8…eb48)",
            ),
            TypeModel(
                yieldExitType(tokenContract = null, amount = usdc("5"), moduleAddress = SPENDER),
                "Type: Yield.Exit (an exit from yield, the whole deposit: network coin)",
            ),
            TypeModel(
                yieldWithdrawType(tokenContract = null, requestedAmount = BigDecimal("0.5")),
                "Type: Yield.Withdraw (a withdrawal from yield: network coin, a part, requested 0.5)",
            ),
            TypeModel(
                yieldWithdrawType(tokenContract = TOKEN),
                "Type: Yield.Withdraw (a withdrawal from yield: 0xa0b8…eb48, a part)",
            ),
            TypeModel(
                TxType.Yield.DeployModule(moduleAddress = SPENDER),
                "Type: Yield.DeployModule (yield module 0x1111…1111 is created)",
            ),
            TypeModel(
                TxType.Yield.InitToken(tokenContract = TOKEN),
                "Type: Yield.InitToken (token 0xa0b8…eb48 is connected to the yield module)",
            ),
            TypeModel(
                TxType.Yield.ReactivateToken(tokenContract = TOKEN),
                "Type: Yield.ReactivateToken (token 0xa0b8…eb48 is resumed in the yield module)",
            ),
            TypeModel(
                TxType.Joint.Transfer(
                    recipient = SPENDER,
                    amount = usdc("1"),
                    signaturesCount = 2,
                    refundCap = coin("0.06"),
                ),
                "Type: Joint.Transfer (a transfer of 1 USDC to 0x1111…1111, signatures 2, maximum refund to the " +
                    "relayer 0.06 ETH)",
            ),
            TypeModel(
                TxType.Joint.Transfer(recipient = SPENDER, amount = usdc("1"), signaturesCount = 2, refundCap = null),
                "Type: Joint.Transfer (a transfer of 1 USDC to 0x1111…1111, signatures 2, maximum refund to the " +
                    "relayer unknown)",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Fees {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a fee type WHEN fee THEN its line`(model: FeeModel) {
            // Act
            val actual = BlockpitTypeLines.fee(model.feeType)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            FeeModel(TxFeeType.Network(fee = coin("0.001")), "Fee: network, 0.001 ETH"),
            FeeModel(TxFeeType.Gasless(fee = usdc("0.5")), "Fee: gasless, 0.5 USDC"),
            FeeModel(TxFeeType.None, "Fee: none"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldWithdrawalLines {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a type WHEN yieldWithdrawal THEN what it says of the withdrawal`(model: WithdrawalModel) {
            // Act
            val actual = BlockpitTypeLines.yieldWithdrawal(model.type, isRow = model.isRow)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            WithdrawalModel(
                type = transferType(usdc("5"), isOutgoing = true, counterparty = SPENDER),
                isRow = false,
                expected = "Yield withdrawal: none",
            ),
            WithdrawalModel(
                type = TxType.Swap(from = usdc("5"), to = coin("1")),
                isRow = false,
                expected = "Yield withdrawal: none",
            ),
            WithdrawalModel(
                type = TxType.ContractCall(methodId = null, methodName = null),
                isRow = false,
                expected = "Yield withdrawal: none",
            ),
            WithdrawalModel(
                type = transferType(
                    usdc("5"),
                    isOutgoing = true,
                    counterparty = SPENDER,
                    yieldWithdrawal = yieldWithdrawType(TOKEN, amount = usdc("4"), moduleAddress = SPENDER),
                ),
                isRow = true,
                expected = "Yield withdrawal: present, 4 USDC (token 0xa0b8…eb48, module 0x1111…1111), written as a " +
                    "second row, Deposit",
            ),
            WithdrawalModel(
                type = TxType.Swap(
                    from = usdc("5"),
                    to = coin("1"),
                    yieldWithdrawal = yieldWithdrawType(tokenContract = null, amount = coin("2"), moduleAddress = null),
                ),
                isRow = false,
                expected = "Yield withdrawal: present, 2 ETH (token network coin, module none), not written as a " +
                    "second row",
            ),
            WithdrawalModel(
                type = TxType.Approve(SPENDER, TOKEN, allowance = usdc("5")),
                isRow = false,
                expected = null,
            ),
            WithdrawalModel(type = TxType.FeePayment, isRow = false, expected = null),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class YieldWithdrawalRowLines {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a type that came with a withdrawal WHEN yieldWithdrawalRow THEN the line names that type`(
            model: TypeModel,
        ) {
            // Act
            val actual = BlockpitTypeLines.yieldWithdrawalRow(model.type)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            TypeModel(
                type = transferType(usdc("5"), isOutgoing = true, counterparty = SPENDER),
                expected = "Type: Yield.Withdraw, the second row of the transaction (the main one: Transfer): a " +
                    "withdrawal from yield before it",
            ),
            TypeModel(
                type = TxType.Swap(from = usdc("5"), to = coin("1")),
                expected = "Type: Yield.Withdraw, the second row of the transaction (the main one: Swap): a " +
                    "withdrawal from yield before it",
            ),
            TypeModel(
                type = TxType.ContractCall(methodId = null, methodName = null),
                expected = "Type: Yield.Withdraw, the second row of the transaction (the main one: ContractCall): a " +
                    "withdrawal from yield before it",
            ),
        )
    }

    data class WithdrawalModel(val type: TxType, val isRow: Boolean, val expected: String?)

    data class TypeModel(val type: TxType, val expected: String)

    data class FeeModel(val feeType: TxFeeType, val expected: String)

    private companion object {
        const val SPENDER = "0x1111111111111111111111111111111111111111"
        const val TOKEN = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"

        fun coin(value: String) = coinAmount(value = BigDecimal(value))

        fun usdc(value: String?) = tokenAmount(
            token = customToken(contractAddress = TOKEN, symbol = "USDC", decimals = 6),
            value = value?.let(::BigDecimal),
        )
    }
}