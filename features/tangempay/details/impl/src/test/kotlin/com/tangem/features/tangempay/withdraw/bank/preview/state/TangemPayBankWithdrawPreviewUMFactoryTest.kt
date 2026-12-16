package com.tangem.features.tangempay.withdraw.bank.preview.state

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.account.AccountIconUM
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.bankOfframpQuote
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawSource
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawFromUM
import com.tangem.features.tangempay.withdraw.bank.model.NewRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.model.toFormValues
import com.tangem.features.tangempay.withdraw.bank.navigation.BankWithdrawEditTarget
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.paymentToken
import com.tangem.features.tangempay.withdraw.bank.personalFormValues
import com.tangem.features.tangempay.withdraw.bank.preview.completion.CompletionState
import com.tangem.features.tangempay.withdraw.bank.preview.model.LockedQuote
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewState
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.CancelTransferUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.ConversionUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.DetailRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.Failed
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeeRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeesUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.PoweredByUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RateLockUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RecipientCardUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.RecipientCheck
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.Summary
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.joda.time.DateTime
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

private const val FORM_VALUES_KT = "com.tangem.features.tangempay.withdraw.bank.model.BankAccountDetailsFormValuesKt"

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayBankWithdrawPreviewUMFactoryTest {

    private val userWalletId = UserWalletId("011")
    private val edited = mutableListOf<BankWithdrawEditTarget>()
    private var railClicks = 0
    private val callbacks = TangemPayBankWithdrawPreviewUMFactory.Callbacks(
        onBackClick = {},
        onCloseClick = {},
        onSendClick = {},
        onRetryClick = {},
        onFixRecipientClick = {},
        onEditClick = { edited += it },
        onRailClick = { railClicks++ },
        onCheckLaterClick = {},
        onCancelTransferClick = {},
        onProviderClick = {},
    )
    private val factory = factoryFor(account = BankWithdrawSourceAccount.Payment(userWalletId))

    @BeforeEach
    fun resetState() {
        edited.clear()
        railClicks = 0
    }

    @Test
    fun `GIVEN saved individual recipient WHEN create THEN transfer summary and three recipient cards`() {
        // Act
        val actual = factory.create(draft = savedDraft(), state = PreviewState()) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(actual.header.title).isEqualTo(resourceReference(R.string.tangempay_withdraw_bank_confirm_title))
        assertThat(transfer.amount.amount).isEqualTo("$500")
        assertThat(transfer.amount.balance).isEqualTo("$2,325.55")
        assertThat(transfer.amount.symbol).isEqualTo("USDC")
        assertThat(transfer.route.rail).isEqualTo(BankRail.ACH)
        assertThat(transfer.route.fee).isEqualTo("$1")
        assertThat(transfer.sendingSummary).isEqualTo(
            resourceReference(
                R.string.tangempay_withdraw_bank_sending_summary,
                wrappedList("$501", resourceReference(R.string.tangempay_bank_transfer_fee_ach), "$1"),
            ),
        )
        assertThat(actual.recipientCards.map { card -> card.rows.map { it.label } }).containsExactly(
            listOf(BankWithdrawFormField.AccountNumber.label, BankWithdrawFormField.RoutingNumber.label),
            listOf(
                BankWithdrawFormField.FirstName.label,
                BankWithdrawFormField.LastName.label,
                BankWithdrawFormField.Country.label,
                BankWithdrawFormField.Region.label,
                BankWithdrawFormField.City.label,
                BankWithdrawFormField.AddressLine1.label,
                BankWithdrawFormField.PostalCode.label,
            ),
            listOf(
                BankWithdrawFormField.BankName.label,
                BankWithdrawFormField.BankRegion.label,
                BankWithdrawFormField.BankCity.label,
                BankWithdrawFormField.BankAddressLine1.label,
                BankWithdrawFormField.BankPostalCode.label,
            ),
        ).inOrder()
        assertThat(actual.recipientCards[1].rows.map { it.value })
            .containsExactly("Andrei", "Melnikov", "US", "NY", "New York", "1 Main St", "10001")
            .inOrder()
        assertThat(actual.isSendEnabled).isTrue()
        assertThat(actual.isSending).isFalse()
    }

    @Test
    fun `GIVEN rail named by the catalog WHEN create THEN that name in the route and the summary`() {
        // Arrange
        val draft = savedDraft().copy(destination = offrampDestination(rail = BankRail.WIRE, feeName = "FedWire"))

        // Act
        val actual = factory.create(draft = draft, state = PreviewState()) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.route.title).isEqualTo(stringReference("FedWire"))
        assertThat(transfer.sendingSummary).isEqualTo(
            resourceReference(
                R.string.tangempay_withdraw_bank_sending_summary,
                wrappedList("$501", stringReference("FedWire"), "$1"),
            ),
        )
    }

    @Test
    fun `GIVEN business recipient WHEN create THEN person card starts with business name`() {
        // Arrange
        val draft = savedDraft().copy(recipient = bankAccount(beneficiary = Beneficiary.Business(name = "Arasaka")))

        // Act
        val actual = factory.create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards[1].rows.first())
            .isEqualTo(TangemPayBankWithdrawPreviewUM.DetailRowUM(BankWithdrawFormField.BusinessName.label, "Arasaka"))
        assertThat(actual.recipientCards[1].rows).hasSize(6)
    }

    @Test
    fun `GIVEN recipient details map missing a field WHEN create THEN that row is dropped without throwing`() {
        // Arrange
        val recipient = bankAccount(id = "acc-1")
        val details = recipient.details
        val valuesMissingCity = details.toFormValues() - BankWithdrawFormField.City
        val draft = savedDraft().copy(recipient = recipient)

        // Act
        val actual = try {
            mockkStatic(FORM_VALUES_KT)
            every { details.toFormValues() } returns valuesMissingCity
            factory.create(draft = draft, state = PreviewState()) as Summary
        } finally {
            unmockkStatic(FORM_VALUES_KT)
        }

        // Assert
        assertThat(actual.recipientCards[1].rows.map { it.label }).doesNotContain(BankWithdrawFormField.City.label)
        assertThat(actual.recipientCards[1].rows).hasSize(6)
    }

    @Test
    fun `GIVEN saved recipient without a region WHEN create THEN the blank region row is dropped`() {
        // Arrange
        val recipient = bankAccount(id = "acc-1")
        val details = recipient.details
        val valuesWithoutRegion = details.toFormValues() + (BankWithdrawFormField.Region to "")
        val draft = savedDraft().copy(recipient = recipient)

        // Act
        val actual = try {
            mockkStatic(FORM_VALUES_KT)
            every { details.toFormValues() } returns valuesWithoutRegion
            factory.create(draft = draft, state = PreviewState()) as Summary
        } finally {
            unmockkStatic(FORM_VALUES_KT)
        }

        // Assert
        assertThat(actual.recipientCards[1].rows.map { it.label }).doesNotContain(BankWithdrawFormField.Region.label)
        assertThat(actual.recipientCards[1].rows).hasSize(6)
    }

    @Test
    fun `GIVEN saved recipient without bank details WHEN create THEN no empty card shown`() {
        // Arrange
        val recipient = bankAccount(id = "acc-1").let { account ->
            account.copy(details = account.details.copy(bankName = null, bankAddress = null))
        }

        // Act
        val actual = factory.create(draft = savedDraft().copy(recipient = recipient), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards).containsExactly(
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(BankWithdrawFormField.AccountNumber.label, "0000000000"),
                    DetailRowUM(BankWithdrawFormField.RoutingNumber.label, "021000021"),
                ),
                onClick = null,
            ),
            RecipientCardUM(
                rows = persistentListOf(
                    DetailRowUM(BankWithdrawFormField.FirstName.label, "Andrei"),
                    DetailRowUM(BankWithdrawFormField.LastName.label, "Melnikov"),
                    DetailRowUM(BankWithdrawFormField.Country.label, "US"),
                    DetailRowUM(BankWithdrawFormField.Region.label, "NY"),
                    DetailRowUM(BankWithdrawFormField.City.label, "New York"),
                    DetailRowUM(BankWithdrawFormField.AddressLine1.label, "1 Main St"),
                    DetailRowUM(BankWithdrawFormField.PostalCode.label, "10001"),
                ),
                onClick = null,
            ),
        ).inOrder()
    }

    @Test
    fun `GIVEN saved SPEI recipient with a bank name WHEN create THEN only the CLABE and name cards`() {
        // Arrange
        val recipient = bankAccount(id = "acc-1").let { account ->
            account.copy(
                details = account.details.copy(
                    currency = "MXN",
                    rail = BankRail.SPEI,
                    bankName = "BBVA Mexico",
                    accountNumber = "002010077777777771",
                    routingNumber = null,
                ),
            )
        }

        // Act
        val actual = factory.create(draft = savedDraft().copy(recipient = recipient), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards.map { card -> card.rows.map(DetailRowUM::label) }).containsExactly(
            listOf(BankWithdrawFormField.Clabe.label),
            listOf(BankWithdrawFormField.FirstName.label, BankWithdrawFormField.LastName.label),
        ).inOrder()
    }

    @Test
    fun `GIVEN recipient not loaded WHEN create THEN no recipient cards and send disabled`() {
        // Act
        val actual = factory.create(draft = savedDraft().copy(recipient = null), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer).isNotNull()
        assertThat(actual.recipientCards).isEmpty()
        assertThat(actual.isSendEnabled).isFalse()
    }

    @Test
    fun `GIVEN resumed order whose recipient still loads WHEN create THEN transfer shown and recipient rows pending`() {
        // Arrange
        val draft = sepaDraft().copy(recipient = null)

        // Act
        val actual = factoryFor(account = EUR_ACCOUNT).create(draft = draft, state = PreviewState(isResuming = true))

        // Assert
        val summary = actual as Summary
        assertThat(summary.transfer).isNotNull()
        assertThat(summary.recipientCards).containsExactly(
            pendingCard(BankWithdrawFormField.Iban),
            pendingCard(
                BankWithdrawFormField.FirstName,
                BankWithdrawFormField.LastName,
                BankWithdrawFormField.Country,
                BankWithdrawFormField.Region,
                BankWithdrawFormField.City,
                BankWithdrawFormField.AddressLine1,
                BankWithdrawFormField.PostalCode,
            ),
            pendingCard(BankWithdrawFormField.BankName),
        ).inOrder()
        assertThat(summary.isSendEnabled).isFalse()
        assertThat(summary.deleteOrder).isNull()
    }

    @Test
    fun `GIVEN resumed order with its recipient loaded WHEN resume not settled THEN Send and delete order wait`() {
        // Act
        val actual = factoryFor(account = EUR_ACCOUNT).create(
            draft = sepaDraft(),
            state = PreviewState(isResuming = true),
        ) as Summary

        // Assert
        assertThat(actual.recipientCards.flatMap { it.rows }.all { it.value != null }).isTrue()
        assertThat(actual.isSendEnabled).isFalse()
        assertThat(actual.deleteOrder).isNull()
    }

    @Test
    fun `GIVEN draft without amount step data WHEN create THEN no transfer and send disabled`() {
        // Act
        val actual = factory.create(
            draft = BankWithdrawDraft(entry = BankWithdrawEntry.Saved("acc-1"), recipient = bankAccount()),
            state = PreviewState(),
        ) as Summary

        // Assert
        assertThat(actual.transfer).isNull()
        assertThat(actual.recipientCards).hasSize(3)
        assertThat(actual.isSendEnabled).isFalse()
    }

    @Test
    fun `GIVEN sending WHEN create THEN summary is sending and send still enabled`() {
        // Arrange
        val state = PreviewState(completion = CompletionState.Sending)

        // Act
        val actual = factory.create(draft = savedDraft(), state = state) as Summary

        // Assert
        assertThat(actual.isSending).isTrue()
        assertThat(actual.isSendEnabled).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideGeneralFailureModels")
    fun `GIVEN general failure WHEN create THEN error result with retry only when it can help`(
        model: GeneralFailureModel,
    ) {
        // Arrange
        val state = PreviewState(completion = CompletionState.Failed(model.failure))

        // Act
        val actual = factory.create(draft = savedDraft(), state = state)

        // Assert
        assertThat(actual).isEqualTo(
            Failed(
                title = resourceReference(R.string.tangempay_withdraw_bank_error_general_title),
                description = resourceReference(R.string.common_try_again_later),
                icon = TangemStatusIcon.Kind.Warning,
                onCloseClick = callbacks.onCloseClick,
                onRetryClick = model.onRetryClick,
            ),
        )
    }

    private fun provideGeneralFailureModels() = listOf(
        GeneralFailureModel(failure = PreviewFailure.General, onRetryClick = callbacks.onRetryClick),
        GeneralFailureModel(failure = PreviewFailure.TransferOutcomeUnknown, onRetryClick = null),
        GeneralFailureModel(failure = PreviewFailure.UnpayableOrder, onRetryClick = null),
    )

    internal data class GeneralFailureModel(val failure: PreviewFailure, val onRetryClick: (() -> Unit)?)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN unsupported failure WHEN create THEN unavailable result without retry`(model: UnavailableModel) {
        // Arrange
        val state = PreviewState(completion = CompletionState.Failed(model.failure))

        // Act
        val actual = factory.create(draft = savedDraft(), state = state)

        // Assert
        assertThat(actual).isEqualTo(
            Failed(
                title = resourceReference(model.titleRes),
                description = resourceReference(R.string.common_try_again_later),
                icon = TangemStatusIcon.Kind.HeartBroken,
                onCloseClick = callbacks.onCloseClick,
                onRetryClick = null,
            ),
        )
    }

    private fun provideTestModels() = listOf(
        UnavailableModel(PreviewFailure.RecipientRegion, R.string.tangempay_withdraw_bank_error_recipient_region),
        UnavailableModel(PreviewFailure.SenderRegion, R.string.tangempay_withdraw_bank_error_sender_region),
        UnavailableModel(PreviewFailure.Business, R.string.tangempay_withdraw_bank_error_business),
        UnavailableModel(
            failure = PreviewFailure.UnsupportedConfiguration,
            titleRes = R.string.tangempay_withdraw_bank_error_region_title,
        ),
    )

    internal data class UnavailableModel(val failure: PreviewFailure, val titleRes: Int)

    @ParameterizedTest
    @MethodSource("provideRecipientRejectedModels")
    fun `GIVEN recipient rejected WHEN create THEN transfer rows, a cancel and Try again for a typed one`(
        model: RecipientRejectedModel,
    ) {
        // Arrange
        val state = PreviewState(
            completion = CompletionState.Failed(PreviewFailure.RecipientRejected),
            isCancellingTransfer = model.isCancelling,
        )

        // Act
        val actual = eurFactory().create(draft = model.draft, state = state)

        // Assert
        assertThat(actual).isEqualTo(
            Failed(
                title = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_title),
                description = resourceReference(R.string.tangempay_withdraw_bank_recipient_failed_description),
                icon = TangemStatusIcon.Kind.Warning,
                onCloseClick = callbacks.onCloseClick,
                onRetryClick = model.onRetryClick,
                retryText = resourceReference(R.string.alert_button_try_again),
                rows = sepaTransferRows(),
                cancelTransfer = CancelTransferUM(
                    isInProgress = model.isCancelling,
                    onClick = callbacks.onCancelTransferClick,
                ),
            ),
        )
    }

    private fun provideRecipientRejectedModels() = listOf(
        RecipientRejectedModel(
            name = "recipient typed in the wizard",
            draft = newSepaDraft(),
            onRetryClick = callbacks.onFixRecipientClick,
            isCancelling = false,
        ),
        RecipientRejectedModel(
            name = "saved recipient",
            draft = sepaDraft(),
            onRetryClick = null,
            isCancelling = false,
        ),
        RecipientRejectedModel(
            name = "cancelling",
            draft = newSepaDraft(),
            onRetryClick = callbacks.onFixRecipientClick,
            isCancelling = true,
        ),
    )

    internal data class RecipientRejectedModel(
        val name: String,
        val draft: BankWithdrawDraft,
        val onRetryClick: (() -> Unit)?,
        val isCancelling: Boolean,
    ) {
        override fun toString(): String = name
    }

    @ParameterizedTest
    @MethodSource("provideRecipientCheckModels")
    fun `GIVEN recipient check WHEN create THEN check screen with the transfer rows and a cancel`(
        model: RecipientCheckModel,
    ) {
        // Arrange
        val state = PreviewState(completion = model.completion, isCancellingTransfer = model.isCancelling)

        // Act
        val actual = eurFactory().create(draft = model.draft, state = state)

        // Assert
        assertThat(actual).isEqualTo(
            RecipientCheck(
                rows = model.rows,
                cancelTransfer = CancelTransferUM(
                    isInProgress = model.isCancelling,
                    onClick = callbacks.onCancelTransferClick,
                ),
                onCheckLaterClick = callbacks.onCheckLaterClick,
            ),
        )
    }

    private fun provideRecipientCheckModels() = listOf(
        RecipientCheckModel(
            name = "saved recipient, check outlasts the wait",
            draft = sepaDraft(),
            completion = CompletionState.RecipientCheckContinues,
            isCancelling = false,
            rows = sepaTransferRows(),
        ),
        RecipientCheckModel(
            name = "saved recipient, cancelling",
            draft = sepaDraft(),
            completion = CompletionState.RecipientCheckContinues,
            isCancelling = true,
            rows = sepaTransferRows(),
        ),
        RecipientCheckModel(
            name = "new recipient being checked",
            draft = newRecipientDraft(fields = NEW_SEPA_FIELDS).copy(
                destination = sepaDestination(),
                networkFee = BigDecimal("0.03"),
            ),
            completion = CompletionState.CheckingRecipient,
            isCancelling = false,
            rows = persistentListOf(
                DetailRowUM(label = resourceReference(R.string.send_recipient), value = "Anna Müller"),
                DetailRowUM(label = BankWithdrawFormField.Iban.label, value = "FR14 … 2606"),
                DetailRowUM(label = resourceReference(R.string.common_sending), value = "€501.03"),
            ),
        ),
    )

    internal data class RecipientCheckModel(
        val name: String,
        val draft: BankWithdrawDraft,
        val completion: CompletionState,
        val isCancelling: Boolean,
        val rows: ImmutableList<DetailRowUM>,
    ) {
        override fun toString(): String = name
    }

    @Test
    fun `GIVEN saved recipient being checked WHEN create THEN Confirm stays with Send in progress`() {
        // Arrange
        val state = PreviewState(completion = CompletionState.CheckingRecipient)

        // Act
        val actual = eurFactory().create(draft = sepaDraft(), state = state) as Summary

        // Assert
        assertThat(actual.isSending).isTrue()
        assertThat(actual.isSendEnabled).isFalse()
    }

    @ParameterizedTest
    @MethodSource("provideCancelTransferModels")
    fun `GIVEN source account WHEN create THEN Confirm offers delete order only for the EUR account`(
        model: CancelTransferModel,
    ) {
        // Arrange
        val state = PreviewState(isCancellingTransfer = model.isCancelling)

        // Act
        val actual = factoryFor(account = model.account).create(draft = model.draft, state = state) as Summary

        // Assert
        assertThat(actual.deleteOrder).isEqualTo(model.expected)
        assertThat(actual.isSendEnabled).isEqualTo(!model.isCancelling)
    }

    private fun provideCancelTransferModels() = listOf(
        CancelTransferModel(
            account = EUR_ACCOUNT,
            draft = sepaDraft(),
            isCancelling = false,
            expected = CancelTransferUM(isInProgress = false, onClick = callbacks.onCancelTransferClick),
        ),
        CancelTransferModel(
            account = EUR_ACCOUNT,
            draft = sepaDraft(),
            isCancelling = true,
            expected = CancelTransferUM(isInProgress = true, onClick = callbacks.onCancelTransferClick),
        ),
        CancelTransferModel(account = MONEY_ACCOUNT, draft = savedDraft(), isCancelling = false, expected = null),
        CancelTransferModel(
            account = BankWithdrawSourceAccount.Payment(userWalletId),
            draft = savedDraft(),
            isCancelling = false,
            expected = null,
        ),
    )

    internal data class CancelTransferModel(
        val account: BankWithdrawSourceAccount,
        val draft: BankWithdrawDraft,
        val isCancelling: Boolean,
        val expected: CancelTransferUM?,
    )

    @ParameterizedTest
    @MethodSource("provideExchangeRateModels")
    fun `GIVEN source account WHEN create THEN exchange rate shown only for the EUR account`(
        model: ExchangeRateModel,
    ) {
        // Act
        val actual = factoryFor(account = model.account).create(draft = model.draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.exchangeRate).isEqualTo(model.expected)
    }

    private fun provideExchangeRateModels() = listOf(
        ExchangeRateModel(account = EUR_ACCOUNT, draft = sepaDraft(), expected = "1 EURC = 1 EUR"),
        ExchangeRateModel(account = MONEY_ACCOUNT, draft = savedDraft(), expected = null),
        ExchangeRateModel(
            account = BankWithdrawSourceAccount.Payment(userWalletId),
            draft = savedDraft(),
            expected = null,
        ),
    )

    internal data class ExchangeRateModel(
        val account: BankWithdrawSourceAccount,
        val draft: BankWithdrawDraft,
        val expected: String?,
    )

    @ParameterizedTest
    @MethodSource("provideFromModels")
    fun `GIVEN source account WHEN create THEN amount card is from that account`(model: FromModel) {
        // Arrange
        val accountFactory = factoryFor(account = model.account)

        // Act
        val actual = accountFactory.create(draft = savedDraft(), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.amount?.from).isEqualTo(model.expected)
    }

    private fun provideFromModels() = listOf(
        FromModel(
            account = BankWithdrawSourceAccount.Payment(userWalletId),
            expected = BankWithdrawFromUM(
                title = resourceReference(R.string.tangempay_payment_account),
                icon = AccountIconUM.Payment,
            ),
        ),
        FromModel(
            account = BankWithdrawSourceAccount.Money(
                userWalletId,
                productInstanceId = "instance-1",
                currency = MoneyAccountCurrency.USD,
            ),
            expected = BankWithdrawFromUM(
                title = resourceReference(R.string.money_account_main_name),
                icon = AccountIconUM.Money(MoneyAccountCurrency.USD),
            ),
        ),
    )

    internal data class FromModel(val account: BankWithdrawSourceAccount, val expected: BankWithdrawFromUM)

    @ParameterizedTest
    @MethodSource("provideFooterModels")
    fun `GIVEN source account and network fee WHEN create THEN rail fee footer and button follow them`(
        model: FooterModel,
    ) {
        // Arrange
        val accountFactory = factoryFor(account = model.account)

        // Act
        val actual = accountFactory.create(
            draft = savedDraft().copy(networkFee = model.networkFee),
            state = PreviewState(),
        ) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.route.fee).isEqualTo(model.expectedRailFee)
        assertThat(transfer.sendingSummary).isEqualTo(model.expectedSummary)
        assertThat(actual.sendText).isEqualTo(model.expectedSendText)
    }

    private fun provideFooterModels() = listOf(
        FooterModel(
            account = BankWithdrawSourceAccount.Payment(userWalletId),
            networkFee = BigDecimal.ZERO,
            expectedRailFee = "$1",
            expectedSummary = resourceReference(
                R.string.tangempay_withdraw_bank_sending_summary,
                wrappedList("$501", resourceReference(R.string.tangempay_bank_transfer_fee_ach), "$1"),
            ),
            expectedSendText = resourceReference(R.string.common_send),
        ),
        FooterModel(
            account = MONEY_ACCOUNT,
            networkFee = BigDecimal("0.03"),
            expectedRailFee = "~$1.03",
            expectedSummary = resourceReference(
                R.string.money_account_send_fees_footer,
                wrappedList(resourceReference(R.string.tangempay_bank_transfer_fee_ach)),
            ),
            expectedSendText = resourceReference(R.string.money_account_send_send_button, wrappedList("$501.03")),
        ),
    )

    internal data class FooterModel(
        val account: BankWithdrawSourceAccount,
        val networkFee: BigDecimal,
        val expectedRailFee: String,
        val expectedSummary: TextReference,
        val expectedSendText: TextReference,
    )

    @Test
    fun `GIVEN new recipient WHEN create THEN amount and every recipient card is tappable`() {
        // Act
        val actual = factory.create(draft = newRecipientDraft(), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.amount?.onClick).isNotNull()
        assertThat(actual.recipientCards.map { it.onClick != null }).containsExactly(true, true, true)
    }

    @Test
    fun `GIVEN new recipient WHEN card tapped THEN edit target matches the card`() {
        // Arrange
        val actual = factory.create(draft = newRecipientDraft(), state = PreviewState()) as Summary

        // Act
        actual.transfer?.amount?.onClick?.invoke()
        actual.recipientCards.forEach { card -> card.onClick?.invoke() }

        // Assert
        assertThat(edited).containsExactly(
            BankWithdrawEditTarget.Amount,
            BankWithdrawEditTarget.RecipientDetails,
            BankWithdrawEditTarget.RecipientDetails,
            BankWithdrawEditTarget.BankDetails,
        ).inOrder()
    }

    @Test
    fun `GIVEN new SEPA recipient WHEN bank card tapped THEN recipient details reopen`() {
        // Arrange
        val draft = newRecipientDraft(fields = NEW_SEPA_FIELDS).copy(destination = sepaDestination())
        val actual = eurFactory().create(draft = draft, state = PreviewState()) as Summary

        // Act
        actual.recipientCards.last().onClick?.invoke()

        // Assert
        assertThat(edited).containsExactly(BankWithdrawEditTarget.RecipientDetails)
    }

    @Test
    fun `GIVEN new recipient not sending WHEN rail row tapped THEN the rail callback fires`() {
        // Arrange
        val actual = factory.create(draft = newRecipientDraft(), state = PreviewState()) as Summary

        // Act
        actual.transfer?.route?.onClick?.invoke()

        // Assert
        assertThat(railClicks).isEqualTo(1)
        assertThat(edited).isEmpty()
    }

    @Test
    fun `GIVEN sending WHEN create THEN the rail row is read-only`() {
        // Arrange
        val state = PreviewState(completion = CompletionState.Sending)

        // Act
        val actual = factory.create(draft = newRecipientDraft(), state = state) as Summary

        // Assert
        assertThat(actual.transfer?.route?.onClick).isNull()
    }

    @Test
    fun `GIVEN new SEPA recipient of the EUR account WHEN create THEN the rail row is read-only`() {
        // Arrange
        val draft = newRecipientDraft(fields = NEW_SEPA_FIELDS).copy(destination = sepaDestination())

        // Act
        val actual = eurFactory().create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.route?.onClick).isNull()
    }

    @Test
    fun `GIVEN custom money account token WHEN create THEN amount card icon has no custom badge`() {
        // Arrange
        val draft = sepaDraft().copy(source = bankWithdrawSource(token = paymentToken().copy(isCustom = true)))

        // Act
        val actual = eurFactory().create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.amount?.icon?.shouldShowCustomBadge).isFalse()
    }

    @Test
    fun `GIVEN saved recipient not sending WHEN create THEN the rail row is read-only`() {
        // Act
        val actual = factory.create(draft = savedDraft(), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.route?.onClick).isNull()
    }

    @Test
    fun `GIVEN saved recipient WHEN create THEN the recipient cards are read-only`() {
        // Act
        val actual = factory.create(draft = savedDraft(), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.amount?.onClick).isNotNull()
        assertThat(actual.recipientCards.map { it.onClick }).containsExactly(null, null, null)
    }

    @Test
    fun `GIVEN sending WHEN create THEN amount and every recipient card is read-only`() {
        // Arrange
        val state = PreviewState(completion = CompletionState.Sending)

        // Act
        val actual = factory.create(draft = newRecipientDraft(), state = state) as Summary

        // Assert
        assertThat(actual.transfer?.amount?.onClick).isNull()
        assertThat(actual.recipientCards.map { it.onClick }).containsExactly(null, null, null)
    }

    @Test
    fun `GIVEN new recipient with names WHEN create THEN recipient card shows names`() {
        // Arrange
        val draft = newRecipientDraft(
            displayNames = mapOf(
                BankWithdrawFormField.Country to "United States",
                BankWithdrawFormField.Region to "California",
                BankWithdrawFormField.BankRegion to "California",
            ),
        )

        // Act
        val actual = factory.create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards[1].rows.map { it.value })
            .containsExactly(
                "Saburo",
                "Arasaka",
                "United States",
                "California",
                "Night City",
                "Megatower H10, 322F",
                "90001",
            )
            .inOrder()
        assertThat(actual.recipientCards[2].rows.map { it.value })
            .containsExactly("Arasaka Bank", "California", "Night City", "Ebunike st., 32A", "90002")
            .inOrder()
    }

    @Test
    fun `GIVEN saved recipient WHEN create THEN recipient card shows codes`() {
        // Act
        val actual = factory.create(draft = savedDraft(), state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards[1].rows.map { it.value })
            .containsExactly("Andrei", "Melnikov", "US", "NY", "New York", "1 Main St", "10001")
            .inOrder()
        assertThat(actual.recipientCards[2].rows.map { it.value })
            .containsExactly("Test Bank", "NY", "New York", "1 Main St", "10001")
            .inOrder()
    }

    @ParameterizedTest
    @MethodSource("provideSavedAddressModels")
    fun `GIVEN saved recipient and country names WHEN create THEN country named and SEPA region code left out`(
        model: SavedAddressModel,
    ) {
        // Arrange
        val recipient = bankAccount(id = "acc-1", rail = model.rail).let { account ->
            account.copy(
                details = account.details.copy(
                    beneficiaryAddress = PostalAddress(
                        line1 = "Unter den Linden 1",
                        line2 = null,
                        city = "Berlin",
                        region = model.region,
                        postalCode = "10117",
                        countryCode = model.countryCode,
                    ),
                ),
            )
        }

        // Act
        val actual = factory.create(
            draft = savedDraft().copy(recipient = recipient),
            state = PreviewState(countryNames = model.countryNames),
        ) as Summary

        // Assert
        val addressLabels = setOf(BankWithdrawFormField.Country.label, BankWithdrawFormField.Region.label)
        assertThat(actual.recipientCards.flatMap(RecipientCardUM::rows).filter { it.label in addressLabels })
            .containsExactlyElementsIn(model.expected)
            .inOrder()
    }

    private fun provideSavedAddressModels() = listOf(
        SavedAddressModel(
            rail = BankRail.SEPA,
            countryCode = "DE",
            region = "BE",
            countryNames = mapOf("DE" to "Germany"),
            expected = listOf(DetailRowUM(BankWithdrawFormField.Country.label, "Germany")),
        ),
        SavedAddressModel(
            rail = BankRail.SEPA,
            countryCode = "fr",
            region = "J",
            countryNames = mapOf("FR" to "France"),
            expected = listOf(DetailRowUM(BankWithdrawFormField.Country.label, "France")),
        ),
        SavedAddressModel(
            rail = BankRail.SEPA,
            countryCode = "ES",
            region = "MD",
            countryNames = emptyMap(),
            expected = listOf(DetailRowUM(BankWithdrawFormField.Country.label, "ES")),
        ),
        SavedAddressModel(
            rail = BankRail.SEPA,
            countryCode = "DE",
            region = "BE",
            countryNames = null,
            expected = listOf(DetailRowUM(BankWithdrawFormField.Country.label, null)),
        ),
        SavedAddressModel(
            rail = BankRail.ACH,
            countryCode = "CY",
            region = "Nicosia",
            countryNames = null,
            expected = listOf(
                DetailRowUM(BankWithdrawFormField.Country.label, null),
                DetailRowUM(BankWithdrawFormField.Region.label, "Nicosia"),
            ),
        ),
        SavedAddressModel(
            rail = BankRail.SEPA,
            countryCode = "US",
            region = "NY",
            countryNames = mapOf("US" to "United States"),
            expected = listOf(
                DetailRowUM(BankWithdrawFormField.Country.label, "United States"),
                DetailRowUM(BankWithdrawFormField.Region.label, "NY"),
            ),
        ),
        SavedAddressModel(
            rail = BankRail.ACH,
            countryCode = "US",
            region = "NY",
            countryNames = mapOf("US" to "United States"),
            expected = listOf(
                DetailRowUM(BankWithdrawFormField.Country.label, "United States"),
                DetailRowUM(BankWithdrawFormField.Region.label, "NY"),
            ),
        ),
        SavedAddressModel(
            rail = BankRail.WIRE,
            countryCode = "DE",
            region = "Bavaria",
            countryNames = mapOf("DE" to "Germany"),
            expected = listOf(
                DetailRowUM(BankWithdrawFormField.Country.label, "Germany"),
                DetailRowUM(BankWithdrawFormField.Region.label, "Bavaria"),
            ),
        ),
    )

    @Test
    fun `GIVEN new recipient and country names still loading WHEN create THEN picked names shown without a shimmer`() {
        // Arrange
        val draft = newRecipientDraft(displayNames = mapOf(BankWithdrawFormField.Country to "United States"))

        // Act
        val actual = factory.create(draft = draft, state = PreviewState(countryNames = null)) as Summary

        // Assert
        val rows = actual.recipientCards.flatMap(RecipientCardUM::rows)
        assertThat(rows.map(DetailRowUM::value)).doesNotContain(null)
        assertThat(rows.first { it.label == BankWithdrawFormField.Country.label }.value).isEqualTo("United States")
    }

    @Test
    fun `GIVEN new recipient with a typed region WHEN create THEN the typed text shown`() {
        // Arrange
        val draft = newRecipientDraft(
            fields = personalFormValues + mapOf(
                BankWithdrawFormField.Country to "MC",
                BankWithdrawFormField.Region to "Bavaria",
            ),
            displayNames = mapOf(
                BankWithdrawFormField.Country to "Monaco",
                BankWithdrawFormField.Region to "",
            ),
        )

        // Act
        val actual = factory.create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards[1].rows.map { it.value })
            .containsExactly("Saburo", "Arasaka", "Monaco", "Bavaria", "Night City", "Megatower H10, 322F", "90001")
            .inOrder()
    }

    @Test
    fun `GIVEN cold wallet WHEN preview created THEN send button carries the Tangem icon`() {
        // Act
        val actual = factory.create(draft = savedDraft(), state = PreviewState(isColdWallet = true)) as Summary

        // Assert
        assertThat(actual.isColdWallet).isTrue()
    }

    @Test
    fun `GIVEN hot wallet WHEN preview created THEN send button has no icon`() {
        // Act
        val actual = factory.create(draft = savedDraft(), state = PreviewState(isColdWallet = false)) as Summary

        // Assert
        assertThat(actual.isColdWallet).isFalse()
    }

    @Test
    fun `GIVEN money account SPEI draft without a quote yet WHEN create THEN quote values shimmer and Send waits`() {
        // Act
        val actual = moneyAccountFactory().create(draft = speiDraft(), state = PreviewState()) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.route.eta).isEqualTo(resourceReference(R.string.tangempay_withdraw_bank_eta_within_minutes))
        assertThat(transfer.route.fee).isNull()
        assertThat(transfer.conversion).isEqualTo(
            ConversionUM(rate = null, recipientGets = null, rateLock = RateLockUM.Loading),
        )
        assertThat(transfer.fees).isEqualTo(speiFees(railFee = null, total = null))
        assertThat(actual.isSendEnabled).isFalse()
        assertThat(actual.sendText).isEqualTo(
            resourceReference(R.string.money_account_send_send_button, wrappedList("$505.59")),
        )
    }

    @Test
    fun `GIVEN money account SPEI draft and a locked quote WHEN create THEN quote terms shown and Send enabled`() {
        // Arrange
        val state = PreviewState(quote = LockedQuote(quote = speiQuote(), secondsLeft = 868))

        // Act
        val actual = moneyAccountFactory().create(draft = speiDraft(), state = state) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.route.fee).isEqualTo("~$5.59")
        assertThat(transfer.conversion).isEqualTo(
            ConversionUM(
                rate = "1 USD = 18.7 MXN",
                recipientGets = "MX$9,350",
                rateLock = RateLockUM.Countdown(
                    text = resourceReference(R.string.money_account_send_rate_lock, wrappedList("14:28")),
                ),
            ),
        )
        assertThat(transfer.fees).isEqualTo(speiFees(railFee = "$5.56", total = "~$5.59"))
        assertThat(transfer.sendingSummary).isEqualTo(
            resourceReference(R.string.money_account_send_fees_footer, wrappedList(stringReference("SPEI"))),
        )
        assertThat(actual.isSendEnabled).isTrue()
        assertThat(actual.sendText).isEqualTo(
            resourceReference(R.string.money_account_send_send_button, wrappedList("$505.59")),
        )
    }

    @ParameterizedTest
    @CsvSource("505.58, false", "505.59, true")
    fun `GIVEN locked quote WHEN create THEN Send is enabled only while the balance covers the quoted total`(
        balance: BigDecimal,
        isSendEnabled: Boolean,
    ) {
        // Arrange
        val draft = speiDraft().copy(source = bankWithdrawSource(fiatBalance = balance))
        val state = PreviewState(quote = LockedQuote(quote = speiQuote(), secondsLeft = 868))

        // Act
        val actual = moneyAccountFactory().create(draft = draft, state = state) as Summary

        // Assert
        assertThat(actual.isSendEnabled).isEqualTo(isSendEnabled)
    }

    @ParameterizedTest
    @MethodSource("provideQuotesOffTheRequest")
    fun `GIVEN quote off the requested amount, fee or tariff WHEN create THEN its fees stay hidden and Send waits`(
        quote: BankOfframpQuote,
    ) {
        // Arrange
        val state = PreviewState(quote = LockedQuote(quote = quote, secondsLeft = 868))

        // Act
        val actual = moneyAccountFactory().create(draft = speiDraft(), state = state) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.route.fee).isNull()
        assertThat(transfer.fees).isEqualTo(speiFees(railFee = null, total = null))
        assertThat(actual.isSendEnabled).isFalse()
        assertThat(actual.sendText).isEqualTo(
            resourceReference(R.string.money_account_send_send_button, wrappedList("$505.59")),
        )
    }

    @Test
    fun `GIVEN quote without a fee amount WHEN create THEN the estimated fee and total are marked approximate`() {
        // Arrange
        val state = PreviewState(quote = LockedQuote(quote = speiQuote().copy(feeAmount = null), secondsLeft = 5))

        // Act
        val actual = moneyAccountFactory().create(draft = speiDraft(), state = state) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        val conversion = requireNotNull(transfer.conversion)
        assertThat(transfer.route.fee).isEqualTo("~$5.59")
        assertThat(transfer.fees).isEqualTo(speiFees(railFee = "~$5.56", total = "~$5.59"))
        assertThat(conversion.rateLock).isEqualTo(
            RateLockUM.Countdown(text = resourceReference(R.string.money_account_send_rate_lock, wrappedList("00:05"))),
        )
    }

    @Test
    fun `GIVEN quote the device clock cannot time WHEN create THEN its terms are shown without a rate lock`() {
        // Arrange
        val state = PreviewState(quote = LockedQuote(quote = speiQuote(), secondsLeft = null))

        // Act
        val actual = moneyAccountFactory().create(draft = speiDraft(), state = state) as Summary

        // Assert
        val conversion = requireNotNull(actual.transfer?.conversion)
        assertThat(conversion.rate).isEqualTo("1 USD = 18.7 MXN")
        assertThat(conversion.rateLock).isEqualTo(RateLockUM.Hidden)
        assertThat(actual.isSendEnabled).isTrue()
    }

    @ParameterizedTest
    @MethodSource("provideNoConversionModels")
    fun `GIVEN transfer that does not convert WHEN create THEN no conversion block and Send does not wait`(
        model: NoConversionModel,
    ) {
        // Arrange
        val accountFactory = factoryFor(account = model.account)

        // Act
        val actual = accountFactory.create(draft = model.draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.conversion).isNull()
        assertThat(actual.isSendEnabled).isTrue()
    }

    private fun provideQuotesOffTheRequest() = listOf(
        speiQuote().copy(sourceAmount = BigDecimal("506.00")),
        speiQuote().copy(feeAmount = BigDecimal("5.58")),
        speiQuote().copy(feeAmount = BigDecimal("5.06"), fee = speiDestination().fee.copy(fixedAmount = null)),
    )

    private fun provideNoConversionModels() = listOf(
        NoConversionModel(account = MONEY_ACCOUNT, draft = savedDraft()),
        NoConversionModel(account = BankWithdrawSourceAccount.Payment(userWalletId), draft = speiDraft()),
    )

    internal data class NoConversionModel(val account: BankWithdrawSourceAccount, val draft: BankWithdrawDraft)

    private fun moneyAccountFactory() = factoryFor(account = MONEY_ACCOUNT)

    private fun factoryFor(account: BankWithdrawSourceAccount) = TangemPayBankWithdrawPreviewUMFactory(
        sourceAccount = account,
        callbacks = callbacks,
    )

    @ParameterizedTest
    @MethodSource("provideFeeBreakdownModels")
    fun `GIVEN money account bank transfer WHEN create THEN fees list rail network and total`(
        model: FeeBreakdownModel,
    ) {
        // Arrange
        val draft = savedDraft().copy(destination = model.destination, networkFee = BigDecimal("0.03"))

        // Act
        val actual = moneyAccountFactory().create(draft = draft, state = PreviewState()) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.fees).isEqualTo(
            fees(railLabel = model.expectedRailLabel, railFee = model.expectedRailFee, total = model.expectedTotal),
        )
        assertThat(transfer.route.fee).isEqualTo(model.expectedTotal)
        assertThat(transfer.conversion).isNull()
        assertThat(actual.isSendEnabled).isTrue()
    }

    private fun provideFeeBreakdownModels() = listOf(
        FeeBreakdownModel(
            destination = offrampDestination(),
            expectedRailLabel = resourceReference(R.string.tangempay_bank_transfer_fee_ach),
            expectedRailFee = "$1",
            expectedTotal = "~$1.03",
        ),
        FeeBreakdownModel(
            destination = offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00")),
            expectedRailLabel = resourceReference(R.string.tangempay_bank_transfer_fee_fedwire),
            expectedRailFee = "$11",
            expectedTotal = "~$11.03",
        ),
        FeeBreakdownModel(
            destination = offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00"), feeName = "FedWire"),
            expectedRailLabel = stringReference("FedWire"),
            expectedRailFee = "$11",
            expectedTotal = "~$11.03",
        ),
    )

    internal data class FeeBreakdownModel(
        val destination: OfframpDestination,
        val expectedRailLabel: TextReference,
        val expectedRailFee: String,
        val expectedTotal: String,
    )

    @ParameterizedTest
    @MethodSource("provideEstimatedTotalModels")
    fun `GIVEN exact rail fee and estimated network fee WHEN create THEN fees total is approximate`(
        model: EstimatedTotalModel,
    ) {
        // Arrange
        val accountFactory = factoryFor(account = model.account)

        // Act
        val actual = accountFactory.create(draft = model.draft, state = PreviewState()) as Summary

        // Assert
        val fees = requireNotNull(actual.transfer?.fees)
        assertThat(fees.rows.map { it.value }).containsExactlyElementsIn(model.expectedRowValues).inOrder()
        assertThat(fees.total).isEqualTo(model.expectedTotal)
    }

    private fun provideEstimatedTotalModels() = listOf(
        EstimatedTotalModel(
            account = EUR_ACCOUNT,
            draft = sepaDraft().copy(networkFee = BigDecimal("0.02")),
            expectedRowValues = listOf("€0", "€1", "~€0.02"),
            expectedTotal = "~€1.02",
        ),
        EstimatedTotalModel(
            account = MONEY_ACCOUNT,
            draft = savedDraft().copy(networkFee = BigDecimal("0.02")),
            expectedRowValues = listOf("$1", "~$0.02"),
            expectedTotal = "~$1.02",
        ),
    )

    internal data class EstimatedTotalModel(
        val account: BankWithdrawSourceAccount,
        val draft: BankWithdrawDraft,
        val expectedRowValues: List<String>,
        val expectedTotal: String,
    )

    @Test
    fun `GIVEN SPEI with a fixed fee WHEN create THEN the rail row keeps the fee next to the rail`() {
        // Arrange
        val draft = speiDraft().copy(destination = offrampDestination(rail = BankRail.SPEI, minDays = 0, maxDays = 0))

        // Act
        val actual = moneyAccountFactory().create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.fees).isEqualTo(
            fees(
                railLabel = combinedReference(stringReference("SPEI"), stringReference(" $1")),
                railFee = null,
                total = null,
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideNoFeeBreakdownModels")
    fun `GIVEN payment account WHEN create THEN no fees block`(model: NoFeeBreakdownModel) {
        // Arrange
        val accountFactory = factoryFor(account = model.account)

        // Act
        val actual = accountFactory.create(draft = model.draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.fees).isNull()
    }

    private fun provideNoFeeBreakdownModels() = listOf(
        NoFeeBreakdownModel(account = BankWithdrawSourceAccount.Payment(userWalletId), draft = savedDraft()),
        NoFeeBreakdownModel(account = BankWithdrawSourceAccount.Payment(userWalletId), draft = speiDraft()),
    )

    internal data class NoFeeBreakdownModel(val account: BankWithdrawSourceAccount, val draft: BankWithdrawDraft)

    private fun fees(railLabel: TextReference, railFee: String?, total: String?) = FeesUM(
        rows = persistentListOf(
            FeeRowUM(label = railLabel, value = railFee),
            FeeRowUM(
                label = resourceReference(R.string.money_account_send_fees_network, wrappedList("Polygon")),
                value = "~$0.03",
            ),
        ),
        total = total,
    )

    private fun speiFees(railFee: String?, total: String?) = fees(
        railLabel = combinedReference(stringReference("SPEI"), stringReference(" $0.50 + 1%")),
        railFee = railFee,
        total = total,
    )

    @ParameterizedTest
    @MethodSource("provideSepaCardModels")
    fun `GIVEN SEPA recipient WHEN create THEN full IBAN, holder and bank name sit on their own cards`(
        model: SepaCardModel,
    ) {
        // Act
        val actual = eurFactory().create(draft = model.draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.recipientCards.map { it.rows }).containsExactlyElementsIn(model.expectedRows).inOrder()
    }

    private fun provideSepaCardModels() = listOf(
        SepaCardModel(
            draft = sepaDraft().copy(
                recipient = bankAccount(
                    id = "acc-1",
                    beneficiary = Beneficiary.Individual(firstName = "Saburo", lastName = "Arasaka"),
                    accountNumber = "DE89370400440532013000",
                    rail = BankRail.SEPA,
                ),
            ),
            expectedRows = listOf(
                persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.Iban.label, value = "DE89 3704 0044 0532 0130 00"),
                ),
                persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.FirstName.label, value = "Saburo"),
                    DetailRowUM(label = BankWithdrawFormField.LastName.label, value = "Arasaka"),
                    DetailRowUM(label = BankWithdrawFormField.Country.label, value = "US"),
                    DetailRowUM(label = BankWithdrawFormField.Region.label, value = "NY"),
                    DetailRowUM(label = BankWithdrawFormField.City.label, value = "New York"),
                    DetailRowUM(label = BankWithdrawFormField.AddressLine1.label, value = "1 Main St"),
                    DetailRowUM(label = BankWithdrawFormField.PostalCode.label, value = "10001"),
                ),
                persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.BankName.label, value = "Test Bank"),
                ),
            ),
        ),
        SepaCardModel(
            draft = newRecipientDraft(fields = NEW_SEPA_FIELDS).copy(destination = sepaDestination()),
            expectedRows = listOf(
                persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.Iban.label, value = "FR14 2004 1010 0505 0001 3M02 606"),
                ),
                persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.FirstName.label, value = "Anna"),
                    DetailRowUM(label = BankWithdrawFormField.LastName.label, value = "Müller"),
                    DetailRowUM(label = BankWithdrawFormField.Country.label, value = "FR"),
                    DetailRowUM(label = BankWithdrawFormField.Region.label, value = "Île-de-France"),
                    DetailRowUM(label = BankWithdrawFormField.City.label, value = "Paris"),
                    DetailRowUM(label = BankWithdrawFormField.AddressLine1.label, value = "1 Rue de Rivoli"),
                    DetailRowUM(label = BankWithdrawFormField.PostalCode.label, value = "75001"),
                ),
                persistentListOf(
                    DetailRowUM(label = BankWithdrawFormField.BankName.label, value = "BNP Paribas"),
                ),
            ),
        ),
    )

    internal data class SepaCardModel(
        val draft: BankWithdrawDraft,
        val expectedRows: List<ImmutableList<DetailRowUM>>,
    )

    @Test
    fun `GIVEN EUR account WHEN create THEN SEPA and network fees listed and Send names the total`() {
        // Arrange
        val accountFactory = factoryFor(account = EUR_ACCOUNT)

        // Act
        val actual = accountFactory.create(draft = sepaDraft(), state = PreviewState()) as Summary

        // Assert
        val transfer = requireNotNull(actual.transfer)
        assertThat(transfer.fees).isEqualTo(
            moonpayFees(percentage = "0%", transactionFee = "€0", bankingFee = "€1", total = "~€1.03"),
        )
        assertThat(transfer.route.fee).isEqualTo("~€1.03")
        assertThat(transfer.sendingSummary).isEqualTo(
            resourceReference(R.string.money_account_send_fees_footer, wrappedList(stringReference("SEPA"))),
        )
        assertThat(actual.sendText).isEqualTo(
            resourceReference(R.string.money_account_send_send_button, wrappedList("€501.03")),
        )
    }

    @ParameterizedTest
    @MethodSource("provideSepaTariffModels")
    fun `GIVEN SEPA tariff WHEN create THEN transaction and banking fees split the rail fee`(model: SepaTariffModel) {
        // Arrange
        val draft = sepaDraft().copy(destination = model.destination)

        // Act
        val actual = eurFactory().create(draft = draft, state = PreviewState()) as Summary

        // Assert
        assertThat(actual.transfer?.fees).isEqualTo(model.expected)
    }

    private fun provideSepaTariffModels() = listOf(
        SepaTariffModel(
            destination = sepaDestination(),
            expected = moonpayFees(percentage = "0%", transactionFee = "€0", bankingFee = "€1", total = "~€1.03"),
        ),
        SepaTariffModel(
            destination = offrampDestination(
                rail = BankRail.SEPA,
                fee = BigDecimal("1"),
                calculationType = FeeCalculationType.PERCENTAGE,
                feeCurrency = "EUR",
                fixedFeeAmount = BigDecimal("0.50"),
            ),
            expected = moonpayFees(percentage = "1%", transactionFee = "€5.06", bankingFee = "€0.50", total = "~€5.59"),
        ),
    )

    internal data class SepaTariffModel(val destination: OfframpDestination, val expected: FeesUM)

    private fun moonpayFees(percentage: String, transactionFee: String, bankingFee: String, total: String) = FeesUM(
        rows = persistentListOf(
            FeeRowUM(
                label = resourceReference(R.string.money_account_send_fees_transaction_fee, wrappedList(percentage)),
                value = transactionFee,
            ),
            FeeRowUM(
                label = resourceReference(
                    R.string.money_account_send_fees_banking_fee,
                    wrappedList(stringReference("SEPA")),
                ),
                value = bankingFee,
            ),
            FeeRowUM(label = resourceReference(R.string.money_account_send_fees_network_fee), value = "~€0.03"),
        ),
        total = total,
        poweredBy = PoweredByUM(provider = "MoonPay", onClick = callbacks.onProviderClick),
    )

    private fun eurFactory() = factoryFor(account = EUR_ACCOUNT)

    private fun sepaDestination() = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR")

    private fun pendingCard(vararg fields: BankWithdrawFormField) = RecipientCardUM(
        rows = fields.map { field -> DetailRowUM(label = field.label, value = null) }.toImmutableList(),
        onClick = null,
    )

    private fun sepaDraft() = savedDraft().copy(
        recipient = bankAccount(
            id = "acc-1",
            beneficiary = Beneficiary.Individual(firstName = " Saburo", lastName = "Arasaka "),
            accountNumber = "DE89370400440532013000",
            rail = BankRail.SEPA,
        ),
        destination = sepaDestination(),
        networkFee = BigDecimal("0.03"),
    )

    private fun newSepaDraft() = newRecipientDraft(
        fields = personalFormValues + (BankWithdrawFormField.Iban to "DE89 3704 0044 0532 0130 00"),
    ).copy(
        destination = sepaDestination(),
        networkFee = BigDecimal("0.03"),
    )

    private fun sepaTransferRows() = persistentListOf(
        DetailRowUM(label = resourceReference(R.string.send_recipient), value = "Saburo Arasaka"),
        DetailRowUM(label = BankWithdrawFormField.Iban.label, value = "DE89 … 3000"),
        DetailRowUM(label = resourceReference(R.string.common_sending), value = "€501.03"),
    )

    private fun speiDraft() = savedDraft().copy(
        destination = speiDestination(),
        networkFee = BigDecimal("0.03"),
    )

    private fun speiQuote() = bankOfframpQuote(
        expiresAt = DateTime.parse("2026-11-10T10:15:00Z"),
    )

    private fun savedDraft() = BankWithdrawDraft(
        entry = BankWithdrawEntry.Saved("acc-1"),
        recipient = bankAccount(id = "acc-1"),
        amount = BigDecimal("500"),
        source = bankWithdrawSource(),
        destination = offrampDestination(),
    )

    private fun newRecipientDraft(
        fields: Map<BankWithdrawFormField, String> = personalFormValues,
        displayNames: Map<BankWithdrawFormField, String> = emptyMap(),
    ) = BankWithdrawDraft(
        entry = BankWithdrawEntry.NewPersonal,
        recipient = null,
        newRecipient = NewRecipientDraft(
            isThirdParty = false,
            accountType = BankAccountType.CHECKING,
            fields = fields,
            displayNames = displayNames,
        ),
        amount = BigDecimal("500"),
        source = bankWithdrawSource(),
        destination = offrampDestination(),
    )

    internal data class SavedAddressModel(
        val rail: BankRail,
        val countryCode: String,
        val region: String,
        val countryNames: Map<String, String>?,
        val expected: List<DetailRowUM>,
    )

    private companion object {
        val MONEY_ACCOUNT = BankWithdrawSourceAccount.Money(
            UserWalletId("011"),
            productInstanceId = "instance-1",
            currency = MoneyAccountCurrency.USD,
        )
        val EUR_ACCOUNT = BankWithdrawSourceAccount.Money(
            userWalletId = UserWalletId("011"),
            productInstanceId = "instance-eur",
            currency = MoneyAccountCurrency.EUR,
        )
        val NEW_SEPA_FIELDS = mapOf(
            BankWithdrawFormField.Iban to "FR1420041010050500013M02606",
            BankWithdrawFormField.BankName to "BNP Paribas",
            BankWithdrawFormField.FirstName to "Anna",
            BankWithdrawFormField.LastName to "Müller",
            BankWithdrawFormField.Country to "FR",
            BankWithdrawFormField.Region to "Île-de-France",
            BankWithdrawFormField.City to "Paris",
            BankWithdrawFormField.AddressLine1 to "1 Rue de Rivoli",
            BankWithdrawFormField.PostalCode to "75001",
        )
    }
}