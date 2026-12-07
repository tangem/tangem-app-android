package com.tangem.spend.datasource.tangempay.models.response

import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class BankOfframpOptionsResponseParsingTest {

    private val json = NetworkJsonFactory.create()

    @Test
    fun `GIVEN SPEI destination WHEN parsed THEN rail, currency, both fee parts and amount limits read`() {
        // Arrange
        val raw = """{"result":{"sources":[],"destinations":[{"rail":"SPEI","currency":"MXN",""" +
            """"fee":{"type":"SPEI_OFFRAMP","group":"OFFRAMP","name":"SPEI","calculation_type":"PERCENTAGE",""" +
            """"amount":1,"fixed_amount":0.5,"currency":"USD","description":"SPEI offramp fee"},""" +
            """"eta":{"min_days":0,"max_days":0},"amount_limits":{"min":10,"max":null,"currency":"USD"}}]},""" +
            """"error":null}"""

        // Act
        val actual = json.decodeFromString(BankOfframpOptionsResponse.serializer(), raw)

        // Assert
        assertThat(actual).isEqualTo(
            BankOfframpOptionsResponse(
                result = BankOfframpOptionsResponse.Result(
                    sources = emptyList(),
                    destinations = listOf(
                        BankOfframpOptionsResponse.Destination(
                            rail = "SPEI",
                            currency = "MXN",
                            fee = BankOfframpOptionsResponse.Fee(
                                name = "SPEI",
                                calculationType = "PERCENTAGE",
                                amount = BigDecimal("1"),
                                fixedAmount = BigDecimal("0.5"),
                                currency = "USD",
                                description = "SPEI offramp fee",
                            ),
                            eta = BankOfframpOptionsResponse.Eta(minDays = 0, maxDays = 0),
                            amountLimits = AmountLimitsResponse(min = BigDecimal("10"), max = null, currency = "USD"),
                        ),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN EUR account options WHEN parsed THEN EURC on Base and the SEPA destination with its flags read`() {
        // Arrange
        val raw = """{"result":{"sources":[{"name":"base","is_testnet":false,"chain_id":8453,"tokens":""" +
            """[{"token":"EURC","token_contract_address":"0x60a3E35Cc302bFA44Cb288Bc5a4F316Fdb1adb42"}]}],""" +
            """"destinations":[{"rail":"SEPA","currency":"EUR","fee":{"type":"SEPA_OFFRAMP","group":"OFFRAMP",""" +
            """"name":"SEPA","calculation_type":"FIXED","amount":1,"currency":"EUR",""" +
            """"description":"SEPA offramp fee"},""" +
            """"eta":{"min_days":1,"max_days":2},"amount_limits":{"min":10,"max":null,"currency":"EUR"},""" +
            """"third_party_enabled":false,"business_enabled":false}]},"error":null}"""

        // Act
        val actual = json.decodeFromString(BankOfframpOptionsResponse.serializer(), raw)

        // Assert
        assertThat(actual).isEqualTo(
            BankOfframpOptionsResponse(
                result = BankOfframpOptionsResponse.Result(
                    sources = listOf(
                        BankOfframpOptionsResponse.Source(
                            name = "base",
                            isTestnet = false,
                            chainId = 8453L,
                            tokens = listOf(
                                BankOfframpOptionsResponse.Token(
                                    symbol = "EURC",
                                    contractAddress = "0x60a3E35Cc302bFA44Cb288Bc5a4F316Fdb1adb42",
                                ),
                            ),
                        ),
                    ),
                    destinations = listOf(
                        BankOfframpOptionsResponse.Destination(
                            rail = "SEPA",
                            currency = "EUR",
                            fee = BankOfframpOptionsResponse.Fee(
                                name = "SEPA",
                                calculationType = "FIXED",
                                amount = BigDecimal("1"),
                                fixedAmount = null,
                                currency = "EUR",
                                description = "SEPA offramp fee",
                            ),
                            eta = BankOfframpOptionsResponse.Eta(minDays = 1, maxDays = 2),
                            amountLimits = AmountLimitsResponse(min = BigDecimal("10"), max = null, currency = "EUR"),
                            isThirdPartyEnabled = false,
                            isBusinessEnabled = false,
                        ),
                    ),
                ),
            ),
        )
    }

    @Test
    fun `GIVEN destination without currency, calculation type, limits and flags WHEN parsed THEN they are null`() {
        // Arrange
        val raw = """{"result":{"destinations":[{"rail":"ACH","fee":{"name":"ACH","amount":1.50,""" +
            """"currency":"USD"},"eta":{"min_days":1,"max_days":3}}]},"error":null}"""

        // Act
        val actual = json.decodeFromString(BankOfframpOptionsResponse.serializer(), raw)

        // Assert
        assertThat(actual).isEqualTo(
            BankOfframpOptionsResponse(
                result = BankOfframpOptionsResponse.Result(
                    sources = null,
                    destinations = listOf(
                        BankOfframpOptionsResponse.Destination(
                            rail = "ACH",
                            currency = null,
                            fee = BankOfframpOptionsResponse.Fee(
                                name = "ACH",
                                calculationType = null,
                                amount = BigDecimal("1.50"),
                                fixedAmount = null,
                                currency = "USD",
                                description = null,
                            ),
                            eta = BankOfframpOptionsResponse.Eta(minDays = 1, maxDays = 3),
                            amountLimits = null,
                        ),
                    ),
                ),
            ),
        )
    }
}