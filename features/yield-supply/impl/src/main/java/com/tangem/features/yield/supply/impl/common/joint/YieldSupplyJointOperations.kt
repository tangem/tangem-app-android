package com.tangem.features.yield.supply.impl.common.joint

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensureNotNull
import com.tangem.domain.account.status.usecase.GetAccountCurrencyStatusUseCase
import com.tangem.domain.jointaccount.gas.JointGasTokenResolver
import com.tangem.domain.jointaccount.gas.resolveFeeToken
import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperationCreateError
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.model.PreparedJointOperation
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.safe.JointYieldIntentFactory
import com.tangem.domain.jointaccount.safe.JointYieldPayloadCodec
import com.tangem.domain.jointaccount.supplier.SingleJointAccountListSupplier
import com.tangem.domain.jointaccount.usecase.CreateJointOperationUseCase
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.yield.supply.yieldSupply
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.models.YieldModuleSameTokenRule
import com.tangem.domain.transaction.usecase.joint.EstimateJointOperationFeeUseCase
import com.tangem.domain.transaction.usecase.joint.JointYieldSwitchFee
import com.tangem.features.yield.supply.impl.common.YieldSupplyCurrencyStatusResolver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import java.math.BigInteger
import javax.inject.Inject

/**
 * The joint account domain as [YieldSupplyJointRequestDelegate] needs it: the account a token is held in, the fee of
 * the operation that switches Yield Mode, and the operation itself
 */
