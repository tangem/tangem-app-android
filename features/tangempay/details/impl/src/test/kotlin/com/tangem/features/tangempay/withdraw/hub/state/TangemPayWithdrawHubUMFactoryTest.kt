package com.tangem.features.tangempay.withdraw.hub.state

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.account.CryptoPortfolioIconConverter
import com.tangem.common.ui.account.toUM
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.recents.RecentTokenTransfer
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import com.tangem.features.tangempay.withdraw.bank.bankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.offrampDestination
import com.tangem.features.tangempay.withdraw.bank.speiDestination
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.features.tangempay.withdraw.hub.model.OptionsState
import com.tangem.features.tangempay.withdraw.hub.model.RecentsState
import com.tangem.features.tangempay.withdraw.hub.model.TokenRecentsState
import com.tangem.features.tangempay.withdraw.hub.model.WithdrawHubState
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.BankSectionUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.RecentRecipientUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.RecentsUM
import com.tangem.features.tangempay.withdraw.hub.state.TangemPayWithdrawHubUM.TokenRecentsUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayWithdrawHubUMFactoryTest {

    private val onBackClick: () -> Unit = mockk(relaxed = true)
    private val onWithinPortfolioClick: () -> Unit = mockk(relaxed = true)
    private val onToPersonalAccountClick: () -> Unit = mockk(relaxed = true)
    private val onToBusinessAccountClick: () -> Unit = mockk(relaxed = true)
    private val onRecentRecipientClick: (String) -> Unit = mockk(relaxed = true)
    private val onSeeAllClick: () -> Unit = mockk(relaxed = true)
    private val onRetryRecentsClick: () -> Unit = mockk(relaxed = true)
    private val onRecentTokenClick: (String) -> Unit = mockk(relaxed = true)
    private val onUnavailableBankClick: () -> Unit = mockk(relaxed = true)

    private val callbacks = TangemPayWithdrawHubUMFactory.Callbacks(
        onBackClick = onBackClick,
        onWithinPortfolioClick = onWithinPortfolioClick,
        onToPersonalAccountClick = onToPersonalAccountClick,
        onToBusinessAccountClick = onToBusinessAccountClick,
        onRecentRecipientClick = onRecentRecipientClick,
        onSeeAllClick = onSeeAllClick,
        onRetryRecentsClick = onRetryRecentsClick,
        onRecentTokenClick = onRecentTokenClick,
        onUnavailableBankClick = onUnavailableBankClick,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            onBackClick,
            onWithinPortfolioClick,
            onToPersonalAccountClick,
            onToBusinessAccountClick,
            onRecentRecipientClick,
            onSeeAllClick,
            onRetryRecentsClick,
            onRecentTokenClick,
        )
    }

    @Test
    fun `GIVEN factory WHEN create THEN within portfolio card has its title`() {
        // Act
        val actual = create()

        // Assert
        assertThat(actual.swapSection?.withinPortfolio?.title)
            .isEqualTo(resourceReference(R.string.tangempay_withdraw_hub_within_portfolio))
    }

    @Test
    fun `GIVEN factory WHEN create THEN bank cards titled and recents loading`() {
        // Act
        val actual = create()

        // Assert
        assertThat((actual.bankSection as BankSectionUM.Content).toPersonalAccount.title)
            .isEqualTo(resourceReference(R.string.tangempay_withdraw_hub_to_personal_account))
        assertThat((actual.bankSection as BankSectionUM.Content).toBusinessAccount?.title)
            .isEqualTo(resourceReference(R.string.tangempay_withdraw_hub_to_business_account))
        assertThat((actual.bankSection as BankSectionUM.Content).recents).isEqualTo(RecentsUM.Loading)
    }

    @Test
    fun `GIVEN created state WHEN within portfolio clicked THEN callback invoked`() {
        // Arrange
        val state = create()

        // Act
        checkNotNull(state.swapSection).withinPortfolio.onClick()

        // Assert
        verify(exactly = 1) { onWithinPortfolioClick() }
    }

    @Test
    fun `GIVEN created state WHEN back clicked THEN callback invoked`() {
        // Arrange
        val state = create()

        // Act
        state.onBackClick()

        // Assert
        verify(exactly = 1) { onBackClick() }
    }

    @Test
    fun `GIVEN created state WHEN to personal account clicked THEN callback invoked`() {
        // Arrange
        val state = create()

        // Act
        (state.bankSection as BankSectionUM.Content).toPersonalAccount.onClick()

        // Assert
        verify(exactly = 1) { onToPersonalAccountClick() }
    }

    @ParameterizedTest
    @MethodSource("provideBusinessCardModels")
    fun `GIVEN offered rails WHEN create THEN the business card shows only when a US rail is offered`(
        model: BusinessCardModel,
    ) {
        // Act
        val actual = create(options = model.options).bankSection as BankSectionUM.Content

        // Assert
        assertThat(actual.toBusinessAccount != null).isEqualTo(model.isShown)
    }

    private fun provideBusinessCardModels() = listOf(
        BusinessCardModel(options = OptionsState.Ready(bankWithdrawOptions()), isShown = true),
        BusinessCardModel(
            options = OptionsState.Ready(
                bankWithdrawOptions(destinations = listOf(offrampDestination(), speiDestination())),
            ),
            isShown = true,
        ),
        BusinessCardModel(
            options = OptionsState.Ready(bankWithdrawOptions(destinations = listOf(speiDestination()))),
            isShown = false,
        ),
        BusinessCardModel(options = OptionsState.Unavailable, isShown = true),
    )

    data class BusinessCardModel(val options: OptionsState, val isShown: Boolean)

    @Test
    fun `GIVEN created state WHEN to business account clicked THEN callback invoked`() {
        // Arrange
        val state = create()

        // Act
        requireNotNull((state.bankSection as BankSectionUM.Content).toBusinessAccount).onClick()

        // Assert
        verify(exactly = 1) { onToBusinessAccountClick() }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN beneficiary WHEN createRecents THEN short name and initial`(model: NameModel) {
        // Arrange
        val account = bankAccount(id = "acc-1", beneficiary = model.beneficiary, accountNumber = "1234567890")

        // Act
        val actual = createRecents(accounts = listOf(account)) as RecentsUM.Content

        // Assert
        assertThat(actual.recipients.single()).isEqualTo(
            RecentRecipientUM(
                id = "acc-1",
                initial = model.expectedInitial,
                name = model.expectedName,
                accountNumber = "1234567890",
            ),
        )
    }

    @Test
    fun `GIVEN no saved accounts WHEN createRecents THEN empty`() {
        // Act
        val actual = createRecents(accounts = emptyList())

        // Assert
        assertThat(actual).isEqualTo(RecentsUM.Empty)
    }

    @Test
    fun `GIVEN every saved account shown WHEN createRecents THEN no see all`() {
        // Act
        val actual = createRecents(accounts = listOf(bankAccount()), hasMoreAccounts = false) as RecentsUM.Content

        // Assert
        assertThat(actual.onSeeAllClick).isNull()
    }

    @Test
    fun `GIVEN accounts WHEN createRecents THEN order preserved`() {
        // Arrange
        val accounts = listOf(
            bankAccount(id = "acc-2", beneficiary = Beneficiary.Business(name = "Raxanax")),
            bankAccount(id = "acc-1"),
        )

        // Act
        val actual = createRecents(accounts = accounts) as RecentsUM.Content

        // Assert
        assertThat(actual.recipients.map { it.id }).containsExactly("acc-2", "acc-1").inOrder()
    }

    @Test
    fun `GIVEN content WHEN recipient clicked THEN callback receives account id`() {
        // Arrange
        val content = createRecents(accounts = listOf(bankAccount(id = "acc-7"))) as RecentsUM.Content

        // Act
        content.onRecipientClick("acc-7")

        // Assert
        verify(exactly = 1) { onRecentRecipientClick("acc-7") }
    }

    @Test
    fun `GIVEN more saved accounts than shown WHEN see all clicked THEN callback invoked`() {
        // Arrange
        val content = createRecents(accounts = listOf(bankAccount()), hasMoreAccounts = true) as RecentsUM.Content

        // Act
        requireNotNull(content.onSeeAllClick).invoke()

        // Assert
        verify(exactly = 1) { onSeeAllClick() }
    }

    @Test
    fun `GIVEN error state WHEN retry clicked THEN callback invoked`() {
        // Arrange
        val error = createRecents(recents = RecentsState.Failed) as RecentsUM.Error

        // Act
        error.onRetryClick()

        // Assert
        verify(exactly = 1) { onRetryRecentsClick() }
    }

    @ParameterizedTest
    @MethodSource("provideBankSectionModels")
    fun `GIVEN options loading or not offered WHEN create THEN bank section loading or absent`(
        model: BankSectionModel,
    ) {
        // Act
        val actual = create(options = model.options, sourceAccount = model.sourceAccount)

        // Assert
        assertThat(actual.bankSection).isEqualTo(model.expectedBankSection)
    }

    @Test
    fun `GIVEN options ready WHEN create THEN bank section available`() {
        // Act
        val actual = create().bankSection as BankSectionUM.Content

        // Assert
        assertThat(actual.isAvailable).isTrue()
    }

    @Test
    fun `GIVEN saved SEPA account WHEN create THEN its recent shows the masked IBAN`() {
        // Arrange
        val account = bankAccount(id = "acc-1", accountNumber = "DE89370400440532013000", rail = BankRail.SEPA)
        val recents = RecentsState.Loaded(accounts = listOf(account), hasMoreAccounts = false)

        // Act
        val actual = create(options = OptionsState.Unavailable, recents = recents).bankSection as BankSectionUM.Content

        // Assert
        assertThat((actual.recents as RecentsUM.Content).recipients.single().accountNumber).isEqualTo("DE89 … 3000")
    }

    @Test
    fun `GIVEN options unavailable WHEN create THEN bank section unavailable and keeps its recents`() {
        // Arrange
        val recents = RecentsState.Loaded(accounts = listOf(bankAccount(id = "acc-1")), hasMoreAccounts = false)

        // Act
        val actual = create(options = OptionsState.Unavailable, recents = recents).bankSection as BankSectionUM.Content

        // Assert
        assertThat(actual.isAvailable).isFalse()
        assertThat((actual.recents as RecentsUM.Content).recipients.map { it.id }).containsExactly("acc-1")
    }

    @Test
    fun `GIVEN EUR account WHEN create THEN swap section shown without bank subtitle`() {
        // Act
        val actual = create(
            tokenRecents = TokenRecentsState.Loaded(transfers = emptyList()),
            sourceAccount = EUR_ACCOUNT,
        )

        // Assert
        val swapSection = checkNotNull(actual.swapSection)
        assertThat(Triple(swapSection.subtitle, swapSection.recents, actual.bankSectionSubtitle))
            .isEqualTo(Triple(null, TokenRecentsUM.Empty, null))
    }

    @Test
    fun `GIVEN token recents loading WHEN create THEN swap recents loading`() {
        // Act
        val actual = create()

        // Assert
        assertThat(actual.swapSection?.recents).isEqualTo(TokenRecentsUM.Loading)
    }

    @Test
    fun `GIVEN no token recents WHEN create THEN swap recents empty`() {
        // Act
        val actual = create(tokenRecents = TokenRecentsState.Loaded(transfers = emptyList()))

        // Assert
        assertThat(actual.swapSection?.recents).isEqualTo(TokenRecentsUM.Empty)
    }

    @Test
    fun `GIVEN a recent transfer WHEN create THEN the tile carries the token and the account`() {
        // Arrange
        val currency = recentCurrency(name = "Polygon")
        val account = MockAccounts.createAccount(
            derivationIndex = 1,
            name = "Main account",
            userWalletId = MockAccounts.userWalletId,
            cryptoCurrencies = listOf(currency),
        )
        val state = TokenRecentsState.Loaded(
            transfers = listOf(RecentTokenTransfer(account = account, currency = currency)),
        )

        // Act
        val actual = create(tokenRecents = state).swapSection?.recents as TokenRecentsUM.Content

        // Assert
        assertThat(actual.tokens.single()).isEqualTo(
            TangemPayWithdrawHubUM.RecentTokenUM(
                id = currency.id.value,
                icon = CryptoCurrencyToIconStateConverter(shouldGrayscaleTestnet = false).convert(currency),
                name = "Polygon",
                accountName = account.accountName.toUM().value,
                accountIcon = CryptoPortfolioIconConverter.convert(account.icon),
            ),
        )
    }

    @ParameterizedTest
    @MethodSource("provideSourceModels")
    fun `GIVEN source account WHEN bank unavailable THEN title and both section subtitles follow the source`(
        model: SourceModel,
    ) {
        // Act
        val actual = create(options = OptionsState.Unavailable, sourceAccount = model.sourceAccount)

        // Assert
        assertThat(
            Triple(
                actual.title,
                checkNotNull(actual.swapSection).subtitle,
                (actual.bankSection as BankSectionUM.Content).unavailableSubtitle,
            ),
        ).isEqualTo(Triple(model.expectedTitle, model.expectedSwapSubtitle, model.expectedUnavailableSubtitle))
    }

    @ParameterizedTest
    @MethodSource("provideSourceModels")
    fun `GIVEN source account with nothing to withdraw WHEN create THEN bank section unavailable for its balance`(
        model: SourceModel,
    ) {
        // Act
        val actual = create(options = OptionsState.NothingToWithdraw, sourceAccount = model.sourceAccount)

        // Assert
        val bankSection = actual.bankSection as BankSectionUM.Content
        assertThat(bankSection.isAvailable to bankSection.unavailableSubtitle)
            .isEqualTo(false to resourceReference(R.string.common_insufficient_balance))
    }

    @ParameterizedTest
    @MethodSource("provideUnavailableClickModels")
    fun `GIVEN source account WHEN create THEN only the EUR bank section explains itself on tap`(
        model: UnavailableClickModel,
    ) {
        // Act
        val actual = create(options = model.options, sourceAccount = model.sourceAccount)

        // Assert
        assertThat((actual.bankSection as BankSectionUM.Content).onUnavailableClick).isEqualTo(model.expected)
    }

    private fun provideUnavailableClickModels() = listOf(
        UnavailableClickModel(
            name = "EUR account",
            sourceAccount = EUR_ACCOUNT,
            options = OptionsState.Unavailable,
            expected = onUnavailableBankClick,
        ),
        UnavailableClickModel(
            name = "USD money account",
            sourceAccount = BankWithdrawSourceAccount.Money(
                userWalletId = USER_WALLET_ID,
                productInstanceId = "instance-1",
                currency = MoneyAccountCurrency.USD,
            ),
            options = OptionsState.Unavailable,
            expected = null,
        ),
        UnavailableClickModel(
            name = "payment account",
            sourceAccount = BankWithdrawSourceAccount.Payment(USER_WALLET_ID),
            options = OptionsState.Unavailable,
            expected = null,
        ),
        UnavailableClickModel(
            name = "EUR account with nothing to withdraw",
            sourceAccount = EUR_ACCOUNT,
            options = OptionsState.NothingToWithdraw,
            expected = onUnavailableBankClick,
        ),
        UnavailableClickModel(
            name = "USD money account with nothing to withdraw",
            sourceAccount = BankWithdrawSourceAccount.Money(
                userWalletId = USER_WALLET_ID,
                productInstanceId = "instance-1",
                currency = MoneyAccountCurrency.USD,
            ),
            options = OptionsState.NothingToWithdraw,
            expected = null,
        ),
    )

    data class UnavailableClickModel(
        val name: String,
        val sourceAccount: BankWithdrawSourceAccount,
        val options: OptionsState,
        val expected: (() -> Unit)?,
    ) {
        override fun toString(): String = name
    }

    private fun create(
        options: OptionsState = OptionsState.Ready(bankWithdrawOptions()),
        recents: RecentsState = RecentsState.Loading,
        tokenRecents: TokenRecentsState = TokenRecentsState.Loading,
        sourceAccount: BankWithdrawSourceAccount = BankWithdrawSourceAccount.Payment(USER_WALLET_ID),
    ): TangemPayWithdrawHubUM = TangemPayWithdrawHubUMFactory(sourceAccount = sourceAccount, callbacks = callbacks)
        .create(WithdrawHubState(options = options, recents = recents, tokenRecents = tokenRecents))

    private fun createRecents(
        accounts: List<BankAccount> = emptyList(),
        hasMoreAccounts: Boolean = false,
        recents: RecentsState = RecentsState.Loaded(accounts = accounts, hasMoreAccounts = hasMoreAccounts),
    ): RecentsUM = (create(recents = recents).bankSection as BankSectionUM.Content).recents

    private fun recentCurrency(name: String): CryptoCurrency.Coin = CryptoCurrency.Coin(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId(rawId = "polygon-pos"),
            suffix = CryptoCurrency.ID.Suffix.RawID(rawId = "matic-network"),
        ),
        network = Network(
            id = Network.ID(value = "polygon-pos", derivationPath = Network.DerivationPath.None),
            name = "Polygon",
            currencySymbol = "POL",
            derivationPath = Network.DerivationPath.None,
            isTestnet = false,
            standardType = Network.StandardType.ERC20,
            hasFiatFeeRate = true,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        ),
        name = name,
        symbol = "POL",
        decimals = 18,
        iconUrl = null,
        isCustom = false,
    )

    data class SourceModel(
        val sourceAccount: BankWithdrawSourceAccount,
        val expectedTitle: TextReference,
        val expectedSwapSubtitle: TextReference?,
        val expectedUnavailableSubtitle: TextReference,
    )

    private fun provideSourceModels() = listOf(
        SourceModel(
            sourceAccount = BankWithdrawSourceAccount.Payment(USER_WALLET_ID),
            expectedTitle = resourceReference(R.string.tangempay_card_details_withdraw),
            expectedSwapSubtitle = resourceReference(R.string.tangempay_withdraw_hub_swap_section_subtitle),
            expectedUnavailableSubtitle = resourceReference(
                R.string.tangempay_withdraw_hub_bank_section_subtitle_unavailable,
            ),
        ),
        SourceModel(
            sourceAccount = BankWithdrawSourceAccount.Money(
                USER_WALLET_ID,
                productInstanceId = "instance-1",
                currency = MoneyAccountCurrency.USD,
            ),
            expectedTitle = resourceReference(R.string.common_send),
            expectedSwapSubtitle = null,
            expectedUnavailableSubtitle = resourceReference(R.string.money_account_send_bank_transfer_unavailable),
        ),
        SourceModel(
            sourceAccount = EUR_ACCOUNT,
            expectedTitle = resourceReference(R.string.common_send),
            expectedSwapSubtitle = null,
            expectedUnavailableSubtitle = resourceReference(R.string.money_account_send_bank_transfer_unavailable),
        ),
    )

    data class BankSectionModel(
        val options: OptionsState,
        val sourceAccount: BankWithdrawSourceAccount,
        val expectedBankSection: BankSectionUM?,
    )

    private fun provideBankSectionModels() = listOf(
        BankSectionModel(
            options = OptionsState.Loading,
            sourceAccount = BankWithdrawSourceAccount.Payment(USER_WALLET_ID),
            expectedBankSection = BankSectionUM.Loading,
        ),
        BankSectionModel(
            options = OptionsState.NotOffered,
            sourceAccount = BankWithdrawSourceAccount.Money(
                USER_WALLET_ID,
                productInstanceId = null,
                currency = MoneyAccountCurrency.USD,
            ),
            expectedBankSection = null,
        ),
    )

    data class NameModel(
        val beneficiary: Beneficiary,
        val expectedName: String,
        val expectedInitial: String,
    )

    private fun provideTestModels() = listOf(
        NameModel(
            beneficiary = Beneficiary.Individual(firstName = "Andrei", lastName = "Melnikov"),
            expectedName = "Andrei M.",
            expectedInitial = "A",
        ),
        NameModel(
            beneficiary = Beneficiary.Individual(firstName = "Johnny", lastName = ""),
            expectedName = "Johnny",
            expectedInitial = "J",
        ),
        NameModel(
            beneficiary = Beneficiary.Individual(firstName = "Pablo", lastName = " escobar"),
            expectedName = "Pablo E.",
            expectedInitial = "P",
        ),
        NameModel(
            beneficiary = Beneficiary.Business(name = "raxanax LLC"),
            expectedName = "raxanax LLC",
            expectedInitial = "R",
        ),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val EUR_ACCOUNT = BankWithdrawSourceAccount.Money(
            userWalletId = USER_WALLET_ID,
            productInstanceId = "instance-eur",
            currency = MoneyAccountCurrency.EUR,
        )
    }
}