package com.tangem.features.tangempay.withdraw.bank

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.account.MoneyAccountStatusValue
import com.tangem.domain.models.account.PaymentNetworkStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.AmountLimits
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankAccount
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOptions
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.domain.tangempay.model.bankofframp.OfframpSource
import com.tangem.domain.tangempay.model.bankofframp.OfframpToken
import com.tangem.features.tangempay.withdraw.bank.form.model.BankWithdrawFormField
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawOptions
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawSource
import com.tangem.features.tangempay.withdraw.hub.bankAccount
import com.tangem.test.mock.MockAccounts
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.toImmutableList
import org.joda.time.DateTime
import java.math.BigDecimal
import java.util.Currency

internal const val POLYGON_CHAIN_ID = 137L
internal const val BASE_CHAIN_ID = 8453L
internal const val BSC_CHAIN_ID = 56L
internal const val USDC_POLYGON = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
internal const val USDC_BASE = "0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913"
internal const val USDC_BSC = "0x8AC76a51cc950d9822D68b83fE1Ad97B32Cd580d"
internal const val EURC_BASE = "0x60a3E35Cc302bFA44Cb288Bc5a4F316Fdb1adb42"

/** A complete personal recipient's 14 form answers, shared by the new-recipient-draft tests that need one. */
internal val personalFormValues: Map<BankWithdrawFormField, String> = mapOf(
    BankWithdrawFormField.AccountNumber to "1234567890",
    BankWithdrawFormField.RoutingNumber to "021000021",
    BankWithdrawFormField.FirstName to "Saburo",
    BankWithdrawFormField.LastName to "Arasaka",
    BankWithdrawFormField.Country to "US",
    BankWithdrawFormField.Region to "CA",
    BankWithdrawFormField.City to "Night City",
    BankWithdrawFormField.AddressLine1 to "Megatower H10, 322F",
    BankWithdrawFormField.PostalCode to "90001",
    BankWithdrawFormField.BankName to "Arasaka Bank",
    BankWithdrawFormField.BankRegion to "CA",
    BankWithdrawFormField.BankCity to "Night City",
    BankWithdrawFormField.BankAddressLine1 to "Ebunike st., 32A",
    BankWithdrawFormField.BankPostalCode to "90002",
)

internal fun paymentToken(
    networkId: String = "polygon-pos",
    networkName: String = "Polygon",
    contractAddress: String = USDC_POLYGON,
    symbol: String = "USDC",
): CryptoCurrency.Token = MockAccounts.createPaymentAccountToken(
    rawId = "$symbol-$networkId".lowercase(),
    contractAddress = contractAddress,
    symbol = symbol,
    networkId = networkId,
    networkName = networkName,
)

internal fun currencyStatus(token: CryptoCurrency.Token, fiatBalance: BigDecimal?): CryptoCurrencyStatus {
    val value: CryptoCurrencyStatus.Value = mockk {
        every { fiatAmount } returns fiatBalance
    }
    return CryptoCurrencyStatus(currency = token, value = value)
}

internal fun availableNetwork(
    token: CryptoCurrency.Token = paymentToken(),
    chainId: Long = POLYGON_CHAIN_ID,
    fiatBalance: BigDecimal? = BigDecimal("2325.55"),
    extraStatuses: List<CryptoCurrencyStatus> = emptyList(),
): PaymentNetworkStatus.Available = PaymentNetworkStatus.Available(
    network = token.network,
    depositAddress = "0xdeposit",
    chainId = chainId,
    cryptoCurrencyStatuses = listOf(currencyStatus(token, fiatBalance)) + extraStatuses,
)

internal fun moneyAccountStatus(
    userWalletId: UserWalletId,
    value: MoneyAccountStatusValue = activeMoneyAccount(),
): AccountStatus.Money = AccountStatus.Money(
    account = Account.Money(userWalletId, MoneyAccountCurrency.USD),
    value = value,
)

internal fun activeMoneyAccount(
    token: CryptoCurrency.Token = paymentToken(),
    balance: MoneyAccountStatusValue.Balance? = moneyAccountBalance(),
    isBankOfframpAvailable: Boolean? = true,
): MoneyAccountStatusValue.Account.Active = MoneyAccountStatusValue.Account.Active(
    source = StatusSource.ACTUAL,
    cryptoCurrency = token,
    balance = balance,
    customerId = "cust_1",
    productInstanceId = "instance-1",
    isBankOfframpAvailable = isBankOfframpAvailable,
    error = null,
    isKycAdditionalInfoRequired = false,
)

internal fun moneyAccountBalance(
    cryptoAmount: BigDecimal = BigDecimal("2325.55"),
    fiatRate: BigDecimal? = BigDecimal.ONE,
    currencyCode: String = "USD",
): MoneyAccountStatusValue.Balance = MoneyAccountStatusValue.Balance(
    cryptoAmount = cryptoAmount,
    depositAddress = "0xaccount",
    currencyCode = currencyCode,
    fiatRate = fiatRate,
)

