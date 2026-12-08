package com.tangem.features.tangempay.withdraw.bank.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import org.junit.jupiter.api.Test

internal class NewRecipientDraftTest {

    private val personalFields = mapOf(
        BankWithdrawFormField.AccountNumber to "4830019271",
        BankWithdrawFormField.RoutingNumber to "021000021",
        BankWithdrawFormField.FirstName to "Basit",
        BankWithdrawFormField.LastName to "Didenko",
        BankWithdrawFormField.Country to "us",
        BankWithdrawFormField.Region to "ny",
        BankWithdrawFormField.City to "New York",
        BankWithdrawFormField.AddressLine1 to "1 Main St",
        BankWithdrawFormField.PostalCode to "10001",
        BankWithdrawFormField.BankName to "Test Bank",
        BankWithdrawFormField.BankRegion to "ca",
        BankWithdrawFormField.BankCity to "San Francisco",
        BankWithdrawFormField.BankAddressLine1 to "2 Bank St",
        BankWithdrawFormField.BankPostalCode to "94105",
    )

    private val sepaFields = mapOf(
        BankWithdrawFormField.Iban to "DE89370400440532013000",
        BankWithdrawFormField.BankName to " Commerzbank ",
        BankWithdrawFormField.FirstName to "Anna",
        BankWithdrawFormField.LastName to "Müller",
        BankWithdrawFormField.Country to "de",
        BankWithdrawFormField.Region to "Bayern",
        BankWithdrawFormField.City to "München",
        BankWithdrawFormField.AddressLine1 to "Hauptstraße 12",
        BankWithdrawFormField.PostalCode to "80331",
    )

    private val businessFields = personalFields
        .minus(BankWithdrawFormField.FirstName)
        .minus(BankWithdrawFormField.LastName)
        .plus(BankWithdrawFormField.BusinessName to "Raxanax")

    @Test
    fun `GIVEN complete personal draft WHEN to bank account details THEN codes uppercased and us region uppercased`() {
        // Arrange
        val draft = NewRecipientDraft(
            isThirdParty = true,
            accountType = BankAccountType.SAVINGS,
            fields = personalFields,
        )

        // Act
        val actual = draft.toBankAccountDetails(rail = BankRail.WIRE, isBusiness = false)

        // Assert
        assertThat(actual).isEqualTo(
            BankAccountDetails(
                currency = "USD",
                rail = BankRail.WIRE,
                isThirdParty = true,
                beneficiary = Beneficiary.Individual(firstName = "Basit", lastName = "Didenko"),
                beneficiaryAddress = PostalAddress(
                    line1 = "1 Main St",
                    line2 = null,
                    city = "New York",
                    region = "NY",
                    postalCode = "10001",
                    countryCode = "US",
                ),
                bankName = "Test Bank",
                bankAddress = PostalAddress(
                    line1 = "2 Bank St",
                    line2 = null,
                    city = "San Francisco",
                    region = "CA",
                    postalCode = "94105",
                    countryCode = "US",
                ),
                accountNumber = "4830019271",
                routingNumber = "021000021",
                accountType = BankAccountType.SAVINGS,
            ),
        )
    }

    @Test
    fun `GIVEN complete business draft WHEN to bank account details THEN business beneficiary`() {
        // Arrange
        val draft = answeredDraft(fields = businessFields, isThirdParty = true)

        // Act
        val actual = draft.toBankAccountDetails(rail = BankRail.ACH, isBusiness = true)

        // Assert
        assertThat(actual.beneficiary).isEqualTo(Beneficiary.Business(name = "Raxanax"))
        assertThat(actual.isThirdParty).isTrue()
        assertThat(actual.accountType).isEqualTo(BankAccountType.CHECKING)
    }

    @Test
    fun `GIVEN business SPEI draft WHEN to bank account details THEN own MXN CLABE without address or bank`() {
        // Arrange
        val draft = NewRecipientDraft(
            isThirdParty = true,
            fields = mapOf(
                BankWithdrawFormField.Clabe to " 002010077777777771 ",
                BankWithdrawFormField.BusinessName to "Raxanax",
            ),
        )

        // Act
        val actual = draft.toBankAccountDetails(rail = BankRail.SPEI, isBusiness = true)

        // Assert
        assertThat(actual).isEqualTo(
            BankAccountDetails(
                currency = "MXN",
                rail = BankRail.SPEI,
                isThirdParty = false,
                beneficiary = Beneficiary.Business(name = "Raxanax"),
                beneficiaryAddress = null,
                bankName = null,
                bankAddress = null,
                accountNumber = "002010077777777771",
                routingNumber = null,
                accountType = null,
            ),
        )
    }

    @Test
    fun `GIVEN complete SEPA draft WHEN to bank account details THEN own compact EUR IBAN without bank address`() {
        // Arrange
        val grouped = BankWithdrawFormField.Iban to "de89 3704 0044 0532 0130 00"
        val draft = NewRecipientDraft(fields = sepaFields + grouped)

        // Act
        val actual = draft.toBankAccountDetails(rail = BankRail.SEPA, isBusiness = false)

        // Assert
        assertThat(actual).isEqualTo(
            BankAccountDetails(
                currency = "EUR",
                rail = BankRail.SEPA,
                isThirdParty = false,
                beneficiary = Beneficiary.Individual(firstName = "Anna", lastName = "Müller"),
                beneficiaryAddress = PostalAddress(
                    line1 = "Hauptstraße 12",
                    line2 = null,
                    city = "München",
                    region = "Bayern",
                    postalCode = "80331",
                    countryCode = "DE",
                ),
                bankName = "Commerzbank",
                bankAddress = null,
                accountNumber = "DE89370400440532013000",
                routingNumber = null,
                accountType = null,
            ),
        )
    }

