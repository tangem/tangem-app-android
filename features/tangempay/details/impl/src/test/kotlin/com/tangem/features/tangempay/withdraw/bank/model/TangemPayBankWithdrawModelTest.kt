package com.tangem.features.tangempay.withdraw.bank.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.tangempay.TangemPayCountry
import com.tangem.domain.models.tangempay.TangemPayRegion
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.domain.tangempay.usecase.GetTangemPayCountriesUseCase
import com.tangem.domain.tangempay.usecase.GetTangemPayRegionsUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.GetBankAccountsUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.POLYGON_CHAIN_ID
import com.tangem.features.tangempay.withdraw.bank.USDC_POLYGON
import com.tangem.features.tangempay.withdraw.bank.bankOfframpQuote
import com.tangem.features.tangempay.withdraw.bank.bankOfframpTransfer
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.TangemPayBankWithdrawComponent
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawSource
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormFields
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormResult
import com.tangem.features.tangempay.withdraw.bank.navigation.TangemPayBankWithdrawInnerRoute
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.savedRecipientDraft
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import com.tangem.features.tangempay.withdraw.bank.preview.completion.MoonpayWithdrawOrders
import com.tangem.features.tangempay.withdraw.bank.preview.model.toOrderRequest
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.util.Currency

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayBankWithdrawModelTest : TangemPayModelTestBase() {

    private val userWalletId = UserWalletId("011")
    private val getBankAccountsUseCase: GetBankAccountsUseCase = mockk()
    private val getTangemPayCountriesUseCase: GetTangemPayCountriesUseCase = mockk()
    private val getTangemPayRegionsUseCase: GetTangemPayRegionsUseCase = mockk()
    private val moonpayWithdrawOrders: MoonpayWithdrawOrders = mockk()
    private val onWithdrawSent: () -> Unit = mockk(relaxed = true)
    private val dispatchers = TestingCoroutineDispatcherProvider()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            getBankAccountsUseCase,
            getTangemPayCountriesUseCase,
            getTangemPayRegionsUseCase,
            analytics,
            onWithdrawSent,
            moonpayWithdrawOrders,
        )
        coEvery { getBankAccountsUseCase(userWalletId, any(), any()) } returns emptyList<BankAccount>().right()
        coEvery { getTangemPayCountriesUseCase() } returns emptyList<TangemPayCountry>().right()
        coEvery { getTangemPayRegionsUseCase(any()) } returns emptyList<TangemPayRegion>().right()
    }

    @ParameterizedTest
    @MethodSource("provideStepCounterModels")
    fun `GIVEN new personal transfer WHEN wizard opens THEN the amount step counts the steps of the source rail`(
        model: StepCounterModel,
    ) {
        // Act
        val wizard = createModel(
            entry = BankWithdrawEntry.NewPersonal,
            sourceAccount = model.sourceAccount,
            options = model.options,
        )

        // Assert
        val draft = wizard.draft.value
        assertThat(draft.destination).isEqualTo(model.expectedDestination)
        assertThat(BankWithdrawFlow.stepCounter(draft = draft, step = TangemPayBankWithdrawInnerRoute.Amount))
            .isEqualTo(model.expectedCounter)
    }

    @Test
    fun `GIVEN signed order WHEN reported THEN withdraw reported as sent`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal)
        model.onAmountConfirmed(
            BankWithdrawAmountResult(
                amount = BigDecimal("500"),
                source = bankWithdrawSource(),
                destination = offrampDestination(),
                networkFee = BigDecimal.ZERO,
            ),
        )
        model.onOrderCreated(BankOfframpOrderResult(orderId = "order-1", bankAccountId = "acc-7"))

        // Act
        model.onOrderSigned()

        // Assert
        verify(exactly = 1) { onWithdrawSent() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN success screen not shown yet WHEN it is shown THEN the model reports it as shown`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal)
        val wasShown = model.isSuccessShown.value

        // Act
        model.onSuccessShown()

        // Assert
        assertThat(wasShown).isFalse()
        assertThat(model.isSuccessShown.value).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN saved entry WHEN model created THEN recipient loaded into draft`() {
        // Arrange
        val saved = bankAccount(id = "acc-2")
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns listOf(bankAccount(id = "acc-1"), saved).right()

        // Act
        val model = createModel(BankWithdrawEntry.Saved("acc-2"))

        // Assert
        assertThat(model.draft.value).isEqualTo(BankWithdrawDraft(entry = BankWithdrawEntry.Saved("acc-2"), recipient = saved))
        model.onDestroy()
    }

    @Test
    fun `GIVEN resumed order with a kept draft WHEN model created THEN its recipient, amount and fees restored`() {
        // Arrange
        val saved = bankAccount(id = "acc-2", rail = BankRail.SEPA)
        coEvery { getBankAccountsUseCase(userWalletId, any(), any()) } returns listOf(saved).right()
        coEvery { moonpayWithdrawOrders.findDraft(userWalletId, RESUMED_ORDER_ID) } returns keptDraft()

        // Act
        val model = createResumedModel()

        // Assert
        assertThat(model.draft.value).isEqualTo(
            BankWithdrawDraft(
                entry = RESUMED_ENTRY,
                recipient = saved,
                amount = BigDecimal("500.00"),
                source = bankWithdrawSource(),
                destination = SEPA,
                networkFee = BigDecimal("0.01"),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN refusal reopened with its typed recipient WHEN model created THEN form, amount and fees restored`() {
        // Arrange
        val germany = TangemPayCountry(
            code = "DE",
            name = "Germany",
            flagUrl = null,
            isSuggested = false,
            hasRegions = false,
        )
        coEvery { getBankAccountsUseCase(userWalletId, any(), any()) } returns emptyList<BankAccount>().right()
        coEvery { getTangemPayCountriesUseCase() } returns listOf(germany).right()
        coEvery { moonpayWithdrawOrders.findDraft(userWalletId, RESUMED_ORDER_ID) } returns
            keptDraft().copy(recipient = TYPED_SEPA_RECIPIENT)

        // Act
        val model = createModel(
            entry = REJECTED_ENTRY,
            sourceAccount = EUR_ACCOUNT,
            options = bankWithdrawOptions(destinations = listOf(SEPA), currency = Currency.getInstance("EUR")),
        )

        // Assert
        assertThat(model.draft.value).isEqualTo(
            BankWithdrawDraft(
                entry = REJECTED_ENTRY,
                newRecipient = NewRecipientDraft(
                    fields = mapOf(
                        BankWithdrawFormField.Iban to "DE89370400440532013000",
                        BankWithdrawFormField.BankName to "Commerzbank",
                        BankWithdrawFormField.FirstName to "Anna",
                        BankWithdrawFormField.LastName to "Schmidt",
                        BankWithdrawFormField.Country to "DE",
                        BankWithdrawFormField.Region to "Berlin",
                        BankWithdrawFormField.City to "Berlin",
                        BankWithdrawFormField.AddressLine1 to "Unter den Linden 1",
                        BankWithdrawFormField.PostalCode to "10117",
                    ),
                    displayNames = mapOf(
                        BankWithdrawFormField.Iban to "",
                        BankWithdrawFormField.BankName to "",
                        BankWithdrawFormField.FirstName to "",
                        BankWithdrawFormField.LastName to "",
                        BankWithdrawFormField.Country to "Germany",
                        BankWithdrawFormField.Region to "",
                        BankWithdrawFormField.City to "",
                        BankWithdrawFormField.AddressLine1 to "",
                        BankWithdrawFormField.PostalCode to "",
                    ),
                ),
                amount = BigDecimal("500.00"),
                source = bankWithdrawSource(),
                destination = SEPA,
                networkFee = BigDecimal("0.01"),
            ),
        )
        assertThat(model.resumeState.value).isEqualTo(ResumeState.READY)
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideResumeOutcomeModels")
    fun `GIVEN resumed order WHEN saved accounts loaded THEN Confirm is kept only for a payable order`(
        model: ResumeOutcomeModel,
    ) {
        // Arrange
        coEvery { getBankAccountsUseCase(userWalletId, any(), any()) } returns model.accounts.right()
        coEvery { moonpayWithdrawOrders.findDraft(userWalletId, RESUMED_ORDER_ID) } returns model.kept

        // Act
        val wizard = createResumedModel()

        // Assert
        assertThat(wizard.resumeState.value).isEqualTo(model.expected)
        wizard.onDestroy()
    }

    @Test
    fun `GIVEN saved accounts still loading WHEN resumed order kept THEN its amount shows while the resume waits`() {
        // Arrange
        val accounts = CompletableDeferred<List<BankAccount>>()
        coEvery { getBankAccountsUseCase(userWalletId, any(), any()) } coAnswers { accounts.await().right() }
        coEvery { moonpayWithdrawOrders.findDraft(userWalletId, RESUMED_ORDER_ID) } returns keptDraft()

        // Act
        val model = createResumedModel()

        // Assert
        assertThat(model.draft.value.amount).isEqualTo(BigDecimal("500.00"))
        assertThat(model.resumeState.value).isEqualTo(ResumeState.LOADING)
        model.onDestroy()
    }

    @Test
    fun `GIVEN resume in progress WHEN amount confirmed THEN the typed amount wins and the resume ends`() {
        // Arrange
        val accounts = CompletableDeferred<List<BankAccount>>()
        coEvery { getBankAccountsUseCase(userWalletId, any(), any()) } coAnswers { accounts.await().right() }
        coEvery { moonpayWithdrawOrders.findDraft(userWalletId, RESUMED_ORDER_ID) } returns keptDraft()
        val model = createResumedModel()

        // Act
        model.onAmountConfirmed(
            BankWithdrawAmountResult(
                amount = BigDecimal("300"),
                source = bankWithdrawSource(),
                destination = SEPA,
                networkFee = BigDecimal("0.02"),
            ),
        )
        accounts.complete(emptyList())

        // Assert
        assertThat(model.draft.value.amount).isEqualTo(BigDecimal("300"))
        assertThat(model.resumeState.value).isEqualTo(ResumeState.READY)
        model.onDestroy()
    }

    @Test
    fun `GIVEN saved entry without a resumed order WHEN model created THEN nothing is resumed`() {
        // Act
        val model = createModel(BankWithdrawEntry.Saved(bankAccountId = "acc-2"))

        // Assert
        assertThat(model.resumeState.value).isEqualTo(ResumeState.READY)
        coVerify(exactly = 0) { moonpayWithdrawOrders.findDraft(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN options without SPEI WHEN saved entry is a CLABE recipient THEN neither selected nor suggested`() {
        // Arrange
        val clabe = bankAccount(id = "acc-2", rail = BankRail.SPEI)
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns listOf(bankAccount(id = "acc-1"), clabe).right()

        // Act
        val model = createModel(BankWithdrawEntry.Saved("acc-2"))

        // Assert
        assertThat(model.draft.value.recipient).isNull()
        assertThat(model.savedAccounts.value.map { it.id }).containsExactly("acc-1")
        model.onDestroy()
    }

    @Test
    fun `GIVEN saved entry WHEN accounts fail THEN recipient stays null`() {
        // Arrange
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns BankOfframpError.Unknown(null).left()

        // Act
        val model = createModel(BankWithdrawEntry.Saved("acc-2"))

        // Assert
        assertThat(model.draft.value.recipient).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN new personal entry WHEN model created THEN saved accounts loaded once`() {
        // Arrange
        val accounts = listOf(bankAccount(id = "acc-1"), bankAccount(id = "acc-2"))
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns accounts.right()

        // Act
        val model = createModel(BankWithdrawEntry.NewPersonal)

        // Assert
        coVerify(exactly = 1) { getBankAccountsUseCase(userWalletId, any()) }
        assertThat(model.savedAccounts.value).containsExactlyElementsIn(accounts).inOrder()
        assertThat(model.draft.value).isEqualTo(BankWithdrawDraft(entry = BankWithdrawEntry.NewPersonal))
        model.onDestroy()
    }

    @Test
    fun `GIVEN accounts fail WHEN model created THEN saved accounts stay empty`() {
        // Arrange
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns BankOfframpError.Unknown(null).left()

        // Act
        val model = createModel(BankWithdrawEntry.NewPersonal)

        // Assert
        assertThat(model.savedAccounts.value).isEmpty()
        assertThat(model.draft.value).isEqualTo(BankWithdrawDraft(entry = BankWithdrawEntry.NewPersonal))
        model.onDestroy()
    }

    @Test
    fun `GIVEN new business entry WHEN model created THEN draft is third party`() {
        // Act
        val model = createModel(BankWithdrawEntry.NewBusiness)

        // Assert
        assertThat(model.draft.value.newRecipient)
            .isEqualTo(NewRecipientDraft(isThirdParty = true, accountType = null))
        model.onDestroy()
    }

    @Test
    fun `GIVEN new personal entry WHEN model created THEN draft has no transfer type yet`() {
        // Act
        val model = createModel(BankWithdrawEntry.NewPersonal)

        // Assert
        assertThat(model.draft.value.newRecipient).isEqualTo(NewRecipientDraft())
        model.onDestroy()
    }

    @Test
    fun `GIVEN see all entry WHEN recipient selected THEN draft keeps recipient`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.SeeAll)
        val recipient = bankAccount(id = "acc-3")

        // Act
        model.onRecipientSelected(recipient)

        // Assert
        assertThat(model.draft.value)
            .isEqualTo(BankWithdrawDraft(entry = BankWithdrawEntry.SeeAll, recipient = recipient))
        model.onDestroy()
    }

    @Test
    fun `GIVEN typed new recipient WHEN saved recipient selected THEN draft recipient set and order uses account id`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onAmountConfirmed(
            BankWithdrawAmountResult(
                amount = BigDecimal("500"),
                source = bankWithdrawSource(),
                destination = offrampDestination(),
                networkFee = BigDecimal.ZERO,
            ),
        )
        model.onDetailsFilled(formResult(BankWithdrawFormField.AccountNumber to "4830019271"))
        val suggested = bankAccount(id = "acc-5", accountNumber = "4830019271")

        // Act
        model.onSavedRecipientSelected(suggested)

        // Assert
        assertThat(model.draft.value.recipient).isEqualTo(suggested)
        assertThat(model.draft.value.toOrderRequest()).isEqualTo(
            BankOfframpOrderRequest(
                amountInCents = 50_000L,
                chainId = POLYGON_CHAIN_ID,
                tokenContractAddress = USDC_POLYGON,
                tokenDecimals = 6,
                rail = BankRail.ACH,
                recipient = BankOfframpRecipient.Saved(bankAccountId = "acc-5"),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN typed new recipient WHEN saved recipient selected THEN new recipient draft reset`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onDetailsFilled(formResult(BankWithdrawFormField.AccountNumber to "4830019271"))

        // Act
        model.onSavedRecipientSelected(bankAccount(id = "acc-5", accountNumber = "4830019271"))

        // Assert
        assertThat(model.draft.value.newRecipient).isEqualTo(NewRecipientDraft.forEntry(BankWithdrawEntry.NewPersonal))
    }

    @Test
    fun `GIVEN ach confirmed WHEN saved recipient on wire suggested THEN draft destination switches to wire`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onAmountConfirmed(achAmountResult())

        // Act
        model.onSavedRecipientSelected(bankAccount(id = "acc-5", rail = BankRail.WIRE))

        // Assert
        assertThat(model.draft.value.destination).isEqualTo(wireDestination())
        model.onDestroy()
    }

    @Test
    fun `GIVEN SPEI confirmed WHEN saved CLABE recipient suggested THEN recipient picked and SPEI kept`() {
        // Arrange
        val speiOptions = bankWithdrawOptions(
            destinations = listOf(offrampDestination(), offrampDestination(rail = BankRail.SPEI)),
        )
        val model = createModel(BankWithdrawEntry.NewPersonal, options = speiOptions)
        model.onAmountConfirmed(achAmountResult().copy(destination = offrampDestination(rail = BankRail.SPEI)))
        val suggested = bankAccount(id = "acc-5", accountNumber = "082520000821400017", rail = BankRail.SPEI)

        // Act
        model.onSavedRecipientSelected(suggested)

        // Assert
        assertThat(model.draft.value.recipient).isEqualTo(suggested)
        assertThat(model.draft.value.destination).isEqualTo(offrampDestination(rail = BankRail.SPEI))
        model.onDestroy()
    }

    @Test
    fun `GIVEN ach confirmed WHEN saved recipient on wire picked from all THEN draft destination switches to wire`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.SeeAll)
        model.onAmountConfirmed(achAmountResult())

        // Act
        model.onRecipientSelected(bankAccount(id = "acc-5", rail = BankRail.WIRE))

        // Assert
        assertThat(model.draft.value.destination).isEqualTo(wireDestination())
        model.onDestroy()
    }

    @Test
    fun `GIVEN draft WHEN amount confirmed THEN draft keeps amount source destination and network fee`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewBusiness)
        val source = bankWithdrawSource()
        val destination = offrampDestination()

        // Act
        model.onAmountConfirmed(
            BankWithdrawAmountResult(
                amount = BigDecimal("500"),
                source = source,
                destination = destination,
                networkFee = BigDecimal("0.03"),
            ),
        )

        // Assert
        assertThat(model.draft.value).isEqualTo(
            BankWithdrawDraft(
                entry = BankWithdrawEntry.NewBusiness,
                amount = BigDecimal("500"),
                source = source,
                destination = destination,
                networkFee = BigDecimal("0.03"),
            ),
        )
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideSpeiRecipientsModels")
    fun `GIVEN source account WHEN model created THEN CLABE recipients loaded only for the Money account`(
        model: SpeiRecipientsModel,
    ) {
        // Act
        val wizard = createModel(BankWithdrawEntry.NewPersonal, sourceAccount = model.sourceAccount)

        // Assert
        coVerify(exactly = 1) { getBankAccountsUseCase(userWalletId, model.expectedIncludeSpei) }
        wizard.onDestroy()
    }

    @Test
    fun `GIVEN amount confirmed WHEN network fee changed THEN draft keeps everything else and the new fee`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onAmountConfirmed(achAmountResult())

        // Act
        model.onNetworkFeeChanged(BigDecimal("0.05"))

        // Assert
        assertThat(model.draft.value).isEqualTo(
            BankWithdrawDraft(
                entry = BankWithdrawEntry.NewPersonal,
                amount = BigDecimal("500"),
                source = bankWithdrawSource(),
                destination = offrampDestination(),
                networkFee = BigDecimal("0.05"),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN new personal entry WHEN transfer type selected THEN draft keeps third party flag`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)

        // Act
        model.onTransferTypeSelected(isThirdParty = true)

        // Assert
        assertThat(model.draft.value.newRecipient).isEqualTo(NewRecipientDraft(isThirdParty = true))
        model.onDestroy()
    }

    @Test
    fun `GIVEN new personal entry WHEN account type selected THEN draft keeps account type`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)

        // Act
        model.onAccountTypeSelected(BankAccountType.SAVINGS)

        // Assert
        assertThat(model.draft.value.newRecipient).isEqualTo(NewRecipientDraft(accountType = BankAccountType.SAVINGS))
        model.onDestroy()
    }

    @Test
    fun `GIVEN transfer type selected WHEN account type selected THEN draft keeps both answers`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onTransferTypeSelected(isThirdParty = true)

        // Act
        model.onAccountTypeSelected(BankAccountType.SAVINGS)

        // Assert
        assertThat(model.draft.value.newRecipient)
            .isEqualTo(NewRecipientDraft(isThirdParty = true, accountType = BankAccountType.SAVINGS))
        model.onDestroy()
    }

    @Test
    fun `GIVEN filled recipient details WHEN bank details filled THEN draft merges both forms`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onDetailsFilled(formResult(BankWithdrawFormField.AccountNumber to "4830019271"))

        // Act
        model.onDetailsFilled(formResult(BankWithdrawFormField.BankName to "Test Bank"))

        // Assert
        assertThat(model.draft.value.newRecipient.fields).containsExactly(
            BankWithdrawFormField.AccountNumber, "4830019271",
            BankWithdrawFormField.BankName, "Test Bank",
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN two form steps WHEN details filled THEN draft merges codes and names`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onDetailsFilled(
            BankWithdrawFormResult(
                values = mapOf(
                    BankWithdrawFormField.Country to "US",
                    BankWithdrawFormField.Region to "CA",
                ),
                displayNames = mapOf(
                    BankWithdrawFormField.Country to "United States",
                    BankWithdrawFormField.Region to "California",
                ),
            ),
        )

        // Act
        model.onDetailsFilled(
            BankWithdrawFormResult(
                values = mapOf(BankWithdrawFormField.BankRegion to "NY"),
                displayNames = mapOf(BankWithdrawFormField.BankRegion to "New York"),
            ),
        )

        // Assert
        assertThat(model.draft.value.newRecipient).isEqualTo(
            NewRecipientDraft(
                fields = mapOf(
                    BankWithdrawFormField.Country to "US",
                    BankWithdrawFormField.Region to "CA",
                    BankWithdrawFormField.BankRegion to "NY",
                ),
                displayNames = mapOf(
                    BankWithdrawFormField.Country to "United States",
                    BankWithdrawFormField.Region to "California",
                    BankWithdrawFormField.BankRegion to "New York",
                ),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN named field WHEN the same step reports it typed THEN the stale name is dropped`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onDetailsFilled(
            BankWithdrawFormResult(
                values = mapOf(BankWithdrawFormField.Region to "CA"),
                displayNames = mapOf(BankWithdrawFormField.Region to "California"),
            ),
        )

        // Act
        model.onDetailsFilled(formResult(BankWithdrawFormField.Region to "Bavaria"))

        // Assert
        assertThat(model.draft.value.newRecipient).isEqualTo(
            NewRecipientDraft(
                fields = mapOf(BankWithdrawFormField.Region to "Bavaria"),
                displayNames = mapOf(BankWithdrawFormField.Region to ""),
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN draft WHEN order created THEN draft keeps order`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        val order = BankOfframpOrderResult(orderId = "order-1", bankAccountId = "acc-9")

        // Act
        model.onOrderCreated(order)

        // Assert
        assertThat(model.draft.value.order).isEqualTo(order)
        model.onDestroy()
    }

    @Test
    fun `GIVEN draft WHEN transfer sent THEN draft keeps transfer`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        val transfer = bankOfframpTransfer()

        // Act
        model.onTransferSent(transfer)

        // Assert
        assertThat(model.draft.value.transfer).isEqualTo(transfer)
        model.onDestroy()
    }

    @Test
    fun `GIVEN amount confirmed WHEN destination changed THEN draft keeps amount source and the new destination`() {
        // Arrange
        val model = createModel(BankWithdrawEntry.NewPersonal)
        model.onAmountConfirmed(achAmountResult())
        val repriced = offrampDestination(fee = BigDecimal("1.50"), minDays = 2, maxDays = 4)

        // Act
        model.onDestinationChanged(repriced)

        // Assert
        assertThat(model.draft.value).isEqualTo(
            BankWithdrawDraft(
                entry = BankWithdrawEntry.NewPersonal,
                amount = BigDecimal("500"),
                source = bankWithdrawSource(),
                destination = repriced,
            ),
        )
        model.onDestroy()
    }

    @Test
    fun `GIVEN new personal entry WHEN model created THEN countries and us regions prefetched`() {
        // Act
        val model = createModel(BankWithdrawEntry.NewPersonal)

        // Assert
        coVerify(exactly = 1) { getTangemPayCountriesUseCase() }
        coVerify(exactly = 1) { getTangemPayRegionsUseCase(BankWithdrawFormFields.US_COUNTRY_CODE) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN new business entry WHEN model created THEN countries and us regions prefetched`() {
        // Act
        val model = createModel(BankWithdrawEntry.NewBusiness)

        // Assert
        coVerify(exactly = 1) { getTangemPayCountriesUseCase() }
        coVerify(exactly = 1) { getTangemPayRegionsUseCase(BankWithdrawFormFields.US_COUNTRY_CODE) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN saved entry WHEN model created THEN nothing prefetched`() {
        // Arrange
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns listOf(bankAccount(id = "acc-2")).right()

        // Act
        val model = createModel(BankWithdrawEntry.Saved("acc-2"))

        // Assert
        coVerify(exactly = 0) { getTangemPayCountriesUseCase() }
        coVerify(exactly = 0) { getTangemPayRegionsUseCase(any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN chosen rail WHEN order signed THEN SendSuccessScreenShowed is sent with that rail`(
        testModel: SuccessModel,
    ) {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal)
        testModel.rail?.let { rail ->
            model.onAmountConfirmed(
                BankWithdrawAmountResult(
                    amount = BigDecimal("500"),
                    source = bankWithdrawSource(),
                    destination = offrampDestination(rail = rail),
                    networkFee = BigDecimal.ZERO,
                ),
            )
        }

        // Act
        model.onOrderSigned()

        // Assert
        verify(exactly = 1) {
            analytics.send(TangemPayAnalyticsEvents.Offramp.SendSuccessScreenShowed(rail = testModel.rail))
        }
        model.onDestroy()
    }

    private fun provideTestModels() = listOf(
        SuccessModel(rail = BankRail.ACH),
        SuccessModel(rail = BankRail.WIRE),
        SuccessModel(rail = null),
    )

    internal data class SuccessModel(val rail: BankRail?)

    /** A step that reports typed values: every field carries a code and a blank name, as the form model does. */
    private fun formResult(vararg values: Pair<BankWithdrawFormField, String>): BankWithdrawFormResult =
        BankWithdrawFormResult(
            values = values.toMap(),
            displayNames = values.associate { (field, _) -> field to "" },
        )

    private fun achAmountResult() = BankWithdrawAmountResult(
        amount = BigDecimal("500"),
        source = bankWithdrawSource(),
        destination = offrampDestination(),
        networkFee = BigDecimal.ZERO,
    )

    private fun wireDestination() =
        offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00"), minDays = 0, maxDays = 0)

    private fun provideSpeiRecipientsModels() = listOf(
        SpeiRecipientsModel(
            sourceAccount = BankWithdrawSourceAccount.Money(
                userWalletId,
                productInstanceId = "instance-1",
                currency = MoneyAccountCurrency.USD,
            ),
            expectedIncludeSpei = true,
        ),
        SpeiRecipientsModel(sourceAccount = BankWithdrawSourceAccount.Payment(userWalletId), expectedIncludeSpei = false),
    )

    data class SpeiRecipientsModel(val sourceAccount: BankWithdrawSourceAccount, val expectedIncludeSpei: Boolean)

    @Test
    fun `GIVEN money account SPEI send WHEN order signed THEN send succesfull carries the SPEI method`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)
        model.onAmountConfirmed(speiAmount(BigDecimal("500")))

        // Act
        model.onOrderSigned()

        // Assert
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.SendSucceeded(
                    method = MoneyAccountAnalyticsEvents.SendMethod.BANK_TRANSFER_SPEI,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN money account saved entry WHEN its recipient loads THEN recipient selected sent with its rail`() {
        // Arrange
        coEvery { getBankAccountsUseCase(userWalletId, any()) } returns
            listOf(bankAccount(id = "acc-1", rail = BankRail.WIRE)).right()

        // Act
        val model = createModel(entry = BankWithdrawEntry.Saved("acc-1"), sourceAccount = MONEY_ACCOUNT)

        // Assert
        verify(exactly = 1) {
            analytics.send(MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = BankRail.WIRE))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN money account form WHEN a suggested recipient is picked THEN recipient selected sent with its rail`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)

        // Act
        model.onSavedRecipientSelected(bankAccount(id = "acc-2", rail = BankRail.ACH))

        // Assert
        verify(exactly = 1) {
            analytics.send(MoneyAccountAnalyticsEvents.OfframpRecipientSelected(rail = BankRail.ACH))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN recipient form opened twice WHEN reported THEN form opened sent once with the rail and type`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)
        model.onAmountConfirmed(speiAmount(BigDecimal("500")))

        // Act
        model.onRecipientFormOpened()
        model.onRecipientFormOpened()

        // Assert
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.OfframpRecipientFormOpened(
                    rail = BankRail.SPEI,
                    recipientType = MoneyAccountAnalyticsEvents.RecipientType.OWN,
                ),
            )
        }
        verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.OfframpRecipientFormOpened>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no rail picked yet WHEN recipient form reported THEN nothing sent until a rail exists`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)
        model.onRecipientFormOpened()

        // Act
        model.onAmountConfirmed(speiAmount(BigDecimal("500")))
        model.onRecipientFormOpened()

        // Assert
        verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.OfframpRecipientFormOpened>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN quotes for one amount and then another WHEN shown THEN quote shown sent once per amount`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)
        model.onAmountConfirmed(speiAmount(BigDecimal("500")))

        // Act
        model.onQuoteShown(bankOfframpQuote(quoteId = "quote-1", sourceAmount = BigDecimal("500.00")))
        model.onQuoteShown(bankOfframpQuote(quoteId = "quote-2", sourceAmount = BigDecimal("500")))
        model.onAmountConfirmed(speiAmount(BigDecimal("60")))
        model.onQuoteShown(bankOfframpQuote(quoteId = "quote-3", sourceAmount = BigDecimal("60.00")))
        model.onAmountConfirmed(speiAmount(BigDecimal("500")))
        model.onQuoteShown(bankOfframpQuote(quoteId = "quote-4", sourceAmount = BigDecimal("500.00")))

        // Assert
        verifyOrder {
            analytics.send(quoteShown(band = MoneyAccountAnalyticsEvents.AmountBand.FROM_100_TO_1K))
            analytics.send(quoteShown(band = MoneyAccountAnalyticsEvents.AmountBand.FROM_10_TO_100))
        }
        verify(exactly = 2) { analytics.send(ofType<MoneyAccountAnalyticsEvents.OfframpQuoteShown>()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN new recipient accepted twice and another once WHEN reported THEN recipient saved sent per recipient`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)
        val recipient = bankAccount(id = "acc-1").details
        val other = bankAccount(id = "acc-2", accountNumber = "1111111111").details

        // Act
        model.newRecipientListener.onSaved(recipient)
        model.newRecipientListener.onSaved(recipient)
        model.newRecipientListener.onSaved(other)

        // Assert
        verify(exactly = 2) {
            analytics.send(
                MoneyAccountAnalyticsEvents.OfframpRecipientSaved(
                    rail = BankRail.ACH,
                    recipientType = MoneyAccountAnalyticsEvents.RecipientType.OWN,
                ),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN new recipient refused twice WHEN reported THEN recipient save failed sent each time`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)
        val recipient = bankAccount().details.copy(rail = BankRail.SPEI)

        // Act
        model.newRecipientListener.onRejected(recipient = recipient, errorCode = INVALID_RECIPIENT_ERROR_CODE)
        model.newRecipientListener.onRejected(recipient = recipient, errorCode = INVALID_RECIPIENT_ERROR_CODE)

        // Assert
        verify(exactly = 2) {
            analytics.send(
                MoneyAccountAnalyticsEvents.OfframpRecipientSaveFailed(
                    rail = BankRail.SPEI,
                    errorCode = INVALID_RECIPIENT_ERROR_CODE,
                ),
            )
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideSendAttemptModels")
    fun `GIVEN money account WHEN send attempts reported THEN transfer confirmed once per order and send per attempt`(
        testModel: SendAttemptModel,
    ) {
        // Arrange
        val sentEvents = mutableListOf<AnalyticsEvent>()
        every { analytics.send(capture(sentEvents)) } returns Unit
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = MONEY_ACCOUNT)

        // Act
        testModel.attempts.forEach(model::onSendAttempted)

        // Assert
        assertThat(sentEvents).containsExactlyElementsIn(testModel.expectedEvents).inOrder()
        model.onDestroy()
    }

    private fun provideSendAttemptModels(): List<SendAttemptModel> {
        val draft = savedRecipientDraft()
        val repricedDraft = draft.copy(amount = BigDecimal("600"))
        return listOf(
            SendAttemptModel(
                name = "same order sent again",
                attempts = listOf(draft, draft),
                expectedEvents = listOf(TRANSFER_CONFIRMED_ACH, SEND_CONFIRMED_ACH, SEND_CONFIRMED_ACH),
            ),
            SendAttemptModel(
                name = "network fee changed, same order",
                attempts = listOf(draft, draft.copy(networkFee = BigDecimal("0.07"))),
                expectedEvents = listOf(TRANSFER_CONFIRMED_ACH, SEND_CONFIRMED_ACH, SEND_CONFIRMED_ACH),
            ),
            SendAttemptModel(
                name = "amount changed, new order",
                attempts = listOf(draft, repricedDraft),
                expectedEvents = listOf(
                    TRANSFER_CONFIRMED_ACH,
                    SEND_CONFIRMED_ACH,
                    TRANSFER_CONFIRMED_ACH,
                    SEND_CONFIRMED_ACH,
                ),
            ),
            SendAttemptModel(
                name = "amount changed and changed back",
                attempts = listOf(draft, repricedDraft, draft),
                expectedEvents = listOf(
                    TRANSFER_CONFIRMED_ACH,
                    SEND_CONFIRMED_ACH,
                    TRANSFER_CONFIRMED_ACH,
                    SEND_CONFIRMED_ACH,
                    SEND_CONFIRMED_ACH,
                ),
            ),
        )
    }

    data class SendAttemptModel(
        val name: String,
        val attempts: List<BankWithdrawDraft>,
        val expectedEvents: List<AnalyticsEvent>,
    ) {
        override fun toString(): String = name
    }

    @Test
    fun `GIVEN EUR account WHEN SEPA order sent twice THEN transfer confirmed once with SEPA`() {
        // Arrange
        val sentEvents = mutableListOf<AnalyticsEvent>()
        every { analytics.send(capture(sentEvents)) } returns Unit
        val model = createModel(entry = BankWithdrawEntry.NewPersonal, sourceAccount = EUR_ACCOUNT)
        val draft = savedRecipientDraft().copy(destination = offrampDestination(rail = BankRail.SEPA))
        val sendConfirmed = MoneyAccountAnalyticsEvents.SendConfirmed(
            amountBand = MoneyAccountAnalyticsEvents.AmountBand.FROM_100_TO_1K,
            method = MoneyAccountAnalyticsEvents.SendMethod.BANK_TRANSFER_SEPA,
        )

        // Act
        model.onSendAttempted(draft)
        model.onSendAttempted(draft.copy(networkFee = BigDecimal("0.07")))

        // Assert
        assertThat(sentEvents).containsExactly(
            MoneyAccountAnalyticsEvents.OfframpRecipientTransferConfirmed(rail = BankRail.SEPA),
            sendConfirmed,
            sendConfirmed,
        ).inOrder()
        model.onDestroy()
    }

    @Test
    fun `GIVEN payment account WHEN quote, recipient and send results reported THEN no money account event sent`() {
        // Arrange
        val model = createModel(entry = BankWithdrawEntry.NewPersonal)
        model.onAmountConfirmed(speiAmount(BigDecimal("500")))

        // Act
        model.onQuoteShown(bankOfframpQuote())
        model.newRecipientListener.onSaved(bankAccount().details)
        model.newRecipientListener.onRejected(recipient = bankAccount().details, errorCode = null)
        model.onSendAttempted(savedRecipientDraft())

        // Assert
        verify(exactly = 0) { analytics.send(ofType<MoneyAccountAnalyticsEvents>()) }
        model.onDestroy()
    }

    private fun speiAmount(amount: BigDecimal) = BankWithdrawAmountResult(
        amount = amount,
        source = bankWithdrawSource(),
        destination = speiDestination(),
        networkFee = BigDecimal.ZERO,
    )

    private fun quoteShown(band: MoneyAccountAnalyticsEvents.AmountBand) =
        MoneyAccountAnalyticsEvents.OfframpQuoteShown(rail = BankRail.SPEI, amountBand = band)

    private fun provideStepCounterModels(): List<StepCounterModel> {
        val sepa = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR")
        return listOf(
            StepCounterModel(
                sourceAccount = BankWithdrawSourceAccount.Money(
                    userWalletId = userWalletId,
                    productInstanceId = "instance-eur",
                    currency = MoneyAccountCurrency.EUR,
                ),
                options = bankWithdrawOptions(destinations = listOf(sepa), currency = Currency.getInstance("EUR")),
                expectedDestination = sepa,
                expectedCounter = BankWithdrawFlow.StepCounter(current = 1, total = 2),
            ),
            StepCounterModel(
                sourceAccount = MONEY_ACCOUNT,
                options = bankWithdrawOptions(),
                expectedDestination = null,
                expectedCounter = BankWithdrawFlow.StepCounter(current = 1, total = 5),
            ),
        )
    }

    internal data class StepCounterModel(
        val sourceAccount: BankWithdrawSourceAccount,
        val options: BankWithdrawOptions,
        val expectedDestination: OfframpDestination?,
        val expectedCounter: BankWithdrawFlow.StepCounter,
    )

    private fun createModel(
        entry: BankWithdrawEntry,
        sourceAccount: BankWithdrawSourceAccount = BankWithdrawSourceAccount.Payment(userWalletId),
        options: BankWithdrawOptions = bankWithdrawOptions(),
    ): TangemPayBankWithdrawModel = TangemPayBankWithdrawModel(
        paramsContainer = MutableParamsContainer(
            TangemPayBankWithdrawComponent.Params(
                sourceAccount = sourceAccount,
                entry = entry,
                options = MutableStateFlow(options),
                onCloseFlow = {},
                onWithdrawSent = onWithdrawSent,
            ),
        ),
        dispatchers = dispatchers,
        getBankAccountsUseCase = getBankAccountsUseCase,
        getTangemPayCountriesUseCase = getTangemPayCountriesUseCase,
        getTangemPayRegionsUseCase = getTangemPayRegionsUseCase,
        withdrawAnalyticsFactory = withdrawAnalyticsFactory(),
        moonpayWithdrawOrders = moonpayWithdrawOrders,
    )

    private fun createResumedModel(): TangemPayBankWithdrawModel = createModel(
        entry = RESUMED_ENTRY,
        sourceAccount = EUR_ACCOUNT,
        options = bankWithdrawOptions(destinations = listOf(SEPA), currency = Currency.getInstance("EUR")),
    )

    private fun provideResumeOutcomeModels(): List<ResumeOutcomeModel> {
        val recipient = bankAccount(id = "acc-2", rail = BankRail.SEPA)
        return listOf(
            ResumeOutcomeModel(kept = keptDraft(), accounts = listOf(recipient), expected = ResumeState.READY),
            ResumeOutcomeModel(
                kept = keptDraft(amount = BigDecimal("2325.00")),
                accounts = listOf(recipient),
                expected = ResumeState.FAILED,
            ),
            ResumeOutcomeModel(
                kept = keptDraft(),
                accounts = listOf(bankAccount(id = "acc-3", rail = BankRail.SEPA)),
                expected = ResumeState.FAILED,
            ),
            ResumeOutcomeModel(kept = null, accounts = listOf(recipient), expected = ResumeState.FAILED),
        )
    }

    internal data class ResumeOutcomeModel(
        val kept: MoonpayWithdrawDraft?,
        val accounts: List<BankAccount>,
        val expected: ResumeState,
    )

    private fun keptDraft(amount: BigDecimal = BigDecimal("500.00")) = MoonpayWithdrawDraft(
        orderId = RESUMED_ORDER_ID,
        productInstanceId = "instance-eur",
        amount = amount,
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.01"),
        currency = "EUR",
        recipientName = "Anna Schmidt",
        accountNumberTail = "3000",
        createdAtMillis = 0L,
        transferReportKey = "report-key",
    )

    private companion object {
        const val RESUMED_ORDER_ID = "order-1"
        val RESUMED_ENTRY = BankWithdrawEntry.Saved(bankAccountId = "acc-2", resumedOrderId = RESUMED_ORDER_ID)
        val REJECTED_ENTRY = BankWithdrawEntry.RejectedRecipient(orderId = RESUMED_ORDER_ID)
        val TYPED_SEPA_RECIPIENT = BankAccountDetails(
            currency = "EUR",
            rail = BankRail.SEPA,
            isThirdParty = false,
            beneficiary = Beneficiary.Individual(firstName = "Anna", lastName = "Schmidt"),
            beneficiaryAddress = PostalAddress(
                line1 = "Unter den Linden 1",
                line2 = null,
                city = "Berlin",
                region = "Berlin",
                postalCode = "10117",
                countryCode = "DE",
            ),
            bankName = "Commerzbank",
            bankAddress = null,
            accountNumber = "DE89370400440532013000",
            routingNumber = null,
            accountType = null,
        )
        val SEPA = offrampDestination(rail = BankRail.SEPA, feeCurrency = "EUR")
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
        const val INVALID_RECIPIENT_ERROR_CODE = 104_130_100
        val TRANSFER_CONFIRMED_ACH = MoneyAccountAnalyticsEvents.OfframpRecipientTransferConfirmed(rail = BankRail.ACH)
        val SEND_CONFIRMED_ACH = MoneyAccountAnalyticsEvents.SendConfirmed(
            amountBand = MoneyAccountAnalyticsEvents.AmountBand.FROM_100_TO_1K,
            method = MoneyAccountAnalyticsEvents.SendMethod.BANK_TRANSFER_ACH,
        )
    }
}