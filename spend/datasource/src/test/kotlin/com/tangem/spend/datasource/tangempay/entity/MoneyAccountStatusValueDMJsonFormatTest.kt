package com.tangem.spend.datasource.tangempay.entity

import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.datastore.KotlinxDataStoreSerializer
import com.tangem.test.core.ProvideTestModels
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

/**
 * Guards the stored JSON format of every [MoneyAccountStatusValueDM] subtype. The expected strings are what the
 * store writes to `money_account_statuses_v2`, so statuses cached by one app version must read back unchanged in
 * the next one.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountStatusValueDMJsonFormatTest {

    private val json = KotlinxDataStoreSerializer.jsonBuilder { classDiscriminator = "__type" }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN json in the stored format WHEN decode THEN reads the same status`(model: FormatModel) {
        // Act
        val actual = json.decodeFromString(MoneyAccountStatusValueDM.serializer(), model.json)

        // Assert
        assertThat(actual).isEqualTo(model.status)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN status WHEN encode THEN writes the stored format`(model: FormatModel) {
        // Act
        val actual = json.encodeToString(MoneyAccountStatusValueDM.serializer(), model.status)

        // Assert
        assertThat(actual).isEqualTo(model.json)
    }

    @Test
    fun `GIVEN statuses keyed by wallet WHEN encode and decode as map THEN every entry is restored`() {
        // Arrange
        val serializer = MapSerializer(String.serializer(), MoneyAccountStatusValueDM.serializer())
        val statuses = provideTestModels().mapIndexed { index, model -> "wallet_$index" to model.status }.toMap()

        // Act
        val restored = json.decodeFromString(serializer, json.encodeToString(serializer, statuses))

        // Assert
        assertThat(restored).isEqualTo(statuses)
    }

    @Test
    fun `GIVEN active account cached without product_instance_id WHEN decode THEN product instance is null`() {
        // Arrange
        val cached = """{"__type":"active_account","customer_id":"cust-2","balance":null}"""

        // Act
        val actual = json.decodeFromString(MoneyAccountStatusValueDM.serializer(), cached)

        // Assert
        assertThat(actual).isEqualTo(MoneyAccountStatusValueDM.ActiveAccount(customerId = "cust-2", balance = null))
    }

    @Test
    fun `GIVEN balance cached with yield_supply_status WHEN decode THEN the field is ignored`() {
        // Arrange
        val cached = """{"__type":"active_account","customer_id":"cust-2","product_instance_id":"pi-2",""" +
            """"balance":{"crypto_amount":"101.56","deposit_address":"0xabc","currency_code":"USD",""" +
            """"fiat_rate":"0.95","yield_supply_status":{"is_active":true,"is_initialized":true,""" +
            """"is_allowed_to_spend":false,"effective_protocol_balance":"50.5"}}}"""

        // Act
        val actual = json.decodeFromString(MoneyAccountStatusValueDM.serializer(), cached)

        // Assert
        val expected = MoneyAccountStatusValueDM.ActiveAccount(
            customerId = "cust-2",
            productInstanceId = "pi-2",
            balance = BALANCE,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN active account cached without is_kyc_additional_info_required WHEN decode THEN flag is false`() {
        // Arrange
        val cached = """{"__type":"active_account","customer_id":"cust-2","product_instance_id":"pi-2",""" +
            """"balance":$BALANCE_JSON}"""

        // Act
        val actual = json.decodeFromString(MoneyAccountStatusValueDM.serializer(), cached)

        // Assert
        assertThat(actual).isEqualTo(
            MoneyAccountStatusValueDM.ActiveAccount(
                customerId = "cust-2",
                productInstanceId = "pi-2",
                balance = BALANCE,
                isKycAdditionalInfoRequired = false,
            ),
        )
    }

    @Test
    fun `GIVEN balance cached without fiat_rate_usd WHEN decode THEN usd rate is null`() {
        // Arrange
        val cached = """{"__type":"active_account","customer_id":"cust-2","product_instance_id":"pi-2",""" +
            """"balance":$BALANCE_JSON,"is_kyc_additional_info_required":false}"""

        // Act
        val actual = json.decodeFromString(MoneyAccountStatusValueDM.serializer(), cached)

        // Assert
        assertThat(actual).isEqualTo(
            MoneyAccountStatusValueDM.ActiveAccount(
                customerId = "cust-2",
                productInstanceId = "pi-2",
                balance = BALANCE.copy(fiatRateUSD = null),
            ),
        )
    }

    @Test
    fun `GIVEN status in the previous Moshi format WHEN decode THEN it fails`() {
        // Act
        val error = runCatching {
            json.decodeFromString(MoneyAccountStatusValueDM.serializer(), """{"not_created":true}""")
        }.exceptionOrNull()

        // Assert
        assertThat(error).isNotNull()
    }

    private fun provideTestModels() = listOf(
        FormatModel(status = MoneyAccountStatusValueDM.Empty, json = """{"__type":"empty"}"""),
        FormatModel(
            status = MoneyAccountStatusValueDM.Activating(
                customerId = "cust-2",
                step = MoneyAccountStatusValueDM.Activating.StepDM.VERIFICATION,
            ),
            json = """{"__type":"activating","customer_id":"cust-2","step":"verification"}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.Activating(
                customerId = "cust-2",
                step = MoneyAccountStatusValueDM.Activating.StepDM.ISSUING,
            ),
            json = """{"__type":"activating","customer_id":"cust-2","step":"issuing"}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.Activating(
                customerId = "cust-2",
                step = MoneyAccountStatusValueDM.Activating.StepDM.AWAITING_DEPOSIT,
            ),
            json = """{"__type":"activating","customer_id":"cust-2","step":"awaiting_deposit"}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.ActionRequired(
                customerId = "cust-2",
                orderId = "order-2",
                action = MoneyAccountStatusValueDM.ActionRequired.ActionDM.AcceptTerms(
                    termsDocuments = listOf(
                        MoneyAccountStatusValueDM.ActionRequired.TermsDocumentDM(
                            id = "doc-1",
                            displayName = "Terms and Conditions",
                            url = "https://www.moonpay.com/en-gb/legal/terms",
                        ),
                    ),
                ),
            ),
            json = """{"__type":"action_required","customer_id":"cust-2","order_id":"order-2",""" +
                """"action":{"__type":"accept_terms","terms_documents":[{"id":"doc-1",""" +
                """"display_name":"Terms and Conditions","url":"https://www.moonpay.com/en-gb/legal/terms"}]}}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.ActionRequired(
                customerId = "cust-2",
                orderId = "order-2",
                action = MoneyAccountStatusValueDM.ActionRequired.ActionDM.CompleteVerification(
                    verificationUrl = "https://www.moonpay.com/verify",
                ),
            ),
            json = """{"__type":"action_required","customer_id":"cust-2","order_id":"order-2",""" +
                """"action":{"__type":"complete_verification","verification_url":"https://www.moonpay.com/verify"}}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.ActionRequired(
                customerId = "cust-2",
                orderId = "order-2",
                action = MoneyAccountStatusValueDM.ActionRequired.ActionDM.SignWalletMessage,
            ),
            json = """{"__type":"action_required","customer_id":"cust-2","order_id":"order-2",""" +
                """"action":{"__type":"sign_wallet_message"}}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.ActiveAccount(
                customerId = "cust-2",
                productInstanceId = "pi-2",
                balance = BALANCE_WITH_USD_RATE,
            ),
            json = """{"__type":"active_account","customer_id":"cust-2","product_instance_id":"pi-2",""" +
                """"balance":$BALANCE_WITH_USD_RATE_JSON,"is_kyc_additional_info_required":false}""",
        ),
        FormatModel(
            status = MoneyAccountStatusValueDM.ActiveAccount(
                customerId = "cust-3",
                productInstanceId = "pi-3",
                balance = null,
                isKycAdditionalInfoRequired = true,
            ),
            json = """{"__type":"active_account","customer_id":"cust-3","product_instance_id":"pi-3",""" +
                """"balance":null,"is_kyc_additional_info_required":true}""",
        ),
    )

    data class FormatModel(val status: MoneyAccountStatusValueDM, val json: String)

    private companion object {
        val BALANCE = MoneyAccountStatusValueDM.BalanceDM(
            cryptoAmount = BigDecimal("101.56"),
            depositAddress = "0xabc",
            currencyCode = "USD",
            fiatRate = BigDecimal("0.95"),
        )
        const val BALANCE_JSON =
            """{"crypto_amount":"101.56","deposit_address":"0xabc","currency_code":"USD","fiat_rate":"0.95"}"""
        val BALANCE_WITH_USD_RATE = BALANCE.copy(fiatRateUSD = BigDecimal("1.08"))
        const val BALANCE_WITH_USD_RATE_JSON = """{"crypto_amount":"101.56","deposit_address":"0xabc",""" +
            """"currency_code":"USD","fiat_rate":"0.95","fiat_rate_usd":"1.08"}"""
    }
}