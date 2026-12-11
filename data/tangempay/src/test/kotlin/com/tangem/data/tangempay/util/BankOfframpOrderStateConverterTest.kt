package com.tangem.data.tangempay.util

import com.google.common.truth.Truth.assertThat
import com.tangem.common.extensions.toHexString
import com.tangem.data.tangempay.speiBankAccountDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderState
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.spend.datasource.tangempay.models.response.OrderResponse
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.web3j.crypto.StructuredDataEncoder

/**
 * The state this converter reports decides whether the card is asked to sign an order, so every response shape is
 * pinned here rather than only through the repository that happens to call it.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BankOfframpOrderStateConverterTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an order response WHEN convert THEN the matching state returned`(model: ConvertModel) {
        // Act
        val actual = BankOfframpOrderStateConverter.convert(
            BankOfframpOrderStateConverter.Input(result = model.response, request = model.request),
        )

        // Assert
        when (val expected = model.expected) {
            is Expected.Exactly -> assertThat(actual).isEqualTo(expected.state)
            Expected.Unsignable -> assertThat(actual).isInstanceOf(BankOfframpOrderState.Failed::class.java)
        }
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        ConvertModel(
            response = result(step = AWAITING_SIGNATURE, withdrawData = withdrawData(hash = CONSISTENT_HASH)),
            expected = Expected.Exactly(BankOfframpOrderState.AwaitingSignature(payloadHash = CONSISTENT_HASH)),
        ),
        ConvertModel(
            response = result(step = AWAITING_SIGNATURE, withdrawData = null),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(
                step = AWAITING_SIGNATURE,
                withdrawData = withdrawData(hash = CONSISTENT_HASH, structuredData = null),
            ),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(step = AWAITING_SIGNATURE, withdrawData = withdrawData(hash = "0xdeadbeef")),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(step = AWAITING_SIGNATURE, withdrawData = consistentWithdrawData(amount = "20000000")),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(step = AWAITING_SIGNATURE, withdrawData = consistentWithdrawData(chainId = 1)),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(step = AWAITING_SIGNATURE, withdrawData = consistentWithdrawData(asset = OTHER_ASSET)),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(
                step = AWAITING_SIGNATURE,
                bankAccountId = BANK_ACCOUNT_ID.uppercase(),
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Exactly(BankOfframpOrderState.AwaitingSignature(payloadHash = CONSISTENT_HASH)),
        ),
        ConvertModel(
            response = result(
                step = AWAITING_SIGNATURE,
                bankAccountId = " ",
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Exactly(BankOfframpOrderState.AwaitingSignature(payloadHash = CONSISTENT_HASH)),
        ),
        ConvertModel(
            response = result(
                step = AWAITING_SIGNATURE,
                bankAccountId = "bank-account-2",
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(step = "AWAITING_DEPOSIT", bankAccountId = "bank-account-2"),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(
                step = AWAITING_SIGNATURE,
                bankAccountId = "bank-account-created",
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Exactly(BankOfframpOrderState.AwaitingSignature(payloadHash = CONSISTENT_HASH)),
            request = ORDER_REQUEST.copy(recipient = BankOfframpRecipient.New(speiBankAccountDetails())),
        ),
        ConvertModel(
            response = result(
                type = "WITHDRAWAL_RAIN",
                step = AWAITING_SIGNATURE,
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(type = "WITHDRAWAL_RAIN", status = OrderResponse.Result.Status.COMPLETED),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(
                type = null,
                dataType = BANK_OFFRAMP_TYPE,
                step = AWAITING_SIGNATURE,
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Exactly(BankOfframpOrderState.AwaitingSignature(payloadHash = CONSISTENT_HASH)),
        ),
        ConvertModel(
            response = result(type = null, step = AWAITING_SIGNATURE, withdrawData = withdrawData(CONSISTENT_HASH)),
            expected = Expected.Unsignable,
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.CANCELED),
            expected = Expected.Exactly(BankOfframpOrderState.Canceled),
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.COMPLETED),
            expected = Expected.Exactly(BankOfframpOrderState.Completed),
        ),
        ConvertModel(
            response = result(
                status = OrderResponse.Result.Status.COMPLETED,
                step = AWAITING_SIGNATURE,
                withdrawData = withdrawData(hash = CONSISTENT_HASH),
            ),
            expected = Expected.Exactly(BankOfframpOrderState.Completed),
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.NEW, step = "AWAITING_DEPOSIT"),
            expected = Expected.Exactly(BankOfframpOrderState.Processing(OrderStep.AWAITING_DEPOSIT)),
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.PROCESSING, step = "AWAITING_DEPOSIT"),
            expected = Expected.Exactly(BankOfframpOrderState.Processing(OrderStep.AWAITING_DEPOSIT)),
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.UNKNOWN, step = "AWAITING_DEPOSIT"),
            expected = Expected.Exactly(BankOfframpOrderState.Processing(OrderStep.AWAITING_DEPOSIT)),
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.PROCESSING, step = "SOMETHING_NEW"),
            expected = Expected.Exactly(BankOfframpOrderState.Processing(OrderStep.UNKNOWN)),
        ),
        ConvertModel(
            response = result(status = OrderResponse.Result.Status.PROCESSING, step = null),
            expected = Expected.Exactly(BankOfframpOrderState.Processing(OrderStep.UNKNOWN)),
        ),
    )

    private fun withdrawData(hash: String, structuredData: String? = STRUCTURED_DATA) =
        OrderResponse.Result.Data.WithdrawData(
            hash = hash,
            salt = "0x01",
            senderAddress = "0xSENDER",
            structuredData = structuredData,
        )

    private fun consistentWithdrawData(chainId: Long = 137, asset: String = ASSET, amount: String = "10000000") =
        typedData(chainId = chainId, asset = asset, amount = amount).let { structuredData ->
            withdrawData(hash = digestOf(structuredData), structuredData = structuredData)
        }

    private fun result(
        type: String? = BANK_OFFRAMP_TYPE,
        dataType: String? = type,
        status: OrderResponse.Result.Status = OrderResponse.Result.Status.PROCESSING,
        step: String? = null,
        bankAccountId: String? = null,
        withdrawData: OrderResponse.Result.Data.WithdrawData? = null,
    ) = OrderResponse.Result(
        id = "order-1",
        customerId = "customer-1",
        type = type,
        status = status,
        step = step,
        data = OrderResponse.Result.Data(
            type = dataType,
            specificationName = null,
            customerWalletAddress = null,
            embossName = null,
            productInstanceId = null,
            paymentAccountId = null,
            targetTariffPlanId = null,
            transactionHash = null,
            bankAccountId = bankAccountId,
            withdrawData = withdrawData,
        ),
        stepChangeCode = null,
        createdAt = null,
        updatedAt = null,
    )

    /**
     * [Unsignable] stands for every response the app refuses to sign: those map to a state carrying the cause as a
     * [Throwable], which has no structural equality, so such rows are matched by type instead.
     */
    internal sealed interface Expected {
        data class Exactly(val state: BankOfframpOrderState) : Expected
        data object Unsignable : Expected
    }

    internal data class ConvertModel(
        val response: OrderResponse.Result,
        val expected: Expected,
        val request: BankOfframpOrderRequest = ORDER_REQUEST,
    )

    private companion object {
        const val AWAITING_SIGNATURE = "AWAITING_SIGNATURE"
        const val BANK_OFFRAMP_TYPE = "BANK_OFFRAMP_RAIN"
        const val ASSET = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
        const val OTHER_ASSET = "0xc2132D05D31c914a87C6611C10748AEb04B58e8F"
        const val BANK_ACCOUNT_ID = "bank-account-1"

        val ORDER_REQUEST = BankOfframpOrderRequest(
            amountInCents = 1_000L,
            chainId = 137L,
            tokenContractAddress = ASSET.lowercase(),
            tokenDecimals = 6,
            rail = BankRail.ACH,
            recipient = BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID),
        )

        val STRUCTURED_DATA = typedData()

        val CONSISTENT_HASH = digestOf(STRUCTURED_DATA)

        fun digestOf(structuredData: String): String =
            "0x" + StructuredDataEncoder(structuredData).hashStructuredData().toHexString()

        fun typedData(chainId: Long = 137, asset: String = ASSET, amount: String = "10000000") = """
            {
              "types": {
                "EIP712Domain": [
                  {"name": "name", "type": "string"},
                  {"name": "chainId", "type": "uint256"}
                ],
                "Withdraw": [
                  {"name": "asset", "type": "address"},
                  {"name": "recipient", "type": "address"},
                  {"name": "amount", "type": "uint256"}
                ]
              },
              "primaryType": "Withdraw",
              "domain": {"name": "Collateral", "chainId": $chainId},
              "message": {
                "asset": "$asset",
                "recipient": "0x059dbd5f24a000d28f83268db1c85c9c3ab6a123",
                "amount": "$amount"
              }
            }
        """.trimIndent()
    }
}