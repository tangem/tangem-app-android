package com.tangem.data.txhistory.csv.blockpit

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.data.txhistory.dump.DumpFixtures
import com.tangem.data.txhistory.type.claimRewardsType
import com.tangem.data.txhistory.type.coinAmount
import com.tangem.data.txhistory.type.incentiveClaimType
import com.tangem.data.txhistory.type.tokenAmount
import com.tangem.data.txhistory.type.stakeType
import com.tangem.data.txhistory.type.stakeWithdrawType
import com.tangem.data.txhistory.type.transferType
import com.tangem.data.txhistory.type.yieldDepositType
import com.tangem.data.txhistory.type.yieldExitType
import com.tangem.data.txhistory.type.yieldTopUpType
import com.tangem.data.txhistory.type.yieldWithdrawType
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.EtherscanTransaction.Reputation
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class BlockpitRowConverterTest {

    private val coin = DumpFixtures.coin(Blockchain.Ethereum)
    private val converter = BlockpitRowConverter(coin, INTEGRATION_NAME, ADDRESS)

    @Test
    fun `GIVEN a coin sent by the address WHEN convert THEN the outgoing and fee columns are filled`() {
        // Arrange
        val tx = tx(call = call(to = RECIPIENT, value = "0.5", isOutgoing = true, fee = "0.00021"))
        val type = transferType(coinAmount("0.5"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converted(tx, type, network("0.00021"))

        // Assert
        assertThat(actual).isEqualTo(
            BlockpitRow(
                date = DATE,
                integrationName = INTEGRATION_NAME,
                label = "Withdrawal",
                outgoingAsset = "ETH",
                outgoingAmount = "0.5",
                incomingAsset = "",
                incomingAmount = "",
                feeAsset = "ETH",
                feeAmount = "0.00021",
                comment = """
                    1. Тип: Transfer (обычный перевод)
                    2. Комиссия: сети, 0.00021 ETH
                    3. Снятие из yield: нет
                    4. Провайдер: Etherscan
                    5. call: есть, internal: 0, token: 0
                    6. метода нет
                    7. Понимаю: перевод монеты ETH на 0x1111…1111
                    8. Предполагаю: платёж или вывод; если адрес свой, это перенос без налога
                """.trimIndent(),
                trxId = HASH,
                address = ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN a coin received WHEN convert THEN the incoming column is filled and there is no fee`() {
        // Arrange
        val tx = tx(call = call(from = SENDER, to = ADDRESS, value = "1", isOutgoing = false, fee = null))
        val type = transferType(coinAmount("1"), isOutgoing = false, counterparty = SENDER)

        // Act
        val actual = converted(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual).isEqualTo(
            BlockpitRow(
                date = DATE,
                integrationName = INTEGRATION_NAME,
                label = "Deposit",
                outgoingAsset = "",
                outgoingAmount = "",
                incomingAsset = "ETH",
                incomingAmount = "1",
                feeAsset = "",
                feeAmount = "",
                comment = """
                    1. Тип: Transfer (обычный перевод)
                    2. Комиссия: нет
                    3. Снятие из yield: нет
                    4. Провайдер: Etherscan
                    5. call: есть, internal: 0, token: 0
                    6. метода нет
                    7. Понимаю: поступление ETH от 0x2222…2222
                    8. Предполагаю: перенос со своего адреса или дохода, решает отправитель
                """.trimIndent(),
                trxId = HASH,
                address = ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN a token transfer WHEN convert THEN the token is the outgoing asset and the coin pays the fee`() {
        // Arrange
        val tx = tx(
            call = call(
                to = USDC_CONTRACT,
                value = "0",
                isOutgoing = true,
                fee = "0.001",
                method = TRANSFER_ID,
                name = TRANSFER_NAME,
            ),
            tokenTransfers = listOf(tokenTransfer(amount = "100", isOutgoing = true)),
        )
        val type = transferType(usdcAmount("100"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converted(tx, type, network("0.001"))

        // Assert
        assertThat(actual).isEqualTo(
            BlockpitRow(
                date = DATE,
                integrationName = INTEGRATION_NAME,
                label = "Withdrawal",
                outgoingAsset = "USDC",
                outgoingAmount = "100",
                incomingAsset = "",
                incomingAmount = "",
                feeAsset = "ETH",
                feeAmount = "0.001",
                comment = """
                    1. Тип: Transfer (обычный перевод)
                    2. Комиссия: сети, 0.001 ETH
                    3. Снятие из yield: нет
                    4. Провайдер: Etherscan
                    5. call: есть, internal: 0, token: 1
                    6. метод 0xa9059cbb, Etherscan: transfer
                    7. Понимаю: перевод токена USDC наружу
                """.trimIndent(),
                trxId = HASH,
                address = ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN a coin sold for a token by a known swap WHEN convert THEN both columns are filled`() {
        // Arrange
        val tx = tx(
            call = call(to = ROUTER, value = "1", isOutgoing = true, fee = "0.004", method = SWAP_ID),
            tokenTransfers = listOf(tokenTransfer(amount = "2000", isOutgoing = false)),
        )
        val type = TxType.Swap(from = coinAmount("1"), to = usdcAmount("2000"))

        // Act
        val actual = converted(tx, type, network("0.004"))

        // Assert
        assertThat(actual.label).isEqualTo("Trade")
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.outgoingAmount).isEqualTo("1")
        assertThat(actual.incomingAsset).isEqualTo("USDC")
        assertThat(actual.incomingAmount).isEqualTo("2000")
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: Swap (уходит 1 ETH, приходит 2000 USDC)
                2. Комиссия: сети, 0.004 ETH
                3. Снятие из yield: нет
                4. Провайдер: Etherscan
                5. call: есть, internal: 0, token: 1
                6. метод 0x12aa3caf, Etherscan: нет
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a swap guessed from its legs WHEN convert THEN the comment marks it as a heuristic`() {
        // Arrange
        val tx = tx(
            call = call(
                to = ROUTER,
                value = "1",
                isOutgoing = true,
                fee = "0.004",
                method = "0x07ed2379",
                name = "swap(a)",
            ),
            tokenTransfers = listOf(tokenTransfer(amount = "2000", isOutgoing = false)),
        )
        val type = TxType.Swap(
            from = coinAmount("1"),
            to = usdcAmount("2000"),
            heuristic = TxType.Swap.Heuristic(methodId = "0x07ed2379", methodName = "swap"),
        )

        // Act
        val actual = converted(tx, type, network("0.004"))

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.incomingAsset).isEqualTo("USDC")
        assertThat(actual.comment.lines()).containsExactly(
            "1. Тип: Swap, ЭВРИСТИКА: догадка по имени метода и ногам (метод 0x07ed2379, имя swap), " +
                "уходит 1 ETH, приходит 2000 USDC",
            "2. Комиссия: сети, 0.004 ETH",
            "3. Снятие из yield: нет",
            "4. Провайдер: Etherscan",
            "5. call: есть, internal: 0, token: 1",
            "6. метод 0x07ed2379, Etherscan: swap",
            "7. Предполагаю: колонки активов заполнены по догадке о свапе: проверить по ногам",
        ).inOrder()
    }

    @Test
    fun `GIVEN a failed transaction WHEN convert THEN it is a Fee row`() {
        // Arrange
        val tx = tx(
            call = call(
                to = ROUTER,
                value = "1",
                isOutgoing = true,
                fee = "0.002",
                status = TxInfo.TransactionStatus.Failed,
            ),
        )
        val type = transferType(coinAmount("1"), isOutgoing = true, counterparty = ROUTER)

        // Act
        val actual = converted(tx, type, network("0.002"))

        // Assert
        assertThat(actual.label).isEqualTo("Fee")
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.outgoingAmount).isEqualTo("0.002")
        assertThat(actual.feeAsset).isEmpty()
        assertThat(actual.feeAmount).isEmpty()
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: Transfer (обычный перевод)
                2. Комиссия: сети, 0.002 ETH
                3. Снятие из yield: нет
                4. Провайдер: Etherscan
                5. call: есть, internal: 0, token: 0
                6. метода нет
                7. Понимаю: не прошла: активы не двигались, потрачена только комиссия
                8. Понимаю: записано строкой Fee: комиссия в исходящих колонках, колонки комиссии пусты, чтобы не считать её дважды
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a coin out and a coin back WHEN convert THEN no asset column is filled and the legs are listed`() {
        // Arrange
        val tx = tx(
            call = call(to = ROUTER, value = "1", isOutgoing = true, fee = "0.001", method = "0x12345678"),
            internalTransfers = listOf(internalTransfer(amount = "0.1")),
        )
        val type = TxType.ContractCall(methodId = "0x12345678", methodName = null)

        // Act
        val actual = converted(tx, type, network("0.001"))

        // Assert
        assertThat(actual.label).isEqualTo("Fee")
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.outgoingAmount).isEqualTo("0.001")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.feeAmount).isEmpty()
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: ContractCall (вызов контракта без известного смысла, метод 0x12345678, имя нет)
                2. Комиссия: сети, 0.001 ETH
                3. Снятие из yield: нет
                4. Провайдер: Etherscan
                5. call: есть, internal: 1, token: 0
                6. метод 0x12345678, Etherscan: нет
                7. Не понимаю: ног: уходит 1, приходит 1, в колонки не разложено: -1 ETH → 0x4444…4444 (call), +0.1 ETH ← 0x4444…4444 (internal)
                8. Не понимаю: метод 0x12345678 неизвестен ни Etherscan, ни приложению
                9. Понимаю: записано строкой Fee: комиссия в исходящих колонках, колонки комиссии пусты, чтобы не считать её дважды
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a token leaving in a transaction someone else signed WHEN convert THEN there is no row`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "5", isOutgoing = true, method = TRANSFER_ID, name = TRANSFER_NAME),
            ),
        )
        val type = transferType(usdcAmount("5"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converter.convert(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN an unsafe token received WHEN convert THEN it is written as received with a spam remark`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "1000", isOutgoing = false, symbol = "SPAM", reputation = Reputation.Unsafe),
            ),
        )
        val type = transferType(usdcAmount("1000", symbol = "SPAM"), isOutgoing = false, counterparty = TOKEN_SENDER)

        // Act
        val actual = converted(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual.incomingAsset).isEqualTo("SPAM")
        assertThat(actual.incomingAmount).isEqualTo("1000")
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: Transfer (обычный перевод)
                2. Комиссия: нет
                3. Снятие из yield: нет
                4. Провайдер: Etherscan
                5. call: нет, internal: 0, token: 1
                6. метода нет
                7. Понимаю: строки call нет: подписал не наш адрес (чужая транзакция), комиссии у нас нет
                8. Понимаю: поступление SPAM от 0x3333…3333
                9. Предполагаю: перенос со своего адреса или дохода, решает отправитель
                10. Предполагаю: токен SPAM, репутация Unsafe в Etherscan: возможен спам
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a swap that shows one asset only WHEN convert THEN the comment says the other leg is missing`() {
        // Arrange
        val tx = tx(call = call(to = ROUTER, value = "1", isOutgoing = true, fee = "0.004", method = SWAP_ID))
        val type = TxType.Swap(from = coinAmount("1"), to = null)

        // Act
        val actual = converted(tx, type, network("0.004"))

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: Swap (уходит 1 ETH, приходит не определено)
                2. Комиссия: сети, 0.004 ETH
                3. Снятие из yield: нет
                4. Провайдер: Etherscan
                5. call: есть, internal: 0, token: 0
                6. метод 0x12aa3caf, Etherscan: нет
                7. Предполагаю: обмен виден одним активом: второй, вероятно, токен, которого нет в кошельке
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a zero-value call received WHEN convert THEN there is no row`() {
        // Arrange
        val tx = tx(call = call(from = SENDER, to = ADDRESS, value = "0", isOutgoing = false, fee = null))
        val type = transferType(coinAmount("0"), isOutgoing = false, counterparty = SENDER)

        // Act
        val actual = converter.convert(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN only zero transfers in a transaction someone else signed WHEN convert THEN there is no row`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(tokenTransfer(amount = "0", isOutgoing = true, method = TRANSFER_ID)),
        )
        val type = transferType(usdcAmount("0"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converter.convert(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN zero transfers in a transaction the address signed WHEN convert THEN the row stays for the fee`() {
        // Arrange
        val tx = tx(
            call = call(to = ROUTER, value = "0", isOutgoing = true, fee = "0.003", method = TRANSFER_ID),
            tokenTransfers = listOf(tokenTransfer(amount = "0", isOutgoing = false)),
        )
        val type = transferType(usdcAmount("0"), isOutgoing = false, counterparty = TOKEN_SENDER)

        // Act
        val actual = converted(tx, type, network("0.003"))

        // Assert
        assertThat(actual.label).isEqualTo("Fee")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.outgoingAmount).isEqualTo("0.003")
        assertThat(actual.feeAmount).isEmpty()
    }

    @Test
    fun `GIVEN a call that cost nothing WHEN convert THEN the fee columns stay empty`() {
        // Arrange
        val tx = tx(call = call(to = RECIPIENT, value = "1", isOutgoing = true, fee = "0"))
        val type = transferType(coinAmount("1"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converted(tx, type, network("0"))

        // Assert
        assertThat(actual.feeAsset).isEmpty()
        assertThat(actual.feeAmount).isEmpty()
        assertThat(actual.comment.lines()[1]).isEqualTo("2. Комиссия: сети, 0 ETH")
    }

    @Test
    fun `GIVEN an approve WHEN convert THEN only the fee is written`() {
        // Arrange
        val tx = tx(
            call = call(
                to = USDC_CONTRACT,
                value = "0",
                isOutgoing = true,
                fee = "0.0005",
                method = APPROVE_ID,
                name = "approve(address spender, uint256 amount)",
            ),
        )
        val type = TxType.Approve(spender = RECIPIENT, tokenContract = USDC_CONTRACT, allowance = usdcAmount("5"))

        // Act
        val actual = converted(tx, type, network("0.0005"))

        // Assert
        assertThat(actual.label).isEqualTo("Fee")
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.outgoingAmount).isEqualTo("0.0005")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.feeAmount).isEmpty()
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: Approve (spender 0x1111…1111, токен 0xa0b8…eb48, лимит 5 USDC)
                2. Комиссия: сети, 0.0005 ETH
                3. Провайдер: Etherscan
                4. call: есть, internal: 0, token: 0
                5. метод 0x095ea7b3, Etherscan: approve
                6. Понимаю: approve: активы не двигались, только комиссия
                7. Понимаю: записано строкой Fee: комиссия в исходящих колонках, колонки комиссии пусты, чтобы не считать её дважды
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a call of a method only Etherscan names WHEN convert THEN the comment says its meaning is unknown`() {
        // Arrange
        val tx = tx(
            call = call(
                to = ROUTER,
                value = "0",
                isOutgoing = true,
                fee = "0.003",
                method = "0xdeadbeef",
                name = "mint(uint256 a)",
            ),
        )
        val type = TxType.ContractCall(methodId = "0xdeadbeef", methodName = "mint")

        // Act
        val actual = converted(tx, type, network("0.003"))

        // Assert
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: ContractCall (вызов контракта без известного смысла, метод 0xdeadbeef, имя mint)
                2. Комиссия: сети, 0.003 ETH
                3. Снятие из yield: нет
                4. Провайдер: Etherscan
                5. call: есть, internal: 0, token: 0
                6. метод 0xdeadbeef, Etherscan: mint
                7. Предполагаю: вызов контракта без движения активов, только комиссия
                8. Предполагаю: метод mint известен Etherscan, но приложению его смысл неизвестен: по ногам
                9. Понимаю: записано строкой Fee: комиссия в исходящих колонках, колонки комиссии пусты, чтобы не считать её дважды
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a gasless transfer WHEN convert THEN the fee goes to its columns and the payment to the asset ones`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "10", isOutgoing = true, method = GASLESS_ID, name = GASLESS_NAME),
                tokenTransfer(amount = "0.1", isOutgoing = true, counterparty = COLLECTOR, method = GASLESS_ID),
            ),
        )
        val type = transferType(usdcAmount("10"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converted(tx, type, TxFeeType.Gasless(fee = usdcAmount("0.1")))

        // Assert
        assertThat(actual).isEqualTo(
            BlockpitRow(
                date = DATE,
                integrationName = INTEGRATION_NAME,
                label = "Withdrawal",
                outgoingAsset = "USDC",
                outgoingAmount = "10",
                incomingAsset = "",
                incomingAmount = "",
                feeAsset = "USDC",
                feeAmount = "0.1",
                comment = """
                    1. Тип: Transfer (обычный перевод)
                    2. Комиссия: газлесс, 0.1 USDC
                    3. Снятие из yield: нет
                    4. Провайдер: Etherscan
                    5. call: нет, internal: 0, token: 2
                    6. метод 0xf9b181bf, Etherscan: gaslessTransaction
                    7. Понимаю: перевод токена USDC наружу
                """.trimIndent(),
                trxId = HASH,
                address = ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN a gasless transaction that holds only the fee WHEN convert THEN it is a Fee row`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "0.5", isOutgoing = true, counterparty = COLLECTOR, method = GASLESS_ID),
            ),
        )

        // Act
        val actual = converted(tx, TxType.FeePayment, TxFeeType.Gasless(fee = usdcAmount("0.5")))

        // Assert
        assertThat(actual.label).isEqualTo("Fee")
        assertThat(actual.outgoingAsset).isEqualTo("USDC")
        assertThat(actual.outgoingAmount).isEqualTo("0.5")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.feeAsset).isEmpty()
        assertThat(actual.feeAmount).isEmpty()
        assertThat(actual.comment).isEqualTo(
            """
                1. Тип: FeePayment (в транзакции видна только оплата комиссии)
                2. Комиссия: газлесс, 0.5 USDC
                3. Провайдер: Etherscan
                4. call: нет, internal: 0, token: 1
                5. метод 0xf9b181bf, Etherscan: нет
                6. Понимаю: записано строкой Fee: комиссия в исходящих колонках, колонки комиссии пусты, чтобы не считать её дважды
            """.trimIndent(),
        )
    }

    @Test
    fun `GIVEN a gasless swap WHEN convert THEN the fee leg is left out of the columns and listed in the comment`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "10", isOutgoing = true, method = GASLESS_ID, name = GASLESS_NAME),
                tokenTransfer(amount = "3", isOutgoing = false, symbol = "DAI", contract = DAI_CONTRACT),
                tokenTransfer(amount = "0.1", isOutgoing = true, counterparty = COLLECTOR),
            ),
        )
        val type = TxType.Swap(from = usdcAmount("10"), to = usdcAmount("3", symbol = "DAI", contract = DAI_CONTRACT))

        // Act
        val actual = converted(tx, type, TxFeeType.Gasless(fee = usdcAmount("0.1")))

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("USDC")
        assertThat(actual.outgoingAmount).isEqualTo("10")
        assertThat(actual.incomingAsset).isEqualTo("DAI")
        assertThat(actual.incomingAmount).isEqualTo("3")
        assertThat(actual.feeAmount).isEqualTo("0.1")
        assertThat(actual.comment.lines().drop(6)).containsExactly(
            "7. Понимаю: ног 3: -10 USDC → 0x1111…1111 (token), +3 DAI ← 0x3333…3333 (token), " +
                "-0.1 USDC → 0xaf72…c8e5 (token, комиссия газлесс)",
        )
    }

    @Test
    fun `GIVEN a gasless fee that no single leg paid WHEN convert THEN the columns come from the type`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "10", isOutgoing = true),
                tokenTransfer(amount = "0.3", isOutgoing = true, counterparty = COLLECTOR),
                tokenTransfer(amount = "0.2", isOutgoing = true, counterparty = COLLECTOR),
            ),
        )
        val type = transferType(usdcAmount("10"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converted(tx, type, TxFeeType.Gasless(fee = usdcAmount("0.5")))

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("USDC")
        assertThat(actual.outgoingAmount).isEqualTo("10")
        assertThat(actual.feeAmount).isEqualTo("0.5")
        assertThat(actual.comment).contains("Понимаю: ног 3:")
        assertThat(actual.comment).doesNotContain("в колонки не разложено")
    }

    @Test
    fun `GIVEN a transaction with nine legs WHEN convert THEN eight are listed with their counterparties`() {
        // Arrange
        val tx = tx(
            call = call(to = ROUTER, value = "0", isOutgoing = true, fee = "0.001"),
            tokenTransfers = ('A'..'E').map { tokenTransfer(amount = "1", isOutgoing = true, symbol = "$it") } +
                ('F'..'I').map { tokenTransfer(amount = "2", isOutgoing = false, symbol = "$it") },
        )
        val type = TxType.ContractCall(methodId = null, methodName = null)

        // Act
        val actual = converted(tx, type, network("0.001"))

        // Assert
        val remark = actual.comment.lines().first { "ног: уходит" in it }
        assertThat(remark).startsWith(
            "7. Не понимаю: ног: уходит 5, приходит 4, в колонки не разложено: -1 A → 0x1111…1111 (token), ",
        )
        assertThat(remark).contains("+2 H ← 0x3333…3333 (token), …")
        assertThat(remark).doesNotContain("+2 I")
    }

    @Test
    fun `GIVEN a swap whose coin side is two legs WHEN convert THEN the columns come from the type`() {
        // Arrange
        val tx = tx(
            call = call(to = ROUTER, value = "1", isOutgoing = true, fee = "0.004", method = SWAP_ID),
            internalTransfers = listOf(internalTransfer(amount = "0.2", isOutgoing = true, counterparty = INTEGRATOR)),
            tokenTransfers = listOf(tokenTransfer(amount = "2000", isOutgoing = false)),
        )
        val type = TxType.Swap(from = coinAmount("1.2"), to = usdcAmount("2000"))

        // Act
        val actual = converted(tx, type, network("0.004"))

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.outgoingAmount).isEqualTo("1.2")
        assertThat(actual.incomingAsset).isEqualTo("USDC")
        assertThat(actual.incomingAmount).isEqualTo("2000")
        assertThat(actual.comment.lines().drop(6)).containsExactly(
            "7. Понимаю: ног 3: -1 ETH → 0x4444…4444 (call), -0.2 ETH → 0x5555…5555 (internal), " +
                "+2000 USDC ← 0x3333…3333 (token)",
        )
    }

    @Test
    fun `GIVEN a swap in a transaction nobody did for the address WHEN convert THEN there is no row`() {
        // Arrange
        val tx = tx(
            call = null,
            tokenTransfers = listOf(
                tokenTransfer(amount = "10", isOutgoing = true),
                tokenTransfer(amount = "3", isOutgoing = false, symbol = "DAI", contract = DAI_CONTRACT),
            ),
        )
        val type = TxType.Swap(from = usdcAmount("10"), to = usdcAmount("3", symbol = "DAI", contract = DAI_CONTRACT))

        // Act
        val actual = converter.convert(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN a transfer with a yield withdrawal WHEN convert THEN the withdrawal stays out of the columns`() {
        // Arrange
        val tx = tx(
            call = call(to = RECIPIENT, value = "0", isOutgoing = true, fee = "0.001"),
            tokenTransfers = listOf(
                tokenTransfer(amount = "8", isOutgoing = false, counterparty = MODULE),
                tokenTransfer(amount = "8", isOutgoing = true),
            ),
        )
        val type = transferType(
            amount = usdcAmount("8"),
            isOutgoing = true,
            counterparty = RECIPIENT,
            yieldWithdrawal = yieldWithdrawType(USDC_CONTRACT, amount = usdcAmount("7.9"), moduleAddress = MODULE),
        )

        // Act
        val actual = converter.convert(tx, type, network("0.001"))

        // Assert
        assertThat(actual).hasSize(2)
        val (main, withdrawal) = actual
        assertThat(main.label).isEqualTo("Withdrawal")
        assertThat(main.outgoingAsset).isEqualTo("USDC")
        assertThat(main.outgoingAmount).isEqualTo("8")
        assertThat(main.incomingAsset).isEmpty()
        assertThat(main.feeAmount).isEqualTo("0.001")
        assertThat(main.comment.lines().take(3)).containsExactly(
            "1. Тип: Transfer со снятием из yield (обычный перевод, перед которым средства сняты из yield-модуля)",
            "2. Комиссия: сети, 0.001 ETH",
            "3. Снятие из yield: есть, 7.9 USDC (токен 0xa0b8…eb48, модуль 0x4545…4545), " +
                "записано второй строкой Deposit",
        ).inOrder()
        assertThat(withdrawal).isEqualTo(
            BlockpitRow(
                date = DATE,
                integrationName = INTEGRATION_NAME,
                label = "Deposit",
                outgoingAsset = "",
                outgoingAmount = "",
                incomingAsset = "USDC",
                incomingAmount = "7.9",
                feeAsset = "",
                feeAmount = "",
                comment = """
                    1. Тип: Yield.Withdraw, вторая строка транзакции (основная: Transfer): снятие из yield перед ней
                    2. Комиссия: на основной строке с тем же Trx. ID
                    3. Провайдер: Etherscan
                    4. call: есть, internal: 0, token: 2
                    5. метода нет
                    6. Понимаю: вторая строка транзакции: вклад в yield записан как Withdrawal, поэтому снятие записано как Deposit
                    7. Предполагаю: yield-модуль: актив уходит в протокол или возвращается, не продажа
                    8. Предполагаю: в шаблоне Blockpit нет метки DeFi Transfer: после импорта заменить метку строки и ту же поставить на выходе
                """.trimIndent(),
                trxId = HASH,
                address = ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN a swap that came with a yield withdrawal WHEN convert THEN a Trade and a Deposit of the withdrawal`() {
        // Arrange
        val tx = tx(
            call = call(to = ROUTER, value = "0", isOutgoing = true, fee = "0.001", method = SWAP_ID),
            tokenTransfers = listOf(
                tokenTransfer(amount = "8", isOutgoing = false, counterparty = MODULE),
                tokenTransfer(amount = "8", isOutgoing = true),
                tokenTransfer(amount = "3", isOutgoing = false, symbol = "DAI", contract = DAI_CONTRACT),
            ),
        )
        val type = TxType.Swap(
            from = usdcAmount("8"),
            to = usdcAmount("3", symbol = "DAI", contract = DAI_CONTRACT),
            yieldWithdrawal = yieldWithdrawType(USDC_CONTRACT, amount = usdcAmount("8"), moduleAddress = MODULE),
        )

        // Act
        val actual = converter.convert(tx, type, network("0.001"))

        // Assert
        val (trade, withdrawal) = actual
        assertThat(trade.label).isEqualTo("Trade")
        assertThat(trade.outgoingAmount).isEqualTo("8")
        assertThat(trade.incomingAsset).isEqualTo("DAI")
        assertThat(trade.incomingAmount).isEqualTo("3")
        assertThat(trade.comment.lines()[2]).isEqualTo(
            "3. Снятие из yield: есть, 8 USDC (токен 0xa0b8…eb48, модуль 0x4545…4545), записано второй строкой Deposit",
        )
        assertThat(withdrawal.label).isEqualTo("Deposit")
        assertThat(withdrawal.incomingAsset).isEqualTo("USDC")
        assertThat(withdrawal.incomingAmount).isEqualTo("8")
        assertThat(withdrawal.trxId).isEqualTo(trade.trxId)
    }

    @Test
    fun `GIVEN a stake whose legs do not fit the columns WHEN convert THEN the staked amount is outgoing`() {
        // Arrange
        val tx = tx(
            call = call(to = VALIDATOR, value = "0", isOutgoing = true, fee = "0.001"),
            tokenTransfers = listOf(
                tokenTransfer(amount = "1", isOutgoing = true, symbol = "POL", contract = DAI_CONTRACT),
                tokenTransfer(amount = "1000", isOutgoing = false, symbol = "SHARE", contract = USDC_CONTRACT),
                tokenTransfer(amount = "0.1", isOutgoing = false, symbol = "POL", contract = DAI_CONTRACT),
            ),
        )
        val type = stakeType(
            amount = usdcAmount("1", symbol = "POL", contract = DAI_CONTRACT),
            validatorAddress = VALIDATOR,
        )

        // Act
        val actual = converted(tx, type, network("0.001"))

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("POL")
        assertThat(actual.outgoingAmount).isEqualTo("1")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.comment).doesNotContain("в колонки не разложено")
    }

    @Test
    fun `GIVEN a staking withdrawal of two legs WHEN convert THEN the whole amount is incoming`() {
        // Arrange
        val tx = tx(
            call = call(to = VALIDATOR, value = "0", isOutgoing = true, fee = "0.001"),
            internalTransfers = listOf(
                internalTransfer(amount = "0.01", counterparty = VALIDATOR),
                internalTransfer(amount = "0.5", counterparty = VALIDATOR),
            ),
        )
        val type = stakeWithdrawType(amount = coinAmount("0.51"), validatorAddress = VALIDATOR)

        // Act
        val actual = converted(tx, type, network("0.001"))

        // Assert
        assertThat(actual.outgoingAsset).isEmpty()
        assertThat(actual.incomingAsset).isEqualTo("ETH")
        assertThat(actual.incomingAmount).isEqualTo("0.51")
    }

    @Test
    fun `GIVEN a top-up of the own module made by the relayer WHEN convert THEN the supplied amount is outgoing`() {
        // Arrange
        val tx = tx(call = null, tokenTransfers = listOf(tokenTransfer("10", isOutgoing = true, counterparty = MODULE)))
        val type = yieldTopUpType(amount = usdcAmount("10"), moduleAddress = MODULE)

        // Act
        val actual = converted(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual.outgoingAsset).isEqualTo("USDC")
        assertThat(actual.outgoingAmount).isEqualTo("10")
        assertThat(actual.comment).doesNotContain("подделку события")
    }

    @Test
    fun `GIVEN a top-up whose outgoing leg goes elsewhere than the module WHEN convert THEN there is no row`() {
        // Arrange
        val tx = tx(call = null, tokenTransfers = listOf(tokenTransfer("10", isOutgoing = true, counterparty = SENDER)))
        val type = yieldTopUpType(amount = usdcAmount("10"), moduleAddress = MODULE)

        // Act
        val actual = converter.convert(tx, type, TxFeeType.None)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN a transfer that failed WHEN convert THEN the asset columns stay empty whatever the type asked for`() {
        // Arrange
        val failed = TxInfo.TransactionStatus.Failed
        val tx = tx(call = call(to = RECIPIENT, value = "1", isOutgoing = true, fee = "0.002", status = failed))
        val type = transferType(coinAmount("1"), isOutgoing = true, counterparty = RECIPIENT)

        // Act
        val actual = converted(tx, type, network("0.002"))

        // Assert
        assertThat(actual.label).isEqualTo("Fee")
        assertThat(actual.outgoingAsset).isEqualTo("ETH")
        assertThat(actual.outgoingAmount).isEqualTo("0.002")
        assertThat(actual.incomingAsset).isEmpty()
        assertThat(actual.feeAmount).isEmpty()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Labels {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a transaction WHEN convert THEN the label follows what the columns hold`(model: LabelModel) {
            // Act
            val actual = converted(model.tx, model.type, model.feeType)

            // Assert
            assertThat(actual.label).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN a stake WHEN convert THEN the comment asks to set Stake Transfer in Blockpit`() {
            // Arrange
            val tx = tx(call = call(to = VALIDATOR, value = "1", fee = "0.001"))
            val type = stakeType(amount = coinAmount("1"), validatorAddress = VALIDATOR)

            // Act
            val actual = converted(tx, type, network("0.001"))

            // Assert
            assertThat(actual.label).isEqualTo("Withdrawal")
            assertThat(actual.comment).contains("Предполагаю: в шаблоне Blockpit нет метки Stake Transfer")
            assertThat(actual.comment).doesNotContain("DeFi Transfer")
        }

        @Test
        fun `GIVEN a yield deposit WHEN convert THEN the comment asks to set DeFi Transfer in Blockpit`() {
            // Arrange
            val tx = tx(
                call = call(to = MODULE, value = "0", fee = "0.001"),
                tokenTransfers = listOf(tokenTransfer(amount = "10", isOutgoing = true, counterparty = MODULE)),
            )
            val type = yieldDepositType(USDC_CONTRACT, usdcAmount("10"), MODULE)

            // Act
            val actual = converted(tx, type, network("0.001"))

            // Assert
            assertThat(actual.label).isEqualTo("Withdrawal")
            assertThat(actual.comment).contains("Предполагаю: в шаблоне Blockpit нет метки DeFi Transfer")
            assertThat(actual.comment).doesNotContain("Stake Transfer")
        }

        @Test
        fun `GIVEN a failed transfer that held a yield withdrawal WHEN convert THEN only the Fee row is written`() {
            // Arrange
            val failed = TxInfo.TransactionStatus.Failed
            val tx = tx(call = call(to = RECIPIENT, value = "0", fee = "0.001", status = failed))
            val type = transferType(
                amount = usdcAmount("8"),
                isOutgoing = true,
                counterparty = RECIPIENT,
                yieldWithdrawal = yieldWithdrawType(USDC_CONTRACT, amount = usdcAmount("8"), moduleAddress = MODULE),
            )

            // Act
            val actual = converter.convert(tx, type, network("0.001"))

            // Assert
            assertThat(actual.map(BlockpitRow::label)).containsExactly("Fee")
            assertThat(actual.single().comment.lines()[2]).isEqualTo(
                "3. Снятие из yield: есть, 8 USDC (токен 0xa0b8…eb48, модуль 0x4545…4545), второй строкой не записано",
            )
        }

        @Test
        fun `GIVEN a withdrawal from yield that is the whole transaction WHEN convert THEN it is one Deposit row`() {
            // Arrange
            val tx = tx(
                call = call(to = MODULE, value = "0", fee = "0.001"),
                tokenTransfers = listOf(tokenTransfer(amount = "10", isOutgoing = false, counterparty = MODULE)),
            )
            val type = yieldWithdrawType(USDC_CONTRACT, amount = usdcAmount("10"), moduleAddress = MODULE)

            // Act
            val actual = converter.convert(tx, type, network("0.001"))

            // Assert
            assertThat(actual.map(BlockpitRow::label)).containsExactly("Deposit")
            assertThat(actual.single().incomingAmount).isEqualTo("10")
        }

        @Test
        fun `GIVEN a stake that only cost a fee WHEN convert THEN the comment does not ask to change the label`() {
            // Arrange
            val tx = tx(call = call(to = VALIDATOR, value = "0", fee = "0.001"))
            val type = TxType.Staking.Unstake(amount = null, validatorAddress = VALIDATOR)

            // Act
            val actual = converted(tx, type, network("0.001"))

            // Assert
            assertThat(actual.label).isEqualTo("Fee")
            assertThat(actual.comment).doesNotContain("Stake Transfer")
        }

        @Test
        fun `GIVEN an unstake that burnt the shares of the validator and paid the rewards WHEN convert THEN a deposit`() {
            // Arrange
            val tx = tx(
                call = call(to = VALIDATOR, value = "0", fee = "0.001"),
                tokenTransfers = listOf(
                    tokenTransfer(amount = "1000", isOutgoing = true, symbol = "", contract = VALIDATOR),
                    tokenTransfer(amount = "0.11", isOutgoing = false, symbol = "POL", contract = "0xpol"),
                ),
            )
            val type = TxType.Staking.Unstake(amount = null, validatorAddress = VALIDATOR)

            // Act
            val actual = converted(tx, type, network("0.001"))

            // Assert
            assertThat(actual.label).isEqualTo("Deposit")
            assertThat(actual.outgoingAsset).isEmpty()
            assertThat(actual.incomingAsset).isEqualTo("POL")
            assertThat(actual.incomingAmount).isEqualTo("0.11")
        }

        @Test
        fun `GIVEN an unstake that only burnt the shares of the validator WHEN convert THEN the fee is all the row says`() {
            // Arrange
            val tx = tx(
                call = call(to = VALIDATOR, value = "0", fee = "0.001"),
                tokenTransfers = listOf(
                    tokenTransfer(amount = "1000", isOutgoing = true, symbol = "", contract = VALIDATOR),
                ),
            )
            val type = TxType.Staking.Unstake(amount = null, validatorAddress = VALIDATOR)

            // Act
            val actual = converted(tx, type, network("0.001"))

            // Assert
            assertThat(actual.label).isEqualTo("Fee")
            assertThat(actual.outgoingAsset).isEqualTo(coin.symbol)
        }

        @Test
        fun `GIVEN a plain transfer WHEN convert THEN the comment does not ask to change the label`() {
            // Arrange
            val tx = tx(call = call(to = RECIPIENT, value = "0.5", fee = "0.001"))
            val type = transferType(coinAmount("0.5"), isOutgoing = true, counterparty = RECIPIENT)

            // Act
            val actual = converted(tx, type, network("0.001"))

            // Assert
            assertThat(actual.comment).doesNotContain("Transfer в Blockpit")
            assertThat(actual.comment).doesNotContain("Stake Transfer")
            assertThat(actual.comment).doesNotContain("DeFi Transfer")
        }

        private fun provideTestModels() = listOf(
            LabelModel(
                tx = tx(call = call(to = RECIPIENT, value = "0.5", fee = "0.00021")),
                type = transferType(coinAmount("0.5"), isOutgoing = true, counterparty = RECIPIENT),
                feeType = network("0.00021"),
                expected = "Withdrawal",
            ),
            LabelModel(
                tx = tx(call = call(from = SENDER, to = ADDRESS, value = "1", isOutgoing = false)),
                type = transferType(coinAmount("1"), isOutgoing = false, counterparty = SENDER),
                feeType = TxFeeType.None,
                expected = "Deposit",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = ROUTER, value = "1", fee = "0.004", method = SWAP_ID),
                    tokenTransfers = listOf(tokenTransfer(amount = "2000", isOutgoing = false)),
                ),
                type = TxType.Swap(from = coinAmount("1"), to = usdcAmount("2000")),
                feeType = network("0.004"),
                expected = "Trade",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = RECIPIENT, value = "1", fee = "0.002", status = TxInfo.TransactionStatus.Failed),
                ),
                type = transferType(coinAmount("1"), isOutgoing = true, counterparty = RECIPIENT),
                feeType = network("0.002"),
                expected = "Fee",
            ),
            LabelModel(
                tx = tx(call = call(to = USDC_CONTRACT, value = "0", fee = "0.0005", method = APPROVE_ID)),
                type = TxType.Approve(spender = RECIPIENT, tokenContract = USDC_CONTRACT, allowance = usdcAmount("5")),
                feeType = network("0.0005"),
                expected = "Fee",
            ),
            LabelModel(
                tx = tx(call = call(to = ROUTER, value = "0", fee = "0.003", method = "0xdeadbeef")),
                type = TxType.ContractCall(methodId = "0xdeadbeef", methodName = null),
                feeType = network("0.003"),
                expected = "Fee",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = ROUTER, value = "0", fee = "0.001", method = "0xdeadbeef"),
                    tokenTransfers = listOf(tokenTransfer(amount = "5", isOutgoing = false)),
                ),
                type = TxType.ContractCall(
                    methodId = "0xdeadbeef",
                    methodName = null,
                    transfer = transferType(usdcAmount("5"), isOutgoing = false, counterparty = TOKEN_SENDER),
                ),
                feeType = network("0.001"),
                expected = "Deposit",
            ),
            LabelModel(
                tx = tx(call = call(to = VALIDATOR, value = "1", fee = "0.001")),
                type = stakeType(amount = coinAmount("1"), validatorAddress = VALIDATOR),
                feeType = network("0.001"),
                expected = "Withdrawal",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = VALIDATOR, value = "0", fee = "0.001"),
                    internalTransfers = listOf(internalTransfer(amount = "0.5", counterparty = VALIDATOR)),
                ),
                type = stakeWithdrawType(amount = coinAmount("0.5"), validatorAddress = VALIDATOR),
                feeType = network("0.001"),
                expected = "Deposit",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = VALIDATOR, value = "0", fee = "0.001"),
                    internalTransfers = listOf(internalTransfer(amount = "0.1", counterparty = VALIDATOR)),
                ),
                type = claimRewardsType(amount = coinAmount("0.1")),
                feeType = network("0.001"),
                expected = "Staking",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = ROUTER, value = "0", fee = "0.001"),
                    tokenTransfers = listOf(tokenTransfer(amount = "5", isOutgoing = false)),
                ),
                type = incentiveClaimType(reward = usdcAmount("5")),
                feeType = network("0.001"),
                expected = "Interest",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = MODULE, value = "0", fee = "0.001"),
                    tokenTransfers = listOf(tokenTransfer(amount = "10", isOutgoing = true, counterparty = MODULE)),
                ),
                type = yieldDepositType(USDC_CONTRACT, usdcAmount("10"), MODULE),
                feeType = network("0.001"),
                expected = "Withdrawal",
            ),
            LabelModel(
                tx = tx(
                    call = call(to = MODULE, value = "0", fee = "0.001"),
                    tokenTransfers = listOf(tokenTransfer(amount = "10.5", isOutgoing = false, counterparty = MODULE)),
                ),
                type = yieldExitType(USDC_CONTRACT, usdcAmount("10.5"), MODULE),
                feeType = network("0.001"),
                expected = "Deposit",
            ),
            LabelModel(
                tx = tx(call = call(to = MODULE, value = "0", fee = "0.001")),
                type = TxType.Yield.DeployModule(moduleAddress = MODULE),
                feeType = network("0.001"),
                expected = "Fee",
            ),
            LabelModel(
                tx = tx(
                    call = null,
                    tokenTransfers = listOf(
                        tokenTransfer(amount = "0.5", isOutgoing = true, counterparty = COLLECTOR, method = GASLESS_ID),
                    ),
                ),
                type = TxType.FeePayment,
                feeType = TxFeeType.Gasless(fee = usdcAmount("0.5")),
                expected = "Fee",
            ),
        )
    }

    data class LabelModel(
        val tx: EtherscanTransaction,
        val type: TxType,
        val feeType: TxFeeType,
        val expected: String,
    )

    private fun converted(tx: EtherscanTransaction, type: TxType, feeType: TxFeeType): BlockpitRow =
        converter.convert(tx, type, feeType).single()

    private fun network(fee: String) = TxFeeType.Network(fee = coinAmount(fee))

    private fun coinAmount(value: String) = coinAmount(coin, BigDecimal(value))

    private fun usdcAmount(value: String, symbol: String = "USDC", contract: String = USDC_CONTRACT) = tokenAmount(
        network = coin.network,
        contractAddress = contract,
        symbol = symbol,
        decimals = 6,
        value = BigDecimal(value),
    )

    private fun tx(
        call: EtherscanTransaction.Call?,
        internalTransfers: List<EtherscanTransaction.InternalTransfer> = emptyList(),
        tokenTransfers: List<EtherscanTransaction.TokenTransfer> = emptyList(),
    ) = EtherscanTransaction(
        hash = HASH,
        blockNumber = 100L,
        timestampMillis = TIMESTAMP_MILLIS,
        call = call,
        internalTransfers = internalTransfers,
        tokenTransfers = tokenTransfers,
    )

    @Suppress("LongParameterList")
    private fun call(
        from: String = ADDRESS,
        to: String? = RECIPIENT,
        value: String,
        isOutgoing: Boolean = true,
        fee: String? = null,
        status: TxInfo.TransactionStatus = TxInfo.TransactionStatus.Confirmed,
        method: String? = null,
        name: String? = null,
    ) = EtherscanTransaction.Call(
        from = from,
        to = to,
        value = BigDecimal(value),
        isOutgoing = isOutgoing,
        status = status,
        fee = fee?.let(::BigDecimal),
        methodId = method,
        functionName = name,
        callData = null,
    )

    private fun internalTransfer(
        amount: String,
        isOutgoing: Boolean = false,
        counterparty: String = ROUTER,
    ) = EtherscanTransaction.InternalTransfer(
        from = if (isOutgoing) ADDRESS else counterparty,
        to = if (isOutgoing) counterparty else ADDRESS,
        amount = BigDecimal(amount),
        isOutgoing = isOutgoing,
        type = "call",
        traceId = "0",
        status = TxInfo.TransactionStatus.Confirmed,
    )

    @Suppress("LongParameterList")
    private fun tokenTransfer(
        amount: String,
        isOutgoing: Boolean,
        symbol: String = "USDC",
        contract: String = USDC_CONTRACT,
        counterparty: String = if (isOutgoing) RECIPIENT else TOKEN_SENDER,
        reputation: Reputation? = Reputation.Neutral,
        method: String? = null,
        name: String? = null,
    ) = EtherscanTransaction.TokenTransfer(
        from = if (isOutgoing) ADDRESS else counterparty,
        to = if (isOutgoing) counterparty else ADDRESS,
        token = SdkToken(name = "$symbol token", symbol = symbol, contractAddress = contract, decimals = 6),
        amount = BigDecimal(amount),
        isOutgoing = isOutgoing,
        reputation = reputation,
        methodId = method,
        functionName = name,
        callData = null,
    )

    private companion object {
        const val HASH = "0xhash"
        const val INTEGRATION_NAME = "My wallet / Main account / Ethereum"
        const val TIMESTAMP_MILLIS = 1_622_622_632_000L
        const val DATE = "02.06.2021 08:30:32"
        const val ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        const val RECIPIENT = "0x1111111111111111111111111111111111111111"
        const val SENDER = "0x2222222222222222222222222222222222222222"
        const val TOKEN_SENDER = "0x3333333333333333333333333333333333333333"
        const val ROUTER = "0x4444444444444444444444444444444444444444"
        const val INTEGRATOR = "0x5555555555555555555555555555555555555555"
        const val COLLECTOR = "0xaf722f46145fbb106379d506ed3a5b96f110c8e5"
        const val MODULE = "0x4545454545454545454545454545454545454545"
        const val VALIDATOR = "0x6666666666666666666666666666666666666666"
        const val USDC_CONTRACT = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val DAI_CONTRACT = "0x6b175474e89094c44da98b954eedeac495271d0f"
        const val TRANSFER_ID = "0xa9059cbb"
        const val APPROVE_ID = "0x095ea7b3"
        const val SWAP_ID = "0x12aa3caf"
        const val GASLESS_ID = "0xf9b181bf"
        const val TRANSFER_NAME = "transfer(address _to, uint256 _value)"
        const val GASLESS_NAME = "gaslessTransaction(bytes a)"
    }
}