    @Test
    fun `GIVEN SEPA fields without transfer or account type WHEN is complete THEN true unless bank name blank`() {
        // Arrange
        val draft = NewRecipientDraft(fields = sepaFields)
        val withoutBankName = NewRecipientDraft(fields = sepaFields + (BankWithdrawFormField.BankName to " "))

        // Assert
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.SEPA)).isTrue()
        assertThat(withoutBankName.isComplete(isBusiness = false, rail = BankRail.SEPA)).isFalse()
    }

    @Test
    fun `GIVEN complete SEPA wizard draft WHEN to new bank account details THEN SEPA details`() {
        // Arrange
        val draft = BankWithdrawDraft(
            entry = BankWithdrawEntry.NewPersonal,
            newRecipient = NewRecipientDraft(fields = sepaFields),
            destination = offrampDestination(rail = BankRail.SEPA),
        )

        // Act
        val actual = draft.toNewBankAccountDetails()

        // Assert
        assertThat(actual?.rail).isEqualTo(BankRail.SEPA)
        assertThat(actual?.accountNumber).isEqualTo("DE89370400440532013000")
    }

    @Test
    fun `GIVEN CLABE and names without transfer or account type WHEN is complete for SPEI THEN true`() {
        // Arrange
        val draft = NewRecipientDraft(
            fields = mapOf(
                BankWithdrawFormField.Clabe to "002010077777777771",
                BankWithdrawFormField.FirstName to "Maria",
                BankWithdrawFormField.LastName to "Lopez",
            ),
        )

        // Assert
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.SPEI)).isTrue()
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.ACH)).isFalse()
    }

    @Test
    fun `GIVEN business fields WHEN checked as personal THEN incomplete`() {
        // Arrange
        val draft = answeredDraft(fields = businessFields)

        // Assert
        assertThat(draft.isComplete(isBusiness = true, rail = BankRail.ACH)).isTrue()
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.ACH)).isFalse()
    }

    @Test
    fun `GIVEN blank bank name WHEN is complete THEN false`() {
        // Arrange
        val draft = answeredDraft(fields = personalFields + (BankWithdrawFormField.BankName to "  "))

        // Assert
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.ACH)).isFalse()
    }

    @Test
    fun `GIVEN no bank region WHEN is complete THEN false`() {
        // Arrange
        val draft = answeredDraft(fields = personalFields - BankWithdrawFormField.BankRegion)

        // Assert
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.ACH)).isFalse()
    }

    @Test
    fun `GIVEN draft without transfer type WHEN is complete THEN false`() {
        // Arrange
        val draft = NewRecipientDraft(accountType = BankAccountType.CHECKING, fields = personalFields)

        // Assert
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.ACH)).isFalse()
    }

    @Test
    fun `GIVEN draft without account type WHEN is complete THEN false`() {
        // Arrange
        val draft = NewRecipientDraft(isThirdParty = false, fields = personalFields)

        // Assert
        assertThat(draft.isComplete(isBusiness = false, rail = BankRail.ACH)).isFalse()
    }

    @Test
    fun `GIVEN wizard draft without destination WHEN to new bank account details THEN null`() {
        // Arrange
        val draft = BankWithdrawDraft(
            entry = BankWithdrawEntry.NewPersonal,
            newRecipient = answeredDraft(fields = personalFields),
        )

        // Assert
        assertThat(draft.toNewBankAccountDetails()).isNull()
    }

    @Test
    fun `GIVEN complete wizard draft WHEN to new bank account details THEN details with chosen rail`() {
        // Arrange
        val draft = BankWithdrawDraft(
            entry = BankWithdrawEntry.NewBusiness,
            newRecipient = answeredDraft(fields = businessFields, isThirdParty = true),
            destination = offrampDestination(rail = BankRail.WIRE),
        )

        // Act
        val actual = draft.toNewBankAccountDetails()

        // Assert
        assertThat(actual?.rail).isEqualTo(BankRail.WIRE)
        assertThat(actual?.beneficiary).isEqualTo(Beneficiary.Business(name = "Raxanax"))
    }

    @Test
    fun `GIVEN incomplete wizard draft WHEN to new bank account details THEN null`() {
        // Arrange
        val draft = BankWithdrawDraft(
            entry = BankWithdrawEntry.NewPersonal,
            newRecipient = answeredDraft(fields = personalFields - BankWithdrawFormField.City),
            destination = offrampDestination(),
        )

        // Assert
        assertThat(draft.toNewBankAccountDetails()).isNull()
    }

    /** A draft with both choice steps answered — the only state in which the form fields decide completeness. */
    private fun answeredDraft(
        fields: Map<BankWithdrawFormField, String>,
        isThirdParty: Boolean = false,
        accountType: BankAccountType = BankAccountType.CHECKING,
    ) = NewRecipientDraft(isThirdParty = isThirdParty, accountType = accountType, fields = fields)
}