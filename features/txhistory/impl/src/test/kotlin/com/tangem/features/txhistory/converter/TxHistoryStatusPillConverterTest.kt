package com.tangem.features.txhistory.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM.Content.Status
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.network.SdkAmount
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.network.TxInfo.TransactionType
import com.tangem.features.txhistory.converter.TxHistoryStatusPillConverter.Input
import com.tangem.test.core.ProvideTestModels
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TxHistoryStatusPillConverterTest {

    private val coin = createCoin(symbol = "ETH", decimals = 18)
    private val converter = TxHistoryStatusPillConverter(coin)
    private val onRowClick: () -> Unit = mockk(relaxed = true)

    // region Approve

    @Test
    fun `GIVEN Approve with known allowance WHEN convert THEN approved label, allowance amount and spender subtitle`() {
        val tx = txInfo(
            type = TransactionType.Approve(
                amount = SdkAmount(currencySymbol = "ETH", value = BigDecimal("1.5"), decimals = 18),
                address = USER_ADDRESS,
            ),
        )

        val result = converter.convert(Input(tx, Status.Confirmed, ApproveSpec, onRowClick))

        assertThat(result.kind).isEqualTo(TransactionItemUM.PillKind.APPROVE)
        assertThat(result.status).isEqualTo(Status.Confirmed)
        assertThat(result.label).isEqualTo(resRef(R.string.common_approved))
        assertThat(result.amount).isNotNull()
        assertThat(result.currencySymbol).isEqualTo("ETH")
        val subtitle = result.subtitle as TransactionItemUM.PillSubtitle.Address
        assertThat(subtitle.rawAddress).isEqualTo(USER_ADDRESS)
    }

    @Test
    fun `GIVEN Approve uiStatus Unconfirmed WHEN convert THEN approving label`() {
        val tx = txInfo(
            type = TransactionType.Approve(
                amount = SdkAmount(currencySymbol = "ETH", value = BigDecimal("1.5"), decimals = 18),
                address = USER_ADDRESS,
            ),
        )

        val result = converter.convert(Input(tx, Status.Unconfirmed, ApproveSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.common_approving))
    }

    @Test
    fun `GIVEN Approve uiStatus Failed WHEN convert THEN non-composed approving label and no subtitle`() {
        val tx = txInfo(
            type = TransactionType.Approve(
                amount = SdkAmount(currencySymbol = "ETH", value = BigDecimal("1.5"), decimals = 18),
                address = USER_ADDRESS,
            ),
        )

        val result = converter.convert(Input(tx, Status.Failed, ApproveSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.common_approving))
        assertThat(result.subtitle).isNull()
    }

    @Test
    fun `GIVEN token Approve shown in the coin history WHEN convert THEN amount and symbol of the approved token`() {
        // The approval is denominated in the approved token even when the row is rendered in the coin's history.
        val tx = txInfo(
            type = TransactionType.Approve(
                amount = SdkAmount(currencySymbol = "USDC", value = BigDecimal("21"), decimals = 6),
                address = USER_ADDRESS,
            ),
        )

        val result = converter.convert(Input(tx, Status.Confirmed, ApproveSpec, onRowClick))

        assertThat((result.amount as TextReference.Str).value).startsWith("21")
        assertThat(result.currencySymbol).isEqualTo("USDC")
    }

    @Test
    fun `GIVEN Approve with no allowance limit WHEN convert THEN Unlimited amount and address subtitle`() {
        // A null allowance value means the approval is unlimited — shown as "Unlimited" in place of a number, same
        // wording the details screen uses, with the approved token's symbol.
        val tx = txInfo(type = TransactionType.Approve(amount = SdkAmount(currencySymbol = "USDT", value = null, decimals = 6), address = USER_ADDRESS))

        val result = converter.convert(Input(tx, Status.Confirmed, ApproveSpec, onRowClick))

        assertThat(result.amount).isEqualTo(resRef(R.string.transaction_history_unlimited))
        assertThat(result.currencySymbol).isEqualTo("USDT")
        val subtitle = result.subtitle as TransactionItemUM.PillSubtitle.Address
        assertThat(subtitle.rawAddress).isEqualTo(USER_ADDRESS)
    }

    // endregion

    // region Staking

    @Test
    fun `GIVEN Stake uiStatus Confirmed WHEN convert THEN staked label and amount`() {
        val tx = txInfo(type = TransactionType.Staking.Stake, amount = BigDecimal("1.5"))

        val result = converter.convert(Input(tx, Status.Confirmed, StakeSpec, onRowClick))

        assertThat(result.kind).isEqualTo(TransactionItemUM.PillKind.STAKING)
        assertThat(result.label).isEqualTo(resRef(R.string.common_staked))
        assertThat(result.amount).isNotNull()
        assertThat(result.currencySymbol).isEqualTo("ETH")
    }

    @Test
    fun `GIVEN Stake uiStatus Failed WHEN convert THEN stake failed label and no amount`() {
        val tx = txInfo(type = TransactionType.Staking.Stake)

        val result = converter.convert(Input(tx, Status.Failed, StakeSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_status_stake_failed))
        assertThat(result.amount).isNull()
        assertThat(result.currencySymbol).isNull()
    }

    @Test
    fun `GIVEN Unstake uiStatus Confirmed WHEN convert THEN unstaked label`() {
        val tx = txInfo(type = TransactionType.Staking.Unstake)

        val result = converter.convert(Input(tx, Status.Confirmed, UnstakeSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.staking_unstaked))
    }

    @Test
    fun `GIVEN Unstake uiStatus Failed WHEN convert THEN unstake failed label`() {
        val tx = txInfo(type = TransactionType.Staking.Unstake)

        val result = converter.convert(Input(tx, Status.Failed, UnstakeSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_status_unstake_failed))
    }

    @Test
    fun `GIVEN Restake uiStatus Confirmed WHEN convert THEN restaked label`() {
        val tx = txInfo(type = TransactionType.Staking.Restake)

        val result = converter.convert(Input(tx, Status.Confirmed, RestakeSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_rewards_restaked))
    }

    @Test
    fun `GIVEN Restake uiStatus Unconfirmed WHEN convert THEN restaking rewards label`() {
        val tx = txInfo(type = TransactionType.Staking.Restake)

        val result = converter.convert(Input(tx, Status.Unconfirmed, RestakeSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_status_restaking_rewards))
    }

    @Test
    fun `GIVEN Restake uiStatus Failed WHEN convert THEN rewards restake failed label`() {
        val tx = txInfo(type = TransactionType.Staking.Restake)

        val result = converter.convert(Input(tx, Status.Failed, RestakeSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_status_rewards_restake_failed))
    }

    @Test
    fun `GIVEN Vote uiStatus Confirmed WHEN convert THEN vote label and no amount`() {
        val tx = txInfo(type = TransactionType.Staking.Vote(validatorAddress = "0xv"))

        val result = converter.convert(Input(tx, Status.Confirmed, VoteSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.staking_vote))
        assertThat(result.amount).isNull()
    }

    @Test
    fun `GIVEN Vote uiStatus Failed WHEN convert THEN composed failed vote label`() {
        val tx = txInfo(type = TransactionType.Staking.Vote(validatorAddress = "0xv"))

        val result = converter.convert(Input(tx, Status.Failed, VoteSpec, onRowClick))

        assertThat(result.label).isEqualTo(
            resRef(R.string.common_action_failed, listOf(resRef(R.string.staking_vote))),
        )
    }

    @Test
    fun `GIVEN Withdraw uiStatus Confirmed WHEN convert THEN withdraw label and no amount`() {
        val tx = txInfo(type = TransactionType.Staking.Withdraw)

        val result = converter.convert(Input(tx, Status.Confirmed, WithdrawSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.staking_withdraw))
        assertThat(result.amount).isNull()
    }

    // endregion

    // region YieldSupply

    @Test
    fun `GIVEN YieldEnter uiStatus Confirmed WHEN convert THEN two-tone Yield mode Enabled`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Enter(address = USER_ADDRESS))

        val result = converter.convert(Input(tx, Status.Confirmed, YieldEnterSpec, onRowClick))

        assertThat(result.kind).isEqualTo(TransactionItemUM.PillKind.YIELD_MODE)
        assertThat(result.label).isEqualTo(resRef(R.string.common_yield_mode_inline))
        assertThat(result.amount).isEqualTo(resRef(R.string.common_enabled))
        assertThat(result.currencySymbol).isNull()
    }

    @Test
    fun `GIVEN YieldEnter uiStatus Unconfirmed WHEN convert THEN single-tone enabling label`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Enter(address = USER_ADDRESS))

        val result = converter.convert(Input(tx, Status.Unconfirmed, YieldEnterSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_enabling_yield_mode))
        assertThat(result.amount).isNull()
    }

    @Test
    fun `GIVEN YieldEnter uiStatus Failed WHEN convert THEN composed failed yield mode label`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Enter(address = USER_ADDRESS))

        val result = converter.convert(Input(tx, Status.Failed, YieldEnterSpec, onRowClick))

        assertThat(result.label).isEqualTo(
            resRef(R.string.common_action_failed, listOf(resRef(R.string.common_yield_mode_inline))),
        )
        assertThat(result.amount).isNull()
    }

    @Test
    fun `GIVEN YieldExit uiStatus Confirmed WHEN convert THEN two-tone Yield mode Disabled`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Exit(address = USER_ADDRESS))

        val result = converter.convert(Input(tx, Status.Confirmed, YieldExitSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.common_yield_mode_inline))
        assertThat(result.amount).isEqualTo(resRef(R.string.common_disabled))
    }

    @Test
    fun `GIVEN YieldExit uiStatus Failed WHEN convert THEN composed failed label`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Exit(address = USER_ADDRESS))

        val result = converter.convert(Input(tx, Status.Failed, YieldExitSpec, onRowClick))

        assertThat(result.label).isEqualTo(
            resRef(
                R.string.common_action_failed,
                listOf(resRef(R.string.transaction_history_disabling_yield_mode)),
            ),
        )
    }

    @Test
    fun `GIVEN YieldSupply uiStatus Confirmed WHEN convert THEN supplied label and Aave provider`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Topup)

        val result = converter.convert(Input(tx, Status.Confirmed, YieldSupplySpec, onRowClick))

        assertThat(result.kind).isEqualTo(TransactionItemUM.PillKind.YIELD_SUPPLY)
        assertThat(result.label).isEqualTo(resRef(R.string.yield_module_transaction_supplied))
        assertThat(result.amount).isNull()
        assertThat(result.currencySymbol).isNull()
        assertThat(result.subtitle).isEqualTo(
            TransactionItemUM.PillSubtitle.Provider(
                direction = TransactionItemUM.ContentSubtitle.Direction.TO,
                name = resRef(R.string.yield_module_provider),
                iconResId = CoreUiR.drawable.img_aave_22,
            ),
        )
    }

    @Test
    fun `GIVEN YieldSupply uiStatus Unconfirmed WHEN convert THEN supplying label keeps the provider`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Topup)

        val result = converter.convert(Input(tx, Status.Unconfirmed, YieldSupplySpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.common_supplying))
        assertThat(result.subtitle).isInstanceOf(TransactionItemUM.PillSubtitle.Provider::class.java)
    }

    @Test
    fun `GIVEN YieldSupply uiStatus Failed WHEN convert THEN composed supply failed label and no provider`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Topup)

        val result = converter.convert(Input(tx, Status.Failed, YieldSupplySpec, onRowClick))

        assertThat(result.label).isEqualTo(
            resRef(R.string.common_action_failed, listOf(resRef(R.string.yield_module_supply))),
        )
        assertThat(result.subtitle).isNull()
    }

    @Test
    fun `GIVEN YieldWithdraw uiStatus Confirmed WHEN convert THEN withdrawn label and Aave provider`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Send(isYieldSupplyWithdraw = true))

        val result = converter.convert(Input(tx, Status.Confirmed, YieldWithdrawSpec, onRowClick))

        assertThat(result.kind).isEqualTo(TransactionItemUM.PillKind.YIELD_SUPPLY)
        assertThat(result.label).isEqualTo(resRef(R.string.transaction_history_withdrawn))
        assertThat(result.amount).isNull()
        assertThat(result.subtitle).isEqualTo(
            TransactionItemUM.PillSubtitle.Provider(
                direction = TransactionItemUM.ContentSubtitle.Direction.FROM,
                name = resRef(R.string.yield_module_provider),
                iconResId = CoreUiR.drawable.img_aave_22,
            ),
        )
    }

    @Test
    fun `GIVEN YieldWithdraw uiStatus Unconfirmed WHEN convert THEN withdrawing label`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Send(isYieldSupplyWithdraw = true))

        val result = converter.convert(Input(tx, Status.Unconfirmed, YieldWithdrawSpec, onRowClick))

        assertThat(result.label).isEqualTo(resRef(R.string.common_withdrawing))
    }

    @Test
    fun `GIVEN YieldWithdraw uiStatus Failed WHEN convert THEN composed withdrawal failed label`() {
        val tx = txInfo(type = TransactionType.YieldSupply.Send(isYieldSupplyWithdraw = true))

        val result = converter.convert(Input(tx, Status.Failed, YieldWithdrawSpec, onRowClick))

        assertThat(result.label).isEqualTo(
            resRef(R.string.common_action_failed, listOf(resRef(R.string.common_withdrawal))),
        )
    }

    // endregion

    // region Misc

    @Test
    fun `GIVEN any Pill WHEN onClick invoked THEN the row click runs`() {
        val tx = txInfo(type = TransactionType.Staking.Stake)

        val result = converter.convert(Input(tx, Status.Confirmed, StakeSpec, onRowClick))
        result.onClick()

        verify(exactly = 1) { onRowClick() }
    }

    @Test
    fun `GIVEN tx WHEN convert THEN txHash propagated`() {
        val tx = txInfo(type = TransactionType.Staking.Stake)

        val result = converter.convert(Input(tx, Status.Confirmed, StakeSpec, onRowClick))

        assertThat(result.txHash).isEqualTo(TX_HASH)
    }

    // endregion

    // region IncentiveClaim

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN incentive claim WHEN convert THEN status label, success only once settled`(model: IncentiveClaimPillModel) {
        // Arrange
        val tx = txInfo(type = TransactionType.IncentiveClaim, amount = BigDecimal.ZERO)

        // Act
        val result = converter.convert(Input(tx, model.status, IncentiveClaimSpec, onRowClick))

        // Assert
        val expected = TransactionItemUM.Pill(
            txHash = TX_HASH,
            kind = TransactionItemUM.PillKind.INCENTIVE_CLAIM,
            status = model.status,
            label = resRef(model.label),
            amount = null,
            currencySymbol = null,
            subtitle = null,
            onClick = result.onClick,
            isSuccess = model.isSuccess,
        )
        assertThat(result).isEqualTo(expected)
    }

    private fun provideTestModels() = listOf(
        IncentiveClaimPillModel(Status.Confirmed, R.string.transaction_history_incentive_rewards_claimed, true),
        IncentiveClaimPillModel(Status.Unconfirmed, R.string.transaction_history_claiming_incentive_rewards, false),
        IncentiveClaimPillModel(Status.Failed, R.string.transaction_history_status_incentive_rewards_claim_failed, false),
    )

    internal data class IncentiveClaimPillModel(val status: Status, val label: Int, val isSuccess: Boolean)

    // endregion

    // region Helpers

    private fun txInfo(
        type: TransactionType,
        amount: BigDecimal = BigDecimal.ONE,
        interactionAddressType: TxInfo.InteractionAddressType? = null,
    ): TxInfo.Single = TxInfo.Single(
        txHash = TX_HASH,
        timestampInMillis = TIMESTAMP,
        isOutgoing = false,
        destinationType = TxInfo.DestinationType.Single(addressType = TxInfo.AddressType.User(USER_ADDRESS)),
        sourceType = TxInfo.SourceType.Single(address = USER_ADDRESS),
        interactionAddressType = interactionAddressType,
        status = TxInfo.TransactionStatus.Confirmed,
        type = type,
        amount = amount,
    )

    private fun resRef(id: Int): TextReference = TextReference.Res(id = id)

    private fun resRef(id: Int, args: List<Any>): TextReference = TextReference.Res(
        id = id,
        formatArgs = com.tangem.core.ui.extensions.WrappedList(args),
    )

    private fun createCoin(symbol: String, decimals: Int): CryptoCurrency.Coin = CryptoCurrency.Coin(
        id = CryptoCurrency.ID(
            prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
            body = CryptoCurrency.ID.Body.NetworkId(rawId = "ethereum"),
            suffix = CryptoCurrency.ID.Suffix.RawID(rawId = "ethereum"),
        ),
        network = createNetwork(symbol = symbol),
        name = "Ethereum",
        symbol = symbol,
        decimals = decimals,
        iconUrl = null,
        isCustom = false,
    )

    private fun createNetwork(symbol: String): Network = Network(
        id = Network.ID(value = "ethereum", derivationPath = Network.DerivationPath.None),
        name = "Ethereum",
        currencySymbol = symbol,
        derivationPath = Network.DerivationPath.None,
        isTestnet = false,
        standardType = Network.StandardType.ERC20,
        hasFiatFeeRate = true,
        canHandleTokens = true,
        transactionExtrasType = Network.TransactionExtrasType.NONE,
        nameResolvingType = Network.NameResolvingType.NONE,
    )

    private companion object {
        const val TX_HASH = "0xtxhash"
        const val TIMESTAMP = 1_700_000_000_000L
        const val USER_ADDRESS = "0x1234567890abcdef1234"
    }

    // endregion
}