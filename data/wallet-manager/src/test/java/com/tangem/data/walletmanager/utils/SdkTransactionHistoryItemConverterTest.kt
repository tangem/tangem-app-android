package com.tangem.data.walletmanager.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.Token
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.blockchain.common.address.Address
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.models.network.SdkAmountType
import com.tangem.domain.walletmanager.model.SmartContractMethod
import com.tangem.domain.models.network.TxInfo
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyEnterWithNativeCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyExitNativeCallData
import com.tangem.blockchain.yieldsupply.providers.ethereum.yield.EthereumYieldSupplyWithdrawNativeCallData
import com.tangem.domain.models.currency.CryptoCurrency
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SdkTransactionHistoryItemConverterTest {

    private val jointNetwork = MockCryptoCurrencyFactory().ethereum.network.let { network ->
        val derivationPath = Network.DerivationPath.Joint(value = "m/44'/60'/888888'/0/2")
        network.copy(
            id = Network.ID(rawId = network.id.rawId, derivationPath = derivationPath),
            derivationPath = derivationPath,
        )
    }

    private val converter = createConverter()

    @ParameterizedTest
    @ProvideTestModels
    fun interactionAddress(model: InteractionModel) {
        // Act
        val actual = converter.convert(item(type = model.type, isOutgoing = model.isOutgoing)).interactionAddressType

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        InteractionModel(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = true,
            expected = TxInfo.InteractionAddressType.User(RECIPIENT),
        ),
        InteractionModel(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = false,
            expected = TxInfo.InteractionAddressType.User(SENDER),
        ),
        // The wallet called a contract: the contract is who it dealt with
        InteractionModel(
            type = TransactionHistoryItem.TransactionType.ContractMethod(id = "0x0779afe6", callData = null),
            isOutgoing = true,
            expected = TxInfo.InteractionAddressType.User(RECIPIENT),
        ),
        // A token arrived inside someone else's contract call: the destination is the wallet, the sender is the
        // counterparty
        InteractionModel(
            type = TransactionHistoryItem.TransactionType.ContractMethod(id = "0x0779afe6", callData = null),
            isOutgoing = false,
            expected = TxInfo.InteractionAddressType.User(SENDER),
        ),
        InteractionModel(
            type = TransactionHistoryItem.TransactionType.ContractMethodName(name = "withdraw", callData = null),
            isOutgoing = false,
            expected = TxInfo.InteractionAddressType.User(SENDER),
        ),
    )

    @Test
    fun `GIVEN a joint token transfer record WHEN convert THEN the row is what the Safe did`() {
        // Arrange — the token's record carries the calldata of the Safe execution that sent it
        val usdt = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum).copy(network = jointNetwork)
        val jointConverter = createConverter(
            smartContractMethods = mapOf(
                "0x6a761202" to SmartContractMethod(info = "Safe", source = null, name = "execTransaction"),
            ),
            currency = usdt,
            networkTokens = setOf(usdt),
            currencyAddresses = listOf(Address(SAFE_ADDRESS)),
        )
        val item = TransactionHistoryItem(
            txHash = "0xhash",
            timestamp = 1_700_000_000_000L,
            isOutgoing = true,
            destinationType = TransactionHistoryItem.DestinationType.Single(
                addressType = TransactionHistoryItem.AddressType.User(SAFE_RECIPIENT),
            ),
            sourceType = TransactionHistoryItem.SourceType.Single(SAFE_ADDRESS),
            status = TransactionHistoryItem.TransactionStatus.Confirmed,
            type = TransactionHistoryItem.TransactionType.ContractMethod(
                id = "0x6a761202",
                callData = EXEC_TOKEN_TRANSFER_CALLDATA,
            ),
            amount = Amount(currencySymbol = usdt.symbol, value = BigDecimal.ONE, decimals = usdt.decimals),
            fee = Amount(value = BigDecimal("0.0001"), blockchain = Blockchain.Ethereum),
        )
        val refundCap = SdkAmount(currencySymbol = "ETH", value = BigDecimal("0.063191780646394000"), decimals = 18)
        val amount = BigDecimal(1_000_000).movePointLeft(usdt.decimals)

        // Act
        val actual = jointConverter.convert(item)

        // Assert
        assertThat(actual).isEqualTo(
            TxInfo.Single(
                txHash = "0xhash",
                timestampInMillis = 1_700_000_000_000L,
                isOutgoing = true,
                destinationType = TxInfo.DestinationType.Single(TxInfo.AddressType.User(SAFE_RECIPIENT)),
                sourceType = TxInfo.SourceType.Single(SAFE_ADDRESS),
                interactionAddressType = TxInfo.InteractionAddressType.User(SAFE_RECIPIENT),
                status = TxInfo.TransactionStatus.Confirmed,
                type = TxInfo.TransactionType.Joint.Transfer(
                    recipient = SAFE_RECIPIENT,
                    amount = amount,
                    refundCap = refundCap,
                    signaturesCount = 2,
                ),
                amount = amount,
                fee = refundCap,
            ),
        )
    }

    @Test
    fun `GIVEN a joint token transfer refunded in that token WHEN convertList THEN the refund is its fee`() {
        // Arrange — the token's history lists the Safe's two transfers of one execution as two records
        val usdc = MockCryptoCurrencyFactory().createToken(Blockchain.Ethereum).copy(network = jointNetwork)
        val converter = createConverter(
            smartContractMethods = mapOf(
                "0x6a761202" to SmartContractMethod(info = "Safe", source = null, name = "execTransaction"),
            ),
            jointRefundReceiver = RELAYER,
            currency = usdc,
            networkTokens = setOf(usdc),
            currencyAddresses = listOf(Address(SAFE_ADDRESS)),
        )

        // Act
        val actual = converter.convertList(
            listOf(
                safeTokenLeg(to = SAFE_RECIPIENT, value = BigDecimal.ONE),
                safeTokenLeg(to = RELAYER, value = REFUND),
            ),
        )

        // Assert
        val row = actual.single() as TxInfo.MultiTransfer
        assertThat(row.amount).isEqualTo(BigDecimal.ONE)
        assertThat(row.isOutgoing).isTrue()
        assertThat(row.destinationType)
            .isEqualTo(TxInfo.DestinationType.Single(TxInfo.AddressType.User(SAFE_RECIPIENT)))
        assertThat(row.gaslessFee?.amount).isEqualTo(REFUND)
    }

    @Test
    fun `GIVEN a Safe transfer and its refund WHEN convertList THEN one outgoing row with the refund as its fee`() {
        // Arrange — Etherscan lists the refund first and keeps the relayer's zero call
        val converter = jointCoinConverter()

        // Act
        val actual = converter.convertList(
            listOf(
                relayerCall(),
                safeCoinLeg(to = RELAYER, value = REFUND),
                safeCoinLeg(to = SAFE_RECIPIENT, value = BigDecimal.TEN),
            ),
        )

        // Assert
        val row = actual.single() as TxInfo.MultiTransfer
        assertThat(row.amount).isEqualTo(BigDecimal.TEN)
        assertThat(row.isOutgoing).isTrue()
        assertThat(row.destinationType)
            .isEqualTo(TxInfo.DestinationType.Single(TxInfo.AddressType.User(SAFE_RECIPIENT)))
        assertThat(row.gaslessFee?.amount).isEqualTo(REFUND)
        assertThat(row.transfers.map { it.type })
            .containsExactly(TxInfo.TransactionType.Transfer, TxInfo.TransactionType.GaslessFee)
    }

    @Test
    fun `GIVEN only a Safe refund WHEN convertList THEN a network fee row`() {
        // Arrange — a token operation refunded in the coin moves no coin but the refund
        val converter = jointCoinConverter()

        // Act
        val actual = converter.convertList(listOf(relayerCall(), safeCoinLeg(to = RELAYER, value = REFUND)))

        // Assert
        val row = actual.single() as TxInfo.Single
        assertThat(row.type).isEqualTo(TxInfo.TransactionType.GaslessFee)
        assertThat(row.amount).isEqualTo(REFUND)
        assertThat(row.isOutgoing).isTrue()
    }

    @Test
    fun `GIVEN a failed Safe transfer on Blockbook WHEN convertList THEN the row is failed and the refund is not`() {
        // Arrange — Blockbook gives every internal call the status of the transaction
        val converter = jointCoinConverter()
        val failed = TransactionHistoryItem.TransactionStatus.Failed

        // Act
        val actual = converter.convertList(
            listOf(
                safeCoinLeg(to = SAFE_RECIPIENT, value = BigDecimal.TEN, status = failed),
                safeCoinLeg(to = RELAYER, value = REFUND, status = failed),
            ),
        )

        // Assert
        val row = actual.single() as TxInfo.MultiTransfer
        assertThat(row.status).isEqualTo(TxInfo.TransactionStatus.Failed)
        assertThat(row.gaslessFee?.status).isEqualTo(TxInfo.TransactionStatus.Confirmed)
    }

    @Test
    fun `GIVEN an unconfirmed Safe refund WHEN convertList THEN the fee row stays unconfirmed`() {
        // Arrange
        val converter = jointCoinConverter()
        val unconfirmed = TransactionHistoryItem.TransactionStatus.Unconfirmed

        // Act
        val actual = converter.convertList(listOf(safeCoinLeg(to = RELAYER, value = REFUND, status = unconfirmed)))

        // Assert
        assertThat((actual.single() as TxInfo.Single).status).isEqualTo(TxInfo.TransactionStatus.Unconfirmed)
    }

    @Test
    fun `GIVEN only the relayer's zero call WHEN convertList THEN nothing`() {
        // Arrange — a token operation refunded in the token: no coin moved at all
        val converter = jointCoinConverter()

        // Act
        val actual = converter.convertList(listOf(relayerCall()))

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN a personal account paying the relayer address WHEN convertList THEN an ordinary transfer`() {
        // Arrange
        val converter = createConverter(
            currency = MockCryptoCurrencyFactory().ethereum,
            currencyAddresses = listOf(Address(SAFE_ADDRESS)),
        )

        // Act
        val actual = converter.convertList(listOf(safeCoinLeg(to = RELAYER, value = REFUND)))

        // Assert
        assertThat((actual.single() as TxInfo.Single).type).isEqualTo(TxInfo.TransactionType.Transfer)
    }

    @ParameterizedTest
    @MethodSource("provideLendingCalls")
    fun `GIVEN lending call alone WHEN convert THEN lending row sent by the wallet`(model: LendingCallModel) {
        // Arrange
        val call = item(
            type = contractMethod(model.callData),
            isOutgoing = true,
            destination = TransactionHistoryItem.AddressType.Contract(YIELD_MODULE_ADDRESS),
            amount = model.value,
            fee = CALL_FEE,
        )

        // Act
        val actual = lendingConverter.convert(call)

        // Assert
        assertThat(actual).isEqualTo(
            TxInfo.Single(
                txHash = TX_HASH,
                timestampInMillis = 0L,
                isOutgoing = true,
                destinationType = TxInfo.DestinationType.Single(TxInfo.AddressType.Contract(YIELD_MODULE_ADDRESS)),
                sourceType = TxInfo.SourceType.Single(SENDER),
                interactionAddressType = TxInfo.InteractionAddressType.Contract(YIELD_MODULE_ADDRESS),
                status = TxInfo.TransactionStatus.Confirmed,
                type = model.expectedType,
                amount = model.expectedAmount,
                fee = CALL_FEE.toSdkAmount(),
            ),
        )
    }

    private fun provideLendingCalls() = listOf(
        LendingCallModel(
            callData = EthereumYieldSupplyEnterWithNativeCallData.METHOD_ID,
            value = HALF,
            expectedType = TxInfo.TransactionType.Lending.Deposit,
            expectedAmount = HALF,
        ),
        LendingCallModel(
            callData = WITHDRAW_ONE_ETHER_CALLDATA,
            value = BigDecimal.ZERO,
            expectedType = TxInfo.TransactionType.Lending.Withdraw(isEntire = false, requestedAmount = ONE_ETHER),
            expectedAmount = ONE_ETHER,
        ),
        LendingCallModel(
            callData = EthereumYieldSupplyExitNativeCallData.METHOD_ID,
            value = BigDecimal.ZERO,
            expectedType = TxInfo.TransactionType.Lending.Withdraw(isEntire = true, requestedAmount = null),
            expectedAmount = BigDecimal.ZERO,
        ),
    )

    @ParameterizedTest
    @MethodSource("providePayoutOrders")
    fun `GIVEN withdrawal call and module payout WHEN convertList THEN one lending row with the call fee`(
        isPayoutFirst: Boolean,
    ) {
        // Arrange
        val call = item(
            type = contractMethod(EthereumYieldSupplyExitNativeCallData.METHOD_ID),
            isOutgoing = true,
            destination = TransactionHistoryItem.AddressType.Contract(YIELD_MODULE_ADDRESS),
            amount = BigDecimal.ZERO,
            fee = CALL_FEE,
        )
        // The internal transfer that pays the withdrawn coin out of the module, under the call's hash
        val payout = item(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = false,
            destination = TransactionHistoryItem.AddressType.User(SENDER),
            source = YIELD_MODULE_ADDRESS,
            amount = HALF,
        )
        val items = if (isPayoutFirst) listOf(payout, call) else listOf(call, payout)

        // Act
        val actual = lendingConverter.convertList(items).single()

        // Assert
        assertThat(actual.type).isEqualTo(TxInfo.TransactionType.Lending.Withdraw(isEntire = true, requestedAmount = null))
        assertThat(listOf(actual.isOutgoing, actual.amount, actual.fee))
            .containsExactly(true, HALF, CALL_FEE.toSdkAmount())
            .inOrder()
    }

    private fun providePayoutOrders() = listOf(false, true)

    @Test
    fun `GIVEN a Smart Gas withdrawal paid in a token WHEN convertList THEN one lending row with the token fee`() {
        // Arrange
        val tokenFee = Amount(
            token = Token(name = "Tether USD", symbol = "USDT", contractAddress = USDT, decimals = 6),
            value = BigDecimal("1.5"),
        )
        // The SDK reads a relayed call's selector bare from its call data
        val call = item(
            type = contractMethod(
                callData = WITHDRAW_ONE_ETHER_CALLDATA,
                selector = EthereumYieldSupplyWithdrawNativeCallData.METHOD_ID.removePrefix("0x"),
            ),
            isOutgoing = true,
            destination = TransactionHistoryItem.AddressType.Contract(YIELD_MODULE_ADDRESS),
            amount = BigDecimal.ZERO,
            fee = tokenFee,
        )
        val payout = item(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = false,
            destination = TransactionHistoryItem.AddressType.User(SENDER),
            source = YIELD_MODULE_ADDRESS,
            amount = BigDecimal.ONE,
        )

        // Act
        val actual = lendingConverter.convertList(listOf(call, payout)).single()

        // Assert
        assertThat(actual).isEqualTo(
            TxInfo.MultiTransfer(
                amount = BigDecimal.ONE,
                isOutgoing = true,
                type = TxInfo.TransactionType.Lending.Withdraw(isEntire = false, requestedAmount = ONE_ETHER),
                destinationType = TxInfo.DestinationType.Multiple(
                    listOf(
                        TxInfo.AddressType.Contract(YIELD_MODULE_ADDRESS),
                        TxInfo.AddressType.User(SENDER),
                    ),
                ),
                sourceType = TxInfo.SourceType.Multiple(listOf(SENDER, YIELD_MODULE_ADDRESS)),
                interactionAddressType = TxInfo.InteractionAddressType.Multiple(listOf(YIELD_MODULE_ADDRESS)),
                transfers = listOf(lendingConverter.convert(call), lendingConverter.convert(payout)),
            ),
        )
        assertThat(actual.fee).isEqualTo(
            SdkAmount(
                currencySymbol = "USDT",
                value = BigDecimal("1.5"),
                decimals = 6,
                type = SdkAmountType.Token(contractAddress = USDT),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("providePayoutOrders")
    fun `GIVEN a DEX call and its coin payout on a personal coin WHEN convertList THEN only the call row`(
        isPayoutFirst: Boolean,
    ) {
        // Arrange
        val call = item(
            type = contractMethod(SWAP_CALLDATA),
            isOutgoing = true,
            destination = TransactionHistoryItem.AddressType.Contract(DEX_ROUTER),
            amount = BigDecimal.ZERO,
            fee = CALL_FEE,
        )
        val payout = item(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = false,
            destination = TransactionHistoryItem.AddressType.User(SENDER),
            source = DEX_ROUTER,
            amount = HALF,
        )
        val items = if (isPayoutFirst) listOf(payout, call) else listOf(call, payout)

        // Act
        val actual = lendingConverter.convertList(items)

        // Assert
        assertThat(actual).containsExactly(lendingConverter.convert(call))
    }

    @Test
    fun `GIVEN only internal transfers on a personal coin WHEN convertList THEN they stay merged`() {
        // Arrange
        val incoming = item(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = false,
            destination = TransactionHistoryItem.AddressType.User(SENDER),
            source = DEX_ROUTER,
            amount = BigDecimal.ONE,
        )
        val outgoing = item(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = true,
            destination = TransactionHistoryItem.AddressType.User(RECIPIENT),
            source = SENDER,
            amount = HALF,
        )

        // Act
        val actual = lendingConverter.convertList(listOf(incoming, outgoing)).single()

        // Assert
        assertThat(actual).isInstanceOf(TxInfo.MultiTransfer::class.java)
        assertThat(listOf(actual.type, actual.isOutgoing, actual.amount))
            .containsExactly(TxInfo.TransactionType.Transfer, false, HALF)
            .inOrder()
    }

    @Test
    fun `GIVEN a payment that created the account and its activation WHEN convertList THEN two rows in that order`() {
        // Arrange
        val xrpConverter = createConverter(
            currency = MockCryptoCurrencyFactory().createCoin(Blockchain.XRP),
            currencyAddresses = listOf(Address(XRP_WALLET)),
        )
        val payment = xrpItem(
            type = TransactionHistoryItem.TransactionType.Transfer,
            isOutgoing = false,
            source = XRP_SENDER,
            amount = BigDecimal.TEN,
            fee = BigDecimal("0.000012"),
        )
        val activation = xrpItem(
            type = TransactionHistoryItem.TransactionType.AccountActivation,
            isOutgoing = true,
            source = XRP_WALLET,
            amount = BigDecimal.ONE,
            fee = BigDecimal.ZERO,
        )

        // Act
        val actual = xrpConverter.convertList(listOf(payment, activation))

        // Assert
        assertThat(actual).containsExactly(
            xrpConverter.convert(payment),
            xrpConverter.convert(activation),
        ).inOrder()
    }

    private val lendingConverter = createConverter(
        smartContractMethods = mapOf(
            EthereumYieldSupplyEnterWithNativeCallData.METHOD_ID to yieldModuleMethod("enterProtocolByOwnerWithNative"),
            EthereumYieldSupplyWithdrawNativeCallData.METHOD_ID to yieldModuleMethod("withdrawNative"),
            EthereumYieldSupplyExitNativeCallData.METHOD_ID to yieldModuleMethod("withdrawAndDeactivateNative"),
        ),
        currencyAddresses = listOf(Address(SENDER)),
    )

    private fun yieldModuleMethod(name: String) = SmartContractMethod(info = "yieldModule", source = null, name = name)

    private fun contractMethod(callData: String, selector: String = callData.take(SELECTOR_LENGTH)) =
        TransactionHistoryItem.TransactionType.ContractMethod(id = selector, callData = callData)

    private fun Amount.toSdkAmount() = SdkAmount(currencySymbol = currencySymbol, value = value, decimals = decimals)

    @Suppress("LongParameterList")
    private fun createConverter(
        smartContractMethods: Map<String, SmartContractMethod> = emptyMap(),
        jointRefundReceiver: String? = null,
        currency: CryptoCurrency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum),
        networkTokens: Set<CryptoCurrency.Token> = emptySet(),
        currencyAddresses: List<Address> = emptyList(),
    ) = SdkTransactionHistoryItemConverter(
        smartContractMethods = smartContractMethods,
        yieldSupplyAddresses = emptySet(),
        gaslessFeeAddresses = emptySet(),
        jointRefundReceiver = jointRefundReceiver,
        currency = currency,
        networkTokens = networkTokens,
        getCachedTokenInfoUseCase = mockk(relaxed = true),
        currencyAddresses = currencyAddresses,
    )

    internal data class LendingCallModel(
        val callData: String,
        val value: BigDecimal,
        val expectedType: TxInfo.TransactionType,
        val expectedAmount: BigDecimal,
    )

    private fun jointCoinConverter() = createConverter(
        smartContractMethods = mapOf(
            "0x6a761202" to SmartContractMethod(info = "Safe", source = null, name = "execTransaction"),
        ),
        jointRefundReceiver = RELAYER,
        currency = MockCryptoCurrencyFactory().ethereum.copy(network = jointNetwork),
        currencyAddresses = listOf(Address(SAFE_ADDRESS)),
    )

    /** An internal CALL of the Safe as the SDK reports it: a plain transfer with no fee of its own */
    private fun safeCoinLeg(
        to: String,
        value: BigDecimal,
        status: TransactionHistoryItem.TransactionStatus = TransactionHistoryItem.TransactionStatus.Confirmed,
    ) = TransactionHistoryItem(
        txHash = "0xhash",
        timestamp = 1_700_000_000_000L,
        isOutgoing = true,
        destinationType = TransactionHistoryItem.DestinationType.Single(
            addressType = TransactionHistoryItem.AddressType.User(to),
        ),
        sourceType = TransactionHistoryItem.SourceType.Single(SAFE_ADDRESS),
        status = status,
        type = TransactionHistoryItem.TransactionType.Transfer,
        amount = Amount(value = value, blockchain = Blockchain.Ethereum),
        fee = Amount(value = BigDecimal.ZERO, blockchain = Blockchain.Ethereum),
    )

    /** The relayer's `execTransaction` to the Safe, which moves no coin itself */
    private fun relayerCall() = TransactionHistoryItem(
        txHash = "0xhash",
        timestamp = 1_700_000_000_000L,
        isOutgoing = false,
        destinationType = TransactionHistoryItem.DestinationType.Single(
            addressType = TransactionHistoryItem.AddressType.Contract(SAFE_ADDRESS),
        ),
        sourceType = TransactionHistoryItem.SourceType.Single(RELAYER),
        status = TransactionHistoryItem.TransactionStatus.Confirmed,
        type = TransactionHistoryItem.TransactionType.ContractMethodName(
            name = "execTransaction",
            callData = EXEC_TRANSACTION_CALLDATA,
        ),
        amount = Amount(value = BigDecimal.ZERO, blockchain = Blockchain.Ethereum),
        fee = Amount(value = BigDecimal("0.01"), blockchain = Blockchain.Ethereum),
    )

    /** Etherscan's token records carry the method id but no calldata */
    private fun safeTokenLeg(to: String, value: BigDecimal) = TransactionHistoryItem(
        txHash = "0xhash",
        timestamp = 1_700_000_000_000L,
        isOutgoing = true,
        destinationType = TransactionHistoryItem.DestinationType.Single(
            addressType = TransactionHistoryItem.AddressType.User(to),
        ),
        sourceType = TransactionHistoryItem.SourceType.Single(SAFE_ADDRESS),
        status = TransactionHistoryItem.TransactionStatus.Confirmed,
        type = TransactionHistoryItem.TransactionType.ContractMethod(id = "0x6a761202", callData = null),
        amount = Amount(currencySymbol = "USDC", value = value, decimals = 6),
        fee = Amount(value = BigDecimal("0.0001"), blockchain = Blockchain.Ethereum),
    )

    @Suppress("LongParameterList")
    private fun item(
        type: TransactionHistoryItem.TransactionType,
        isOutgoing: Boolean,
        destination: TransactionHistoryItem.AddressType = TransactionHistoryItem.AddressType.User(RECIPIENT),
        source: String = SENDER,
        amount: BigDecimal = BigDecimal.ONE,
        fee: Amount = Amount(value = BigDecimal.ZERO, blockchain = Blockchain.Ethereum),
    ) = TransactionHistoryItem(
        txHash = TX_HASH,
        timestamp = 0L,
        isOutgoing = isOutgoing,
        destinationType = TransactionHistoryItem.DestinationType.Single(addressType = destination),
        sourceType = TransactionHistoryItem.SourceType.Single(source),
        status = TransactionHistoryItem.TransactionStatus.Confirmed,
        type = type,
        amount = Amount(value = amount, blockchain = Blockchain.Ethereum),
        fee = fee,
    )

    private fun xrpItem(
        type: TransactionHistoryItem.TransactionType,
        isOutgoing: Boolean,
        source: String,
        amount: BigDecimal,
        fee: BigDecimal,
    ) = TransactionHistoryItem(
        txHash = TX_HASH,
        timestamp = 0L,
        isOutgoing = isOutgoing,
        destinationType = TransactionHistoryItem.DestinationType.Single(
            addressType = TransactionHistoryItem.AddressType.User(XRP_WALLET),
        ),
        sourceType = TransactionHistoryItem.SourceType.Single(source),
        status = TransactionHistoryItem.TransactionStatus.Confirmed,
        type = type,
        amount = Amount(value = amount, blockchain = Blockchain.XRP),
        fee = Amount(value = fee, blockchain = Blockchain.XRP),
    )

    internal data class InteractionModel(
        val type: TransactionHistoryItem.TransactionType,
        val isOutgoing: Boolean,
        val expected: TxInfo.InteractionAddressType,
    )

    private companion object {
        const val TX_HASH = "0xhash"
        const val XRP_WALLET = "rWalletAddress0000000000000000000"
        const val XRP_SENDER = "rCounterparty000000000000000000000"
        const val SELECTOR_LENGTH = 10
        const val USDT = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val YIELD_MODULE_ADDRESS = "0x4444444444444444444444444444444444444444"
        const val DEX_ROUTER = "0x1111111254eeb25477b68fb85ed929f73a960582"
        const val SWAP_CALLDATA = "0x07ed2379"
        val HALF: BigDecimal = BigDecimal("0.5")
        val ONE_ETHER: BigDecimal = BigDecimal.ONE.setScale(Blockchain.Ethereum.decimals())
        val WITHDRAW_ONE_ETHER_CALLDATA: String = EthereumYieldSupplyWithdrawNativeCallData(
            Amount(value = BigDecimal.ONE, blockchain = Blockchain.Ethereum),
        ).dataHex
        val CALL_FEE = Amount(value = BigDecimal("0.001"), blockchain = Blockchain.Ethereum)
        const val SENDER = "0x2c6e7c809ac1adf71c6dd0d67d488d2938eff69a"
        const val SAFE_ADDRESS = "0x4cd2b9a4197dd56e8bde666691a18b2bfa9d3c74"
        val REFUND: BigDecimal = BigDecimal("0.2")
        const val RELAYER = "0x5f2c435df8d00d0cf842a52dd166b1dcd69734c2"
        const val SAFE_RECIPIENT = "0x6dbd0c1957dfe9d85f74b8fe3a355b268a39ec91"

        const val EXEC_TRANSACTION_CALLDATA = "0x" +
            "6a7612020000000000000000000000006dbd0c1957dfe9d85f74b8fe3a355b268a39ec91000000000000000000000000" +
            "00000000000000000000000097c1b80007907d8700000000000000000000000000000000000000000000000000000000" +
            "000001400000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "0000000000000000000000000000000000007b0c00000000000000000000000000000000000000000000000000000000" +
            "0001adb000000000000000000000000000000000000000000000000000000067fa8aa71c000000000000000000000000" +
            "00000000000000000000000000000000000000000000000000000000000000005f2c435df8d00d0cf842a52dd166b1dc" +
            "d69734c20000000000000000000000000000000000000000000000000000000000000160000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "00000082d61cf7bb84b6ebac672bb675db53a720283dfc969719a3bafdf85464c8421ce421d32cb9bff75edb566ebb2e" +
            "0996d1212f06f0403dc3fec2d435ff661500d1a61c97dc26b8e9f43bd236d2ddfc32da5c908a1f89064c413edfecdef7" +
            "f9a565397e6acfd0bb175126e0935b6b8275d242a90d075cb76743c035f1410f379fcf7c3c1b00000000000000000000" +
            "0000000000000000000000000000000000000000"
        const val RECIPIENT = "0xbc2e11d5605b80e5d4f91d1d6dde2d461126edd8"

        /** [EXEC_TRANSACTION_CALLDATA] re-encoded around a `transfer(SAFE_RECIPIENT, 1_000_000)` of USDT */
        const val EXEC_TOKEN_TRANSFER_CALLDATA = "0x" +
            "6a761202000000000000000000000000dac17f958d2ee523a2206206994597c13d831ec7000000000000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000001400000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "0000000000000000000000000000000000007b0c00000000000000000000000000000000000000000000000000000000" +
            "0001adb000000000000000000000000000000000000000000000000000000067fa8aa71c000000000000000000000000" +
            "00000000000000000000000000000000000000000000000000000000000000005f2c435df8d00d0cf842a52dd166b1dc" +
            "d69734c200000000000000000000000000000000000000000000000000000000000001c0000000000000000000000000" +
            "0000000000000000000000000000000000000044a9059cbb0000000000000000000000006dbd0c1957dfe9d85f74b8fe" +
            "3a355b268a39ec9100000000000000000000000000000000000000000000000000000000000f42400000000000000000" +
            "000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000000" +
            "000000821111111111111111111111111111111111111111111111111111111111111111111111111111111111111111" +
            "111111111111111111111111111111111111111111222222222222222222222222222222222222222222222222222222" +
            "2222222222222222222222222222222222222222222222222222222222222222222222222222"
    }
}