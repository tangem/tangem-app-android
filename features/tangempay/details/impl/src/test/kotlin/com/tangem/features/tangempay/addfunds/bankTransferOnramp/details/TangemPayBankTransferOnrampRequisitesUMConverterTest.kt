package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.details.TangemPayBankTransferOnrampDetailsScreenUM.RequisiteUM
import com.tangem.features.tangempay.details.impl.R
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.tangempay.MockBankCredentials
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayBankTransferOnrampRequisitesUMConverterTest {

    private val copiedValues = mutableListOf<Pair<RequisiteField, String>>()
    private val converter = TangemPayBankTransferOnrampRequisitesUMConverter(
        onCopyClick = { field, value -> copiedValues += field to value },
    )

    @BeforeEach
    fun resetCopiedValues() {
        copiedValues.clear()
    }

    @Test
    fun `GIVEN SEPA credentials WHEN converted THEN SEPA rows in order with the IBAN grouped by four`() {
        // Act
        val requisites = converter.convert(MockBankCredentials.sepaBankCredentials())

        // Assert
        assertThat(requisites.map { it.toRow() }).containsExactly(
            Row(
                key = "Beneficiary name",
                title = resourceReference(R.string.virtual_account_requisites_beneficiary_name),
                value = "Ivan Ivanov",
                copyValue = "Ivan Ivanov",
            ),
            Row(
                key = "IBAN",
                title = resourceReference(R.string.virtual_account_requisites_iban),
                value = "DE89 3704 0044 0532 0130 00",
                copyValue = "DE89370400440532013000",
            ),
            Row(
                key = "BIC/SWIFT code",
                title = resourceReference(R.string.virtual_account_requisites_bic),
                value = "COBADEFFXXX",
                copyValue = "COBADEFFXXX",
            ),
            Row(
                key = "Bank name",
                title = resourceReference(R.string.virtual_account_requisites_bank_name),
                value = "Commerzbank",
                copyValue = "Commerzbank",
            ),
            Row(
                key = "Bank address",
                title = resourceReference(R.string.virtual_account_requisites_bank_address),
                value = "Kaiserplatz, 60311 Frankfurt am Main, DE",
                copyValue = "Kaiserplatz, 60311 Frankfurt am Main, DE",
            ),
        ).inOrder()
    }

    @Test
    fun `GIVEN SEPA credentials with a payment reference WHEN converted THEN reference is the last row`() {
        // Act
        val requisites = converter.convert(MockBankCredentials.sepaBankCredentials(paymentReference = "TNG7K2Q9"))

        // Assert
        assertThat(requisites.last().toRow()).isEqualTo(
            Row(
                key = "Reference",
                title = resourceReference(R.string.virtual_account_requisites_reference),
                value = "TNG7K2Q9",
                copyValue = "TNG7K2Q9",
            ),
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN SEPA credentials with a missing field WHEN converted THEN its row is hidden`(model: MissingFieldModel) {
        // Act
        val requisites = converter.convert(model.credentials)

        // Assert
        assertThat(requisites.map { it.key }).containsExactlyElementsIn(model.expectedKeys).inOrder()
    }

    @ParameterizedTest
    @MethodSource("provideIbanModels")
    fun `GIVEN IBAN WHEN converted THEN shown in groups of four and kept whole for copying`(model: IbanModel) {
        // Act
        val iban = converter.convert(MockBankCredentials.sepaBankCredentials(iban = model.iban))
            .single { it.key == "IBAN" }

        // Assert
        assertThat(iban.value to iban.copyValue).isEqualTo(model.expectedShown to model.iban)
    }

    @Test
    fun `GIVEN SEPA rows WHEN IBAN copied THEN IBAN field copied without spaces`() {
        // Arrange
        val iban = converter.convert(MockBankCredentials.sepaBankCredentials()).single { it.key == "IBAN" }

        // Act
        iban.onCopyClick()

        // Assert
        assertThat(copiedValues).containsExactly(RequisiteField.IBAN to "DE89370400440532013000")
    }

    private fun provideTestModels() = listOf(
        MissingFieldModel(
            credentials = MockBankCredentials.sepaBankCredentials(bic = null),
            expectedKeys = listOf("Beneficiary name", "IBAN", "Bank name", "Bank address"),
        ),
        MissingFieldModel(
            credentials = MockBankCredentials.sepaBankCredentials(paymentReference = " "),
            expectedKeys = listOf("Beneficiary name", "IBAN", "BIC/SWIFT code", "Bank name", "Bank address"),
        ),
        MissingFieldModel(
            credentials = MockBankCredentials.sepaBankCredentials()
                .copy(beneficiaryName = "", beneficiaryBankAddress = ""),
            expectedKeys = listOf("IBAN", "BIC/SWIFT code", "Bank name"),
        ),
    )

    private fun provideIbanModels() = listOf(
        IbanModel(iban = "DE89370400440532013000", expectedShown = "DE89 3704 0044 0532 0130 00"),
        IbanModel(iban = "NL91ABNA0417164300", expectedShown = "NL91 ABNA 0417 1643 00"),
        IbanModel(iban = "FR1420041010050500013M02606", expectedShown = "FR14 2004 1010 0505 0001 3M02 606"),
    )

    private fun RequisiteUM.toRow() = Row(key = key, title = title, value = value, copyValue = copyValue)

    data class Row(val key: String, val title: TextReference, val value: String, val copyValue: String)

    data class MissingFieldModel(val credentials: BankCredentials, val expectedKeys: List<String>)

    data class IbanModel(val iban: String, val expectedShown: String)
}