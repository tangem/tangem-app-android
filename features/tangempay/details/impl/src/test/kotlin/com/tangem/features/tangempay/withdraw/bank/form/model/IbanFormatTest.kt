package com.tangem.features.tangempay.withdraw.bank.form.model

import androidx.compose.ui.text.AnnotatedString
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class IbanFormatTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Validate {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN iban WHEN validate THEN expected verdict`(model: ValidateModel) {
            // Act
            val actual = IbanFormat.validate(model.iban)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ValidateModel(iban = "DE89370400440532013000", expected = null),
            ValidateModel(iban = "de89 3704 0044 0532 0130 00", expected = null),
            ValidateModel(iban = "FR1420041010050500013M02606", expected = null),
            ValidateModel(iban = "NL91ABNA0417164300", expected = null),
            ValidateModel(iban = "NO9386011117947", expected = null),
            ValidateModel(iban = "MT84MALT011000012345MTLCAST001S", expected = null),
            ValidateModel(iban = "CH9300762011623852957", expected = null),
            ValidateModel(iban = "GB29NWBK60161331926819", expected = null),
            ValidateModel(iban = "AL47212110090000000235698741", expected = null),
            ValidateModel(iban = "VA59001123000012345678", expected = null),
            ValidateModel(iban = "GE29NB0000000101904917", expected = BankWithdrawFieldError.IbanOutsideSepa),
            ValidateModel(iban = "GE8446882019378847202012", expected = BankWithdrawFieldError.IbanOutsideSepa),
            ValidateModel(iban = "US12", expected = BankWithdrawFieldError.IbanOutsideSepa),
            ValidateModel(iban = "DE89370400440532013001", expected = BankWithdrawFieldError.InvalidIban),
            ValidateModel(iban = "DE8937040044053201300", expected = BankWithdrawFieldError.InvalidIban),
            ValidateModel(iban = "DE893704004405320130000", expected = BankWithdrawFieldError.InvalidIban),
            ValidateModel(iban = "DEAB370400440532013000", expected = BankWithdrawFieldError.InvalidIban),
            ValidateModel(iban = "D", expected = BankWithdrawFieldError.InvalidIban),
            ValidateModel(iban = "1289370400440532013000", expected = BankWithdrawFieldError.InvalidIban),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Sanitize {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN typed text WHEN sanitize THEN only upper-case Latin letters and digits kept`(model: SanitizeModel) {
            // Act
            val actual = IbanFormat.sanitize(model.input)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SanitizeModel(input = "de89 3704 0044 0532 0130 00", expected = "DE89370400440532013000"),
            SanitizeModel(input = "DE89-3704.0044", expected = "DE8937040044"),
            SanitizeModel(input = "DÉ89Ж1", expected = "D891"),
            SanitizeModel(input = "A".repeat(40), expected = "A".repeat(34)),
            SanitizeModel(input = "", expected = ""),
        )
    }

    @Nested
    inner class GroupedDisplay {

        @Test
        fun `GIVEN compact iban WHEN transformed THEN grouped by four`() {
            // Act
            val actual = IbanVisualTransformation.filter(AnnotatedString("DE89370400440532013000"))

            // Assert
            assertThat(actual.text.text).isEqualTo("DE89 3704 0044 0532 0130 00")
        }

        @Test
        fun `GIVEN grouped iban WHEN offsets mapped both ways THEN cursor keeps its character`() {
            // Arrange
            val mapping = IbanVisualTransformation.filter(AnnotatedString("DE893704")).offsetMapping

            // Act
            val toTransformed = (0..8).map(mapping::originalToTransformed)
            val toOriginal = (0..9).map(mapping::transformedToOriginal)

            // Assert
            assertThat(toTransformed).containsExactly(0, 1, 2, 3, 4, 6, 7, 8, 9).inOrder()
            assertThat(toOriginal).containsExactly(0, 1, 2, 3, 4, 4, 5, 6, 7, 8).inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Mask {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN iban WHEN mask THEN country header and last four kept around an ellipsis`(model: MaskModel) {
            // Act
            val actual = IbanFormat.mask(model.iban)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            MaskModel(iban = "DE89370400440532013000", expected = "DE89 … 3000"),
            MaskModel(iban = "de89 3704 0044 0532 0130 00", expected = "DE89 … 3000"),
            MaskModel(iban = "ES9121000418450200051332", expected = "ES91 … 1332"),
            MaskModel(iban = "DE891234", expected = "DE891234"),
            MaskModel(iban = "DE89", expected = "DE89"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Group {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN iban WHEN group THEN whole iban split into blocks of four`(model: GroupModel) {
            // Act
            val actual = IbanFormat.group(model.iban)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            GroupModel(iban = "DE89370400440532013000", expected = "DE89 3704 0044 0532 0130 00"),
            GroupModel(iban = "de89 3704 0044 0532 0130 00", expected = "DE89 3704 0044 0532 0130 00"),
            GroupModel(iban = "FR1420041010050500013M02606", expected = "FR14 2004 1010 0505 0001 3M02 606"),
            GroupModel(iban = "DE89", expected = "DE89"),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ShownAccountNumber {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN saved account on a rail WHEN shown THEN only an IBAN is masked`(model: ShownAccountNumberModel) {
            // Arrange
            val details = bankAccount(accountNumber = model.accountNumber, rail = model.rail).details

            // Act
            val actual = details.shownAccountNumber

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            ShownAccountNumberModel(
                rail = BankRail.SEPA,
                accountNumber = "DE89370400440532013000",
                expected = "DE89 … 3000",
            ),
            ShownAccountNumberModel(rail = BankRail.ACH, accountNumber = "4830019271", expected = "4830019271"),
            ShownAccountNumberModel(rail = BankRail.WIRE, accountNumber = "4830019271", expected = "4830019271"),
            ShownAccountNumberModel(
                rail = BankRail.SPEI,
                accountNumber = "646180157000000004",
                expected = "646180157000000004",
            ),
            ShownAccountNumberModel(rail = null, accountNumber = "4830019271", expected = "4830019271"),
        )
    }

    data class ShownAccountNumberModel(val rail: BankRail?, val accountNumber: String, val expected: String)

    data class ValidateModel(val iban: String, val expected: BankWithdrawFieldError?)

    data class SanitizeModel(val input: String, val expected: String)

    data class MaskModel(val iban: String, val expected: String)

    data class GroupModel(val iban: String, val expected: String)
}