internal fun offrampSource(
    networkName: String = "Polygon",
    chainId: Long = POLYGON_CHAIN_ID,
    contractAddress: String = USDC_POLYGON,
): OfframpSource = OfframpSource(
    networkName = networkName,
    isTestnet = false,
    chainId = chainId,
    tokens = listOf(OfframpToken(symbol = "USDC", contractAddress = contractAddress)),
)

internal fun offrampDestination(
    rail: BankRail = BankRail.ACH,
    fee: BigDecimal = BigDecimal("1.00"),
    feeName: String? = null,
    calculationType: FeeCalculationType = FeeCalculationType.FIXED,
    feeCurrency: String = "USD",
    minDays: Int = 1,
    maxDays: Int = 3,
    fixedFeeAmount: BigDecimal? = null,
    amountLimits: AmountLimits? = null,
): OfframpDestination = OfframpDestination(
    rail = rail,
    currency = "USD",
    fee = OfframpFee(
        name = feeName,
        calculationType = calculationType,
        amount = fee,
        currency = feeCurrency,
        description = null,
        fixedAmount = fixedFeeAmount,
    ),
    eta = OfframpEta(minDays = minDays, maxDays = maxDays),
    amountLimits = amountLimits,
)

internal fun speiDestination(): OfframpDestination = offrampDestination(
    rail = BankRail.SPEI,
    fee = BigDecimal("1"),
    calculationType = FeeCalculationType.PERCENTAGE,
    fixedFeeAmount = BigDecimal("0.50"),
    minDays = 0,
    maxDays = 0,
)

internal fun bankOfframpQuote(
    quoteId: String = "quote-1",
    bankAccountId: String = "acc-1",
    feeAmount: BigDecimal? = BigDecimal("5.56"),
    sourceAmount: BigDecimal = BigDecimal("505.56"),
    destinationAmount: BigDecimal = BigDecimal("9350.00"),
    exchangeRate: BigDecimal = BigDecimal("18.70"),
    expiresAt: DateTime = DateTime.parse("2099-01-01T00:00:00Z"),
    fee: OfframpFee = speiDestination().fee,
    eta: OfframpEta = speiDestination().eta,
): BankOfframpQuote = BankOfframpQuote(
    quoteId = quoteId,
    bankAccountId = bankAccountId,
    feeAmount = feeAmount,
    sourceAmount = sourceAmount,
    destinationAmount = destinationAmount,
    destinationCurrency = "MXN",
    exchangeRate = exchangeRate,
    fee = fee,
    eta = eta,
    expiresAt = expiresAt,
)

internal fun bankOfframpTransfer(
    transferId: String = "transfer-1",
    depositAddress: String = "0xdeposit",
    sourceAmount: BigDecimal = BigDecimal("505.56"),
    destinationAmount: BigDecimal = BigDecimal("9350.00"),
    expiresAt: DateTime = DateTime.parse("2099-01-01T00:00:00Z"),
): BankOfframpTransfer = BankOfframpTransfer(
    transferId = transferId,
    depositAddress = depositAddress,
    sourceAmount = sourceAmount,
    destinationAmount = destinationAmount,
    expiresAt = expiresAt,
)

internal fun offrampOptions(
    sources: List<OfframpSource> = listOf(offrampSource()),
    destinations: List<OfframpDestination> = listOf(
        offrampDestination(),
        offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00"), minDays = 0, maxDays = 0),
    ),
): BankOfframpOptions = BankOfframpOptions(sources = sources, destinations = destinations)

internal fun bankWithdrawSource(
    token: CryptoCurrency.Token = paymentToken(),
    chainId: Long = POLYGON_CHAIN_ID,
    fiatBalance: BigDecimal = BigDecimal("2325.55"),
    isAvailable: Boolean = true,
): BankWithdrawSource = BankWithdrawSource(
    network = token.network,
    chainId = chainId,
    token = token,
    fiatBalance = fiatBalance,
    isAvailable = isAvailable,
)

internal fun bankWithdrawOptions(
    sources: List<BankWithdrawSource> = listOf(bankWithdrawSource()),
    destinations: List<OfframpDestination> = listOf(
        offrampDestination(),
        offrampDestination(rail = BankRail.WIRE, fee = BigDecimal("11.00"), minDays = 0, maxDays = 0),
    ),
    currency: Currency = Currency.getInstance("USD"),
    defaultAmountLimits: AmountLimits = AmountLimits(
        min = BigDecimal("1.00"),
        max = BigDecimal("10000.00"),
        currency = currency.currencyCode,
    ),
    isLimitedPerRail: Boolean = false,
): BankWithdrawOptions = BankWithdrawOptions(
    sources = sources.toImmutableList(),
    destinations = destinations.toImmutableList(),
    currency = currency,
    defaultAmountLimits = defaultAmountLimits,
    isLimitedPerRail = isLimitedPerRail,
)

internal fun savedRecipientDraft(recipient: BankAccount? = bankAccount(id = "acc-1")): BankWithdrawDraft =
    BankWithdrawDraft(
        entry = BankWithdrawEntry.Saved("acc-1"),
        recipient = recipient,
        amount = BigDecimal("500"),
        source = bankWithdrawSource(),
        destination = offrampDestination(),
    )