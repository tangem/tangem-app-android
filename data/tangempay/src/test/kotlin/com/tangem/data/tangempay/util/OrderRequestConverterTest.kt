package com.tangem.data.tangempay.util

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.domain.models.account.TangemPayTariffPlanTransition
import com.tangem.domain.tangempay.model.CardActivationOrder
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.MoneyAccountDepositCredentials
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.PlasticCardOrder
import com.tangem.domain.tangempay.model.ShippingAddress
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.spend.datasource.tangempay.models.request.BankOfframpPlaceOrderRequest
import com.tangem.spend.datasource.tangempay.models.request.OrderRequest
import com.tangem.test.core.ProvideTestModels
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OrderRequestConverterTest {

    private val json = NetworkJsonFactory.create()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN order request WHEN convert THEN the matching wire request is built`(model: ConvertModel) {
        // Act
        val actual = convert(model.request)

        // Assert
        assertThat(actual).isEqualTo(OrderRequest(data = model.expected).right())
    }

    @ParameterizedTest
    @MethodSource("provideNonCardIssueTypes")
    fun `GIVEN card issue request with a type without a card issue contract WHEN convert THEN unspecified error`(
        type: OrderType,
    ) {
        // Act
        val actual = convert(CustomerOrderRequest.CardIssue(type = type, specificationName = SPEC))

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
    }

    @Test
    fun `GIVEN plastic card issue WHEN convert THEN only the plastic issue fields are sent`() {
        // Act
        val actual = convert(
            CustomerOrderRequest.PlasticCardIssue(specificationName = SPEC, order = plasticCardOrder()),
        )

        // Assert
        val request = requireNotNull(actual.getOrNull())
        val data = json.encodeToJsonElement(OrderRequest.serializer(), request).jsonObject.getValue("data").jsonObject
        assertThat(data.keys).containsExactly(
            "type",
            "customer_wallet_address",
            "specification_name",
            "emboss_name",
            "shipping_address",
        )
        assertThat(data.getValue("shipping_address").jsonObject.keys).containsExactly(
            "first_name",
            "last_name",
            "line1",
            "line2",
            "city",
            "region",
            "postal_code",
            "phone_number",
        )
    }

    @ParameterizedTest
    @MethodSource("provideOptionalLineModels")
    fun `GIVEN an optional address line WHEN convert THEN it is carried over verbatim`(model: OptionalLineModel) {
        // Act
        val actual = convert(
            CustomerOrderRequest.PlasticCardIssue(
                specificationName = SPEC,
                order = plasticCardOrder(line2 = model.line2),
            ),
        )

        // Assert
        val data = requireNotNull(actual.getOrNull()).data as OrderRequest.PlasticCardIssue
        assertThat(data.shippingAddress.line2).isEqualTo(model.line2)
    }

    @Test
    fun `GIVEN MoonPay payout to a new recipient WHEN convert THEN only the account and the recipient are sent`() {
        // Act
        val actual = convert(moonpayPayout(BankOfframpRecipient.New(details = sepaDetails())))

        // Assert
        val request = requireNotNull(actual.getOrNull())
        val data = json.encodeToJsonElement(OrderRequest.serializer(), request).jsonObject.getValue("data").jsonObject
        assertThat(data.getValue("type").jsonPrimitive.content).isEqualTo("BANK_OFFRAMP_ROUTE_MOONPAY")
        assertThat(data.keys).containsExactly("type", "product_instance_id", "bank_account")
        assertThat(data.getValue("bank_account").jsonObject.keys).containsExactly(
            "iban",
            "bank_name",
            "holder",
            "holder_address",
            "third_party",
        )
    }

    @ParameterizedTest
    @MethodSource("provideStreetModels")
    fun `GIVEN holder address lines WHEN convert MoonPay payout THEN both sent as one street`(model: StreetModel) {
        // Arrange
        val details = sepaDetails().copy(beneficiaryAddress = sepaAddress(line2 = model.line2))

        // Act
        val actual = convert(moonpayPayout(BankOfframpRecipient.New(details = details)))

        // Assert
        val data = requireNotNull(actual.getOrNull()).data as OrderRequest.BankOfframpMoonpay
        assertThat(data.bankAccount?.holderAddress?.street).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @MethodSource("provideIncompleteSepaModels")
    fun `GIVEN new MoonPay recipient missing a required field WHEN convert THEN unspecified error`(
        model: IncompleteSepaModel,
    ) {
        // Act
        val actual = convert(moonpayPayout(BankOfframpRecipient.New(details = model.details)))

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.Unspecified.left())
    }

    private fun convert(request: CustomerOrderRequest) = OrderRequestConverter.convert(
        OrderRequestConverter.Input(customerWalletAddress = WALLET, request = request),
    )

    private fun provideTestModels() = listOf(
        ConvertModel(
            name = "virtual card issue",
            request = cardIssue(OrderType.CARD_ISSUE_VIRTUAL_RAIN),
            expected = OrderRequest.VirtualCardIssue(WALLET, SPEC, DEEPLINK),
        ),
        ConvertModel(
            name = "virtual card issue with kyc",
            request = cardIssue(OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC),
            expected = OrderRequest.VirtualCardIssueKyc(WALLET, SPEC, DEEPLINK),
        ),
        ConvertModel(
            name = "virtual card issue with kyc v2",
            request = cardIssue(OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC_V2),
            expected = OrderRequest.VirtualCardIssueKycV2(WALLET, SPEC, DEEPLINK),
        ),
        ConvertModel(
            name = "additional card issue",
            request = cardIssue(OrderType.CARD_ISSUE_ADDITIONAL),
            expected = OrderRequest.AdditionalCardIssue(WALLET, SPEC, DEEPLINK),
        ),
        ConvertModel(
            name = "plastic card issue",
            request = CustomerOrderRequest.PlasticCardIssue(specificationName = SPEC, order = plasticCardOrder()),
            expected = OrderRequest.PlasticCardIssue(
                customerWalletAddress = WALLET,
                specificationName = SPEC,
                embossName = EMBOSS_NAME,
                shippingAddress = shippingAddressRequest(),
            ),
        ),
        ConvertModel(
            name = "plastic card reissue",
            request = CustomerOrderRequest.PlasticCardReissue(
                sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                order = plasticCardOrder(),
            ),
            expected = OrderRequest.PlasticCardReissue(
                customerWalletAddress = WALLET,
                sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                embossName = EMBOSS_NAME,
                shippingAddress = shippingAddressRequest(),
            ),
        ),
        ConvertModel(
            name = "card activation",
            request = CustomerOrderRequest.CardActivation(
                order = CardActivationOrder(productInstanceId = PRODUCT_INSTANCE_ID, lastFourDigits = LAST_FOUR_DIGITS),
            ),
            expected = OrderRequest.PlasticCardActivation(
                customerWalletAddress = WALLET,
                productInstanceId = PRODUCT_INSTANCE_ID,
                lastFourDigits = LAST_FOUR_DIGITS,
            ),
        ),
        ConvertModel(
            name = "tariff plan transition",
            request = CustomerOrderRequest.TariffPlanTransition(
                targetTariffPlanId = TARGET_PLAN,
                transitionType = TangemPayTariffPlanTransition.Type.UPGRADE,
            ),
            expected = OrderRequest.TariffPlanTransition(WALLET, TARGET_PLAN, "UPGRADE"),
        ),
        ConvertModel(
            name = "smart contract issue",
            request = CustomerOrderRequest.SmartContractIssue(chainId = CHAIN_ID),
            expected = OrderRequest.SmartContractIssue(WALLET, CHAIN_ID),
        ),
        ConvertModel(
            name = "banking account issue",
            request = CustomerOrderRequest.AccountIssueBankingUsd(
                depositCredentials = MoneyAccountDepositCredentials(address = DEPOSIT_ADDRESS, signature = SIGNATURE),
            ),
            expected = OrderRequest.RainBankingAccountIssue(depositAddress = DEPOSIT_ADDRESS, signature = SIGNATURE),
        ),
        ConvertModel(
            name = "moonpay banking account issue",
            request = CustomerOrderRequest.AccountIssueBankingEur(
                depositCredentials = MoneyAccountDepositCredentials(address = DEPOSIT_ADDRESS, signature = SIGNATURE),
            ),
            expected = OrderRequest.MoonpayBankingAccountIssue(
                depositAddress = DEPOSIT_ADDRESS,
                signature = SIGNATURE,
                specificationName = "SP_000013",
            ),
        ),
        ConvertModel(
            name = "MoonPay payout to a saved recipient",
            request = moonpayPayout(BankOfframpRecipient.Saved(bankAccountId = BANK_ACCOUNT_ID)),
            expected = OrderRequest.BankOfframpMoonpay(
                productInstanceId = PRODUCT_INSTANCE_ID,
                bankAccountId = BANK_ACCOUNT_ID,
            ),
        ),
        ConvertModel(
            name = "MoonPay payout to a new individual recipient",
            request = moonpayPayout(BankOfframpRecipient.New(details = sepaDetails())),
            expected = OrderRequest.BankOfframpMoonpay(
                productInstanceId = PRODUCT_INSTANCE_ID,
                bankAccount = moonpayBankAccount(
                    holder = BankOfframpPlaceOrderRequest.Beneficiary(
                        type = "INDIVIDUAL",
                        firstName = "John",
                        lastName = "Doe",
                    ),
                    isThirdParty = false,
                ),
            ),
        ),
        ConvertModel(
            name = "MoonPay payout to a new business recipient",
            request = moonpayPayout(
                BankOfframpRecipient.New(
                    details = sepaDetails().copy(
                        beneficiary = Beneficiary.Business(name = "Acme GmbH"),
                        isThirdParty = true,
                    ),
                ),
            ),
            expected = OrderRequest.BankOfframpMoonpay(
                productInstanceId = PRODUCT_INSTANCE_ID,
                bankAccount = moonpayBankAccount(
                    holder = BankOfframpPlaceOrderRequest.Beneficiary(type = "BUSINESS", businessName = "Acme GmbH"),
                    isThirdParty = true,
                ),
            ),
        ),
    )

    private fun provideStreetModels() = listOf(
        StreetModel(line2 = null, expected = "Unter den Linden 1"),
        StreetModel(line2 = " ", expected = "Unter den Linden 1"),
        StreetModel(line2 = "Haus 2", expected = "Unter den Linden 1, Haus 2"),
    )

    private fun provideIncompleteSepaModels() = listOf(
        IncompleteSepaModel(name = "no bank name", details = sepaDetails().copy(bankName = null)),
        IncompleteSepaModel(name = "no holder address", details = sepaDetails().copy(beneficiaryAddress = null)),
    )

    private fun moonpayPayout(recipient: BankOfframpRecipient) = CustomerOrderRequest.BankOfframpMoonpay(
        productInstanceId = PRODUCT_INSTANCE_ID,
        recipient = recipient,
    )

    private fun moonpayBankAccount(holder: BankOfframpPlaceOrderRequest.Beneficiary, isThirdParty: Boolean) =
        OrderRequest.MoonpayBankAccount(
            iban = IBAN,
            bankName = "Commerzbank",
            holder = holder,
            holderAddress = OrderRequest.MoonpayHolderAddress(
                street = "Unter den Linden 1",
                city = "Berlin",
                state = "Berlin",
                postalCode = "10117",
                countryCode = "DE",
            ),
            isThirdParty = isThirdParty,
        )

    private fun sepaDetails() = BankAccountDetails(
        currency = "EUR",
        rail = BankRail.SEPA,
        isThirdParty = false,
        beneficiary = Beneficiary.Individual(firstName = "John", lastName = "Doe"),
        beneficiaryAddress = sepaAddress(),
        bankName = "Commerzbank",
        bankAddress = null,
        accountNumber = IBAN,
        routingNumber = null,
        accountType = null,
    )

    private fun sepaAddress(line2: String? = null) = PostalAddress(
        line1 = "Unter den Linden 1",
        line2 = line2,
        city = "Berlin",
        region = "Berlin",
        postalCode = "10117",
        countryCode = "DE",
    )

    private fun provideNonCardIssueTypes() = OrderType.entries - setOf(
        OrderType.CARD_ISSUE_VIRTUAL_RAIN,
        OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC,
        OrderType.CARD_ISSUE_VIRTUAL_RAIN_KYC_V2,
        OrderType.CARD_ISSUE_ADDITIONAL,
    )

    private fun provideOptionalLineModels() = listOf(
        OptionalLineModel(name = "line2 present", line2 = "Apt. 56"),
        OptionalLineModel(name = "line2 absent", line2 = null),
    )

    private fun cardIssue(type: OrderType) = CustomerOrderRequest.CardIssue(
        type = type,
        specificationName = SPEC,
        deeplinkValue = DEEPLINK,
    )

    private fun plasticCardOrder(line2: String? = "Apt. 56") = PlasticCardOrder(
        embossName = EMBOSS_NAME,
        shippingAddress = ShippingAddress(
            firstName = "Johnny",
            lastName = "Silverhand",
            region = "California",
            city = "Night City",
            line1 = "Crescent st. 24",
            line2 = line2,
            postalCode = "90210",
            phone = "+12345678901",
        ),
    )

    private fun shippingAddressRequest() = OrderRequest.ShippingAddress(
        firstName = "Johnny",
        lastName = "Silverhand",
        line1 = "Crescent st. 24",
        line2 = "Apt. 56",
        city = "Night City",
        region = "California",
        postalCode = "90210",
        phoneNumber = "+12345678901",
    )

    internal data class ConvertModel(
        val name: String,
        val request: CustomerOrderRequest,
        val expected: OrderRequest.Data,
    ) {
        override fun toString(): String = name
    }

    internal data class OptionalLineModel(val name: String, val line2: String?) {
        override fun toString(): String = name
    }

    internal data class StreetModel(val line2: String?, val expected: String)

    internal data class IncompleteSepaModel(val name: String, val details: BankAccountDetails) {
        override fun toString(): String = name
    }

    private companion object {
        const val WALLET = "0xWALLET"
        const val SPEC = "SP_000010"
        const val DEEPLINK = "tpay_for_oxford"
        const val EMBOSS_NAME = "JOHNNY SILVERHAND"
        const val SOURCE_PRODUCT_INSTANCE_ID = "pi_source_0001"
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val LAST_FOUR_DIGITS = "8252"
        const val TARGET_PLAN = "plan-plus"
        const val CHAIN_ID = 137L
        const val DEPOSIT_ADDRESS = "0xDEPOSIT"
        const val SIGNATURE = "0xSIGNATURE"
        const val BANK_ACCOUNT_ID = "7b0f7d70-ec8f-4d4d-b3f1-41f52b6f4d10"
        const val IBAN = "DE89 3704 0044 0532 0130 00"
    }
}