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
                "Тип: Transfer (обычный перевод)",
            ),
            TypeModel(
                transferType(usdc("5"), isOutgoing = false, counterparty = null),
                "Тип: Transfer (обычный перевод)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = usdc("5")),
                "Тип: Approve (spender 0x1111…1111, токен 0xa0b8…eb48, лимит 5 USDC)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = usdc(value = null)),
                "Тип: Approve (spender 0x1111…1111, токен 0xa0b8…eb48, лимит без ограничения)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = usdc("0")),
                "Тип: Approve (spender 0x1111…1111, токен 0xa0b8…eb48, лимит 0, отзыв)",
            ),
            TypeModel(
                TxType.Approve(SPENDER, TOKEN, allowance = null),
                "Тип: Approve (spender 0x1111…1111, токен 0xa0b8…eb48, лимит токен неизвестен, сумму не прочитать)",
            ),
            TypeModel(
                TxType.Swap(from = coin("1"), to = usdc("2000")),
                "Тип: Swap (уходит 1 ETH, приходит 2000 USDC)",
            ),
            TypeModel(
                TxType.Swap(from = coin("1"), to = null),
                "Тип: Swap (уходит 1 ETH, приходит не определено)",
            ),
            TypeModel(
                TxType.Swap(
                    from = coin("1"),
                    to = usdc("2000"),
                    heuristic = TxType.Swap.Heuristic(methodId = "0x07ed2379", methodName = "swap"),
                ),
                "Тип: Swap, ЭВРИСТИКА: догадка по имени метода и ногам (метод 0x07ed2379, имя swap), " +
                    "уходит 1 ETH, приходит 2000 USDC",
            ),
            TypeModel(TxType.FeePayment, "Тип: FeePayment (в транзакции видна только оплата комиссии)"),
            TypeModel(incentiveClaimType(), "Тип: IncentiveClaim (получение наград Merkl)"),
            TypeModel(incentiveClaimType(usdc("3")), "Тип: IncentiveClaim (получение наград Merkl)"),
            TypeModel(accountActivationType(), "Тип: AccountActivation (первое пополнение создало аккаунт)"),
            TypeModel(
                accountActivationType(received = coin("30"), sender = SPENDER, reserve = coin("1")),
                "Тип: AccountActivation (первое пополнение создало аккаунт)",
            ),
            TypeModel(
                TxType.ContractCall(methodId = "0xdeadbeef", methodName = "mint"),
                "Тип: ContractCall (вызов контракта без известного смысла, метод 0xdeadbeef, имя mint)",
            ),
            TypeModel(
                TxType.ContractCall(methodId = null, methodName = null),
                "Тип: ContractCall (вызов контракта без известного смысла, метод нет, имя нет)",
            ),
            TypeModel(stakeType(), "Тип: Staking.Stake (вклад в стейкинг)"),
            TypeModel(stakeType(coin("1"), SPENDER), "Тип: Staking.Stake (вклад в стейкинг)"),
            TypeModel(
                unstakeType(validatorAddress = SPENDER),
                "Тип: Staking.Unstake (запуск вывода из стейкинга)",
            ),
            TypeModel(
                stakeWithdrawType(coin("1"), SPENDER),
                "Тип: Staking.Withdraw (вывод из стейкинга)",
            ),
            TypeModel(claimRewardsType(usdc("3")), "Тип: Staking.ClaimRewards (награды стейкинга)"),
            TypeModel(
                restakeType(validatorAddress = SPENDER),
                "Тип: Staking.Restake (перенос стейка на другого валидатора)",
            ),
            TypeModel(
                voteType(
                    listOf(
                        TxType.Staking.Vote.Ballot(validatorAddress = SPENDER, count = 160),
                        TxType.Staking.Vote.Ballot(validatorAddress = TOKEN, count = 5),
                    ),
                ),
                "Тип: Staking.Vote (голос за валидатора 0x1111…1111)",
            ),
            TypeModel(
                voteType(listOf(TxType.Staking.Vote.Ballot(validatorAddress = TOKEN, count = null))),
                "Тип: Staking.Vote (голос за валидатора 0xa0b8…eb48)",
            ),
            TypeModel(voteType(), "Тип: Staking.Vote (голос за валидатора )"),
            TypeModel(
                yieldDepositType(tokenContract = TOKEN),
                "Тип: Yield.Deposit (вклад в yield: 0xa0b8…eb48)",
            ),
            TypeModel(
                yieldDepositType(tokenContract = null),
                "Тип: Yield.Deposit (вклад в yield: монета сети)",
            ),
            TypeModel(yieldTopUpType(), "Тип: Yield.TopUp (пополнение вклада в yield)"),
            TypeModel(
                yieldTopUpType(amount = usdc("5"), moduleAddress = SPENDER),
                "Тип: Yield.TopUp (пополнение вклада в yield)",
            ),
            TypeModel(
                yieldExitType(tokenContract = TOKEN),
                "Тип: Yield.Exit (выход из yield, весь вклад: 0xa0b8…eb48)",
            ),
            TypeModel(
                yieldExitType(tokenContract = null, amount = usdc("5"), moduleAddress = SPENDER),
                "Тип: Yield.Exit (выход из yield, весь вклад: монета сети)",
            ),
            TypeModel(
                yieldWithdrawType(tokenContract = null, requestedAmount = BigDecimal("0.5")),
                "Тип: Yield.Withdraw (вывод из yield: монета сети, часть, запрошено 0.5)",
            ),
            TypeModel(
                yieldWithdrawType(tokenContract = TOKEN),
                "Тип: Yield.Withdraw (вывод из yield: 0xa0b8…eb48, часть)",
            ),
            TypeModel(
                TxType.Yield.DeployModule(moduleAddress = SPENDER),
                "Тип: Yield.DeployModule (создание модуля yield 0x1111…1111)",
            ),
            TypeModel(
                TxType.Yield.InitToken(tokenContract = TOKEN),
                "Тип: Yield.InitToken (подключение токена 0xa0b8…eb48 к модулю yield)",
            ),
            TypeModel(
                TxType.Yield.ReactivateToken(tokenContract = TOKEN),
                "Тип: Yield.ReactivateToken (возобновление токена 0xa0b8…eb48 в модуле yield)",
            ),
            TypeModel(
                TxType.Joint.Transfer(
                    recipient = SPENDER,
                    amount = usdc("1"),
                    signaturesCount = 2,
                    refundCap = coin("0.06"),
                ),
                "Тип: Joint.Transfer (перевод 1 USDC получателю 0x1111…1111, подписей 2, " +
                    "максимум возврата релейеру 0.06 ETH)",
            ),
            TypeModel(
                TxType.Joint.Transfer(recipient = SPENDER, amount = usdc("1"), signaturesCount = 2, refundCap = null),
                "Тип: Joint.Transfer (перевод 1 USDC получателю 0x1111…1111, подписей 2, " +
                    "максимум возврата релейеру не определено)",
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
            FeeModel(TxFeeType.Network(fee = coin("0.001")), "Комиссия: сети, 0.001 ETH"),
            FeeModel(TxFeeType.Gasless(fee = usdc("0.5")), "Комиссия: газлесс, 0.5 USDC"),
            FeeModel(TxFeeType.None, "Комиссия: нет"),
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
                expected = "Снятие из yield: нет",
            ),
            WithdrawalModel(
                type = TxType.Swap(from = usdc("5"), to = coin("1")),
                isRow = false,
                expected = "Снятие из yield: нет",
            ),
            WithdrawalModel(
                type = TxType.ContractCall(methodId = null, methodName = null),
                isRow = false,
                expected = "Снятие из yield: нет",
            ),
            WithdrawalModel(
                type = transferType(
                    usdc("5"),
                    isOutgoing = true,
                    counterparty = SPENDER,
                    yieldWithdrawal = yieldWithdrawType(TOKEN, amount = usdc("4"), moduleAddress = SPENDER),
                ),
                isRow = true,
                expected = "Снятие из yield: есть, 4 USDC (токен 0xa0b8…eb48, модуль 0x1111…1111), " +
                    "записано второй строкой Deposit",
            ),
            WithdrawalModel(
                type = TxType.Swap(
                    from = usdc("5"),
                    to = coin("1"),
                    yieldWithdrawal = yieldWithdrawType(tokenContract = null, amount = coin("2"), moduleAddress = null),
                ),
                isRow = false,
                expected = "Снятие из yield: есть, 2 ETH (токен монета сети, модуль нет), второй строкой не записано",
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
                expected = "Тип: Yield.Withdraw, вторая строка транзакции (основная: Transfer): снятие из yield перед ней",
            ),
            TypeModel(
                type = TxType.Swap(from = usdc("5"), to = coin("1")),
                expected = "Тип: Yield.Withdraw, вторая строка транзакции (основная: Swap): снятие из yield перед ней",
            ),
            TypeModel(
                type = TxType.ContractCall(methodId = null, methodName = null),
                expected = "Тип: Yield.Withdraw, вторая строка транзакции (основная: ContractCall): " +
                    "снятие из yield перед ней",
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