@Suppress("LongParameterList")
internal class YieldSupplyJointOperations @Inject constructor(
    private val currencyStatusResolver: YieldSupplyCurrencyStatusResolver,
    private val getAccountCurrencyStatusUseCase: GetAccountCurrencyStatusUseCase,
    private val jointAccountListSupplier: SingleJointAccountListSupplier,
    private val intentFactory: JointYieldIntentFactory,
    private val yieldCodec: JointYieldPayloadCodec,
    private val gasTokenResolver: JointGasTokenResolver,
    private val networkReader: JointNetworkReader,
    private val estimateJointOperationFeeUseCase: EstimateJointOperationFeeUseCase,
    private val createJointOperationUseCase: CreateJointOperationUseCase,
) {

    /** `null` when [token] is not held by a joint account the wallet still has */
    suspend fun findOwner(userWalletId: UserWalletId, token: CryptoCurrency.Token): Owner? {
        val account = currencyStatusResolver.observeJointAccount(userWalletId = userWalletId, currency = token)
            .first()
            ?: return null
        val jointAccount = jointAccountListSupplier(userWalletId = userWalletId)
            .firstOrNull()
            .orEmpty()
            .firstOrNull { it.cryptoAccountId.equals(account.accountId.value, ignoreCase = true) }
            ?: return null

        return Owner(account = account, jointAccount = jointAccount)
    }

    /**
     * @param maxNetworkFee the most the processor may charge for one supply, in the smallest units of the token; read
     * only when Yield Mode is turned on
     * @param pickedFeeCurrencyStatus the fee currency the user picked, `null` to let the estimate choose
     */
    suspend fun loadFee(
        switch: YieldSupplyJointSwitch,
        owner: Owner,
        tokenStatus: CryptoCurrencyStatus,
        maxNetworkFee: BigInteger,
        pickedFeeCurrencyStatus: CryptoCurrencyStatus?,
    ): Either<GetFeeError, Fee> = either {
        val userWalletId = owner.account.accountId.userWalletId
        val token = tokenStatus.currency as CryptoCurrency.Token
        val intent = createIntent(switch = switch, owner = owner, token = token, maxNetworkFee = maxNetworkFee)
            .mapLeft { GetFeeError.DataError(IllegalStateException("The Yield Mode request is not built: $it")) }
            .bind()
        val calls = ensureNotNull(yieldCodec.encode(intent)) {
            GetFeeError.DataError(IllegalStateException("The Yield Mode request cannot be encoded"))
        }
        val feeCoinStatus = ensureNotNull(findFeeCoinStatus(owner = owner, token = token)) {
            GetFeeError.DataError(IllegalStateException("The joint account holds no coin of the network"))
        }

        val priced = estimateJointOperationFeeUseCase.priced(
            userWalletId = userWalletId,
            account = owner.account,
            network = token.network,
            calls = calls,
            isGasSimulated = true,
            feeCoinStatus = feeCoinStatus,
            pickedFeeCurrencyStatus = pickedFeeCurrencyStatus,
            yieldSwitch = JointYieldSwitchFee(tokenId = token.id, rule = switch.sameTokenRule),
        ).bind()

        val fee = priced.fee

        val feeCurrencyStatus = when (fee.feeTokenId) {
            feeCoinStatus.currency.id -> feeCoinStatus
            pickedFeeCurrencyStatus?.currency?.id -> pickedFeeCurrencyStatus
            else -> getAccountCurrencyStatusUseCase
                .invokeSync(userWalletId = userWalletId, currencyId = fee.feeTokenId, network = token.network)
                .getOrNull()
                ?.status
        }

        Fee(
            fee = fee,
            feeCurrencyStatus = ensureNotNull(feeCurrencyStatus) {
                GetFeeError.DataError(IllegalStateException("The fee token is not in the joint account"))
            },
            feeCoinStatus = feeCoinStatus,
            isCovered = priced.isCovered,
        )
    }

    /** The operation is built over the state of the moment: the one the fee was shown for may have moved */
    suspend fun prepare(
        switch: YieldSupplyJointSwitch,
        owner: Owner,
        tokenStatus: CryptoCurrencyStatus,
        maxNetworkFee: BigInteger,
        feeCurrencyStatus: CryptoCurrencyStatus,
    ): Either<JointOperationCreateError, PreparedJointOperation.Creation> = either {
        val userWalletId = owner.account.accountId.userWalletId
        val token = tokenStatus.currency as CryptoCurrency.Token
        val network = token.network
        val feeToken = feeCurrencyStatus.currency as? CryptoCurrency.Token
        val intent = createIntent(switch = switch, owner = owner, token = token, maxNetworkFee = maxNetworkFee).bind()
        val gasToken = gasTokenResolver.resolveFeeToken(network = network, feeToken = feeToken)
            .mapLeft(JointOperationCreateError::Failed)
            .bind()
        // A fee token in Yield Mode is held by the module, so the operation withdraws the fee from it
        val feeModuleAddress = if (feeToken != null && feeCurrencyStatus.value.yieldSupply != null) {
            networkReader.getYieldModuleAddress(userWalletId = userWalletId, network = network)
                .mapLeft(JointOperationCreateError::Failed)
                .bind()
        } else {
            null
        }

        createJointOperationUseCase.prepareYield(
            account = owner.account,
            network = network,
            intent = intent,
            gasToken = gasToken,
            feeModuleAddress = feeModuleAddress,
        ).bind()
    }

    suspend fun submit(
        prepared: PreparedJointOperation.Creation,
    ): Either<JointOperationCreateError, CreateJointOperationUseCase.SubmitResult> {
        return createJointOperationUseCase.submit(prepared = prepared)
    }

    private suspend fun createIntent(
        switch: YieldSupplyJointSwitch,
        owner: Owner,
        token: CryptoCurrency.Token,
        maxNetworkFee: BigInteger,
    ): Either<JointOperationCreateError, JointYieldIntent> = either {
        val userWalletId = owner.account.accountId.userWalletId
        when (switch) {
            YieldSupplyJointSwitch.Enable -> intentFactory.enable(
                userWalletId = userWalletId,
                token = token,
                safeAddress = ensureNotNull(
                    owner.jointAccount.safeAddress,
                ) { JointOperationCreateError.AccountNotReady },
                maxNetworkFee = maxNetworkFee,
            ).bind()
            YieldSupplyJointSwitch.Disable -> intentFactory.disable(userWalletId = userWalletId, token = token).bind()
        }
    }

    // The regular fee-paid lookup resolves the coin among personal accounts, so the account's own coin is taken
    private suspend fun findFeeCoinStatus(owner: Owner, token: CryptoCurrency.Token): CryptoCurrencyStatus? {
        val coin = owner.account.cryptoCurrencies
            .firstOrNull { it is CryptoCurrency.Coin && it.network == token.network }
            ?: return null

        return getAccountCurrencyStatusUseCase
            .invokeSync(userWalletId = owner.account.accountId.userWalletId, currency = coin)
            .getOrNull()
            ?.status
    }

    /** @property jointAccount the composition of [account]: how many members sign and its Safe */
    class Owner(val account: Account.Joint, val jointAccount: JointAccount)

    /**
     * @property feeCurrencyStatus the currency [fee] is paid in
     * @property feeCoinStatus the coin of the network in the account, which the fee token list compares with
     * @property isCovered `false` when [feeCurrencyStatus] is a token whose balance falls short of [fee]
     */
    class Fee(
        val fee: TransactionFeeExtended,
        val feeCurrencyStatus: CryptoCurrencyStatus,
        val feeCoinStatus: CryptoCurrencyStatus,
        val isCovered: Boolean = true,
    )
}

/** Which way a request switches Yield Mode of a joint account token */
internal enum class YieldSupplyJointSwitch(val sameTokenRule: YieldModuleSameTokenRule) {
    Enable(sameTokenRule = YieldModuleSameTokenRule.Enter),
    Disable(sameTokenRule = YieldModuleSameTokenRule.Exit),
}