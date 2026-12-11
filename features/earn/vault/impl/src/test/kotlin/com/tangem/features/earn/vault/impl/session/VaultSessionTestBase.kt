package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import arrow.core.None
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.common.ui.account.toUM
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultMode
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountName
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.product.api.analytics.EarnProductAnalytics
import com.tangem.features.earn.product.api.analytics.EarnTxAnalytics
import com.tangem.features.earn.product.api.analytics.EarnUsdValuation
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.Deposit
import com.tangem.features.earn.product.api.session.EarnAmount
import com.tangem.features.earn.product.api.session.EarnFeeSelection
import com.tangem.features.earn.vault.impl.product.VaultMinDeposit
import com.tangem.features.earn.vault.impl.product.vaultOfferId
import com.tangem.features.earn.vault.impl.supplier.VaultDepositLocks
import com.tangem.features.earn.vault.impl.supplier.VaultFetcher
import com.tangem.features.earn.vault.impl.supplier.VaultMarketKey
import com.tangem.features.earn.vault.impl.supplier.VaultMarketState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultSupplier
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchSender
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory
import com.tangem.features.earn.vault.impl.transaction.VaultBatchTestFactory.createStepTransaction
import com.tangem.features.earn.vault.impl.transaction.VaultGaslessSender
import com.tangem.features.earn.vault.impl.transaction.VaultTransactions
import com.tangem.features.earn.vault.impl.transaction.VerifiedVaultBatch
import com.tangem.utils.time.CurrentTimeProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.time.Duration

internal abstract class VaultSessionTestBase {

    protected val userWallet = MockUserWalletFactory.create()

    protected val state: VaultMarketState = VaultTestFactory.createMarketState(
        market = VaultBatchTestFactory.createMarket(),
    )
    protected val currency = state.currency
    protected val params = EarnProduct.Params(
        userWalletId = userWallet.walletId,
        currency = currency,
        productId = vaultOfferId(state.market.id.vaultId),
    )

    protected val vaultSupplier: VaultSupplier = mockk()
    protected val vaultFetcher: VaultFetcher = mockk()
    protected val transactions: VaultTransactions = mockk()
    protected val sender: VaultBatchSender = mockk()
    protected val gaslessSender: VaultGaslessSender = mockk()
    protected val fees: VaultFees = mockk()
    protected val gaslessFees: VaultGaslessFees = mockk()
    protected val minDeposit: VaultMinDeposit = mockk()
    protected val txTracking: VaultTxTracking = mockk()
    protected val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    protected val toggles: EarnFeatureToggles = mockk()
    protected val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase = mockk()
    protected val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    protected val usdValuation: EarnUsdValuation = mockk()
    protected var depositLocks = VaultDepositLocks()
    protected val accountName = AccountName.DefaultMain.toUM().value

    private var nowMillis = NOW_MILLIS
    private val timeProvider = CurrentTimeProvider { nowMillis }

    protected val fee: Fee.Ethereum = Fee.Ethereum.Legacy(
        amount = Amount(currencySymbol = "ETH", value = BigDecimal("0.001"), decimals = 18),
        gasLimit = BigInteger.valueOf(240_000),
        gasPrice = BigInteger.valueOf(4_000_000_000),
    )
    protected val feeSelection = EarnFeeSelection(fee = fee, extended = null)

    protected val amount: BigDecimal = BigDecimal.ONE
    protected val exactAmount = EarnAmount.Exact(amount)
    protected val deposit = Deposit()

    protected val batch = verifiedDeposit(batchId = "batch-1")
    protected val steps = listOf(
        createStepTransaction(type = EarnVaultStepType.APPROVE, gasLimit = 60_000),
        createStepTransaction(type = EarnVaultStepType.DEPOSIT, gasLimit = 180_000),
    )

    @BeforeEach
    fun resetBase() {
        clearMocks(
            vaultSupplier,
            vaultFetcher,
            transactions,
            sender,
            gaslessSender,
            fees,
            gaslessFees,
            minDeposit,
            txTracking,
            getUserWalletUseCase,
            toggles,
            getAccountCurrencyStatusUseCase,
            analyticsEventHandler,
            usdValuation,
        )
        nowMillis = NOW_MILLIS
        depositLocks = VaultDepositLocks()
        coEvery { usdValuation.bucket(any(), any()) } returns null
        every { toggles.isGauntletVaultEnabled } returns true
        coEvery { getAccountCurrencyStatusUseCase.invokeSync(userWallet.walletId, currency) } returns None
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(state))
        every { getUserWalletUseCase(userWallet.walletId) } returns Either.Right(userWallet)
        coEvery { minDeposit.of(userWallet.walletId, currency) } returns BigDecimal("0.01")
        coEvery { minDeposit.of(userWallet.walletId, currency, any()) } returns BigDecimal("0.01")
        coEvery { vaultFetcher(any()) } returns Either.Right(Unit)
        coEvery { transactions.prepareDeposit(userWallet, any(), any()) } returns Either.Right(batch)
        every { transactions.build(batch, any()) } returns Either.Right(steps)
    }

    protected fun createSession(sessionParams: EarnProduct.Params = params) = VaultSession(
        params = sessionParams,
        vaultSupplier = vaultSupplier,
        vaultFetcher = vaultFetcher,
        transactions = transactions,
        sender = VaultTxSender(sender, gaslessSender),
        fees = fees,
        gaslessFees = gaslessFees,
        minDeposit = minDeposit,
        txTracking = txTracking,
        getUserWalletUseCase = getUserWalletUseCase,
        toggles = toggles,
        sentResults = VaultSentResults(getAccountCurrencyStatusUseCase),
        analyticsEventHandler = analyticsEventHandler,
        usdValuation = usdValuation,
        depositLocks = depositLocks,
        timeProvider = timeProvider,
    )

    protected val now: Instant get() = Instant.fromEpochMilliseconds(nowMillis)

    protected fun advanceClock(duration: Duration) {
        nowMillis += duration.inWholeMilliseconds
    }

    protected fun snapshotOf(marketState: VaultMarketState) = VaultSnapshot(
        markets = mapOf(VaultMarketKey(currencyId = currency.id, vaultId = marketState.market.id.vaultId) to marketState),
        source = StatusSource.ACTUAL,
    )

    protected fun verifiedDeposit(batchId: String): VerifiedVaultBatch.Deposit {
        val steps = listOf(VaultBatchTestFactory.createDepositApprove(), VaultBatchTestFactory.createDeposit())
        return VaultBatchTestFactory.createVerifiedDeposit(
            owner = state.address.orEmpty(),
            market = state.market,
            preparation = EarnVaultDepositPreparation(
                batch = VaultBatchTestFactory.createBatch(steps).copy(batchId = batchId),
                amount = amount,
                amountUnits = amount.movePointRight(DECIMALS).toBigInteger(),
            ),
        )
    }

    protected fun verifiedWithdrawal(
        batchId: String,
        mode: EarnVaultMode = EarnVaultMode.INSTANT,
        expectedAmount: BigDecimal = amount,
        unwrapAmount: BigDecimal? = expectedAmount,
    ): VerifiedVaultBatch.Withdrawal {
        val steps = listOf(
            VaultBatchTestFactory.createStep(type = EarnVaultStepType.REDEEM),
            VaultBatchTestFactory.createStep(type = EarnVaultStepType.UNWRAP),
        )
        return VerifiedVaultBatch.Withdrawal(
            preparation = EarnVaultWithdrawPreparation(
                batch = VaultBatchTestFactory.createBatch(steps, mode).copy(batchId = batchId),
                expectedAmount = expectedAmount,
                minAmount = expectedAmount,
                minAmountUnits = expectedAmount.movePointRight(DECIMALS).toBigInteger(),
                unwrapAmount = unwrapAmount,
            ),
            market = state.market,
            blockchain = Blockchain.Ethereum,
            owner = state.address.orEmpty(),
        )
    }

    protected companion object {
        const val DECIMALS = 18
        const val NOW_MILLIS = 1_764_324_000_000L
        val OFFER_ANALYTICS = EarnProductAnalytics(
            category = "Vault",
            product = "Vault",
            params = mapOf("Vault" to "gteth", "Network" to "ethereum"),
        )
        val DEPOSIT_TX = EarnTxAnalytics(params = mapOf("Transaction Type" to "Deposit"))
        val PARTIAL_WITHDRAW_TX = EarnTxAnalytics(
            params = mapOf("Transaction Type" to "Withdraw"),
            confirmedParams = mapOf("Withdraw Type" to "Partial"),
        )
    }
}