package com.tangem.domain.txhistory.models.type

import java.math.BigDecimal

/**
 * What a transaction did, in business terms. One transaction (one hash) has exactly one type, however many records an
 * explorer keeps for it: a swap pays one asset and receives another, a gasless transfer pays the recipient and the fee
 * collector, and each is still one type.
 *
 * The type does not depend on who looks at it: not on the coin or the token screen, not on the direction of the
 * money. It carries the facts of its kind that were read to detect it, so that nobody has to read the legs of the
 * transaction a second time: the spender and the allowance of an approval, the two sides of a swap, what a Safe sent
 * and the most it may refund. A plain transfer carries none of that: its amounts and counterparties are the
 * transaction's own. The one thing a type may also carry is the yield withdrawal that came first, see
 * [WithYieldWithdrawal]. How the fee was paid is a separate question, answered by [TxFeeType], and how the transaction
 * ended is answered by [TxStatus].
 *
 * Any type can come from a transaction that failed. It keeps the type its call names, but it moved nothing, so what a
 * type reads from what moved is `null` then: the properties that can be missing say so, with [TxStatus.Failed].
 */
sealed interface TxType {

    /**
     * A type a withdrawal from the account's yield module can come with: the funds were supplied to the module, and the
     * transaction took them out first and then did what its type says with them. The withdrawal is not a type of its
     * own here, as the transaction has one, but it did happen, and a history that shows it on its own row reads it from
     * here. A transaction that does nothing but withdraw is a [Yield.Withdraw] itself and carries no other.
     */
    interface WithYieldWithdrawal {

        /** What the module paid out to the account in this transaction, `null` when it paid nothing */
        val yieldWithdrawal: Yield.Withdraw?
    }

    /**
     * A type that moves funds of the account in one direction: it says whether the account gave them or got them. It
     * is on the types whose money moves one way as a whole; a swap, which moves two assets both ways, will get its own
     * facts.
     */
    interface WithDirection {

        /** The account gave the funds: what the type moved went out, not in */
        val isOutgoing: Boolean
    }

    /**
     * A plain transfer: one coin or token sent or received, with nothing else to say about the call. What moved is the
     * net of all the legs of that asset (several transfers to or from the account add up, what went out and came
     * back cancel), so there is one amount and one direction. The fee of the transaction is not part of it, and a
     * gasless fee may be in another asset. A call that moved several assets is no transfer.
     *
     * @property amount what moved, never negative; for a transfer that failed, what it asked to move
     * @property isOutgoing the net of the legs went out
     * @property counterparty the other side: who got what went out, who sent what came in; `null` when it is not one
     * address, as with several recipients or a program
     * @property yieldWithdrawal the withdrawal from the yield module that freed the funds for it, see
     * [WithYieldWithdrawal]
     */
    data class Transfer(
        val amount: TxAmount,
        override val isOutgoing: Boolean,
        val counterparty: String?,
        override val yieldWithdrawal: Yield.Withdraw? = null,
    ) : TxType, WithYieldWithdrawal, WithDirection

    /**
     * An ERC-20 `approve`: the allowance the account grants, not a transfer.
     *
     * @property spender who the allowance is granted to
     * @property tokenContract the token contract the approval was sent to
     * @property allowance the allowance in the approved token, its `null` [TxAmount.value] is an unlimited approval;
     * `null` while nothing knows what the token is: the allowance is a raw number, and without the decimals of the
     * token it cannot be written. [tokenContract] still names the token
     */
    data class Approve(
        val spender: String,
        val tokenContract: String,
        val allowance: TxAmount?,
    ) : TxType

    /**
     * One asset exchanged for another inside the transaction: a DEX or an aggregator call.
     *
     * A swap is either one the detector knows by its method, or a guess: [heuristic] is set when the method is not
     * known and the call was taken for a swap from what it moved. Both sides are always known in a guessed swap.
     *
     * @property from what the account gave; `null` when the transaction does not show exactly one asset on that side:
     * the swap failed ([TxStatus.Failed]), or several assets left the account
     * @property to what the account received, `null` on the same terms
     * @property heuristic what the guess was made of, `null` for a swap known by its method
     * @property yieldWithdrawal the withdrawal from the yield module that freed the funds for it, see
     * [WithYieldWithdrawal]; its payout is not a side of the swap
     */
    data class Swap(
        val from: TxAmount?,
        val to: TxAmount?,
        val heuristic: Heuristic? = null,
        override val yieldWithdrawal: Yield.Withdraw? = null,
    ) : TxType, WithYieldWithdrawal {

        /** `true` when the call is taken for a swap by its name and what it moved, not by its method */
        val isHeuristic: Boolean get() = heuristic != null

        /**
         * The call a swap was guessed from.
         *
         * @property methodId selector of the call, `null` when no record carries one
         * @property methodName name of the method the explorer or the catalog gives
         */
        data class Heuristic(
            val methodId: String?,
            val methodName: String,
        )
    }

    /**
     * A transaction that holds nothing but the payment of a fee: the transfer to a gasless fee collector made on its
     * own, or a Safe refunding its relayer. The fee kind is in [TxFeeType].
     */
    data object FeePayment : TxType

    /**
     * A Merkl incentive rewards claim: the claim call and the reward it delivered.
     *
     * @property reward what the claim delivered to the account, the incoming legs of one asset; `null` when nothing
     * came in (the claim failed, [TxStatus.Failed]) or several assets did
     */
    data class IncentiveClaim(val reward: TxAmount?) : TxType

    /**

     * it. The network holds back part of those funds as the reserve that keeps the account alive, and the rest is the
     * account's to spend.
     *

     * @property sender who paid it
     * @property reserve what the network holds back on the account. It is a setting of the network that changes over
     * time, not a fact of the payment: it is the one the network requires when the history is read, `null` when it is
     * not known
     */
    data class AccountActivation(
        val received: TxAmount,
        val sender: String?,
        val reserve: TxAmount?,
    ) : TxType

    /**
     * A contract call that has no business meaning here yet.
     *
     * @property methodId selector of the call (`0x` and 8 hex digits), `null` when no record carries one
     * @property methodName the method as the catalog or the explorer names it, `null` when nobody does
     * @property yieldWithdrawal the withdrawal from the yield module that freed the funds for it, see
     * [WithYieldWithdrawal]
     * @property transfer what the call moved for the account, when it moved one asset: the net of its legs, as a
     * transfer would say it. `null` when nothing moved (a call that failed, [TxStatus.Failed], moved nothing) or
     * several assets did
     */
    data class ContractCall(
        val methodId: String?,
        val methodName: String?,
        override val yieldWithdrawal: Yield.Withdraw? = null,
        val transfer: Transfer? = null,
    ) : TxType, WithYieldWithdrawal

    /**
     * Staking of a coin with a validator or a pool. What the history of a stake shows is how much it moved and who it
     * is with: the amount in the staked asset and the address of the validator, the pool contract or the vault, as the
     * network names it.
     */
    sealed interface Staking : TxType {

        /**
         * A vote for validators, as Tron does it.
         *
         * @property votes the validators voted for, in the order the transaction gives them
         */
        data class Vote(val votes: List<Ballot>) : Staking {

            /**
             * @property validatorAddress the validator
             * @property count how many votes it got, `null` when the transaction does not say
             */
            data class Ballot(val validatorAddress: String, val count: Long?)
        }

        /**
         * Rewards paid out without leaving the stake.
         *
         * @property amount what was paid out, `null` when the transaction does not say, as a failed one
         * ([TxStatus.Failed]) does not
         */
        data class ClaimRewards(val amount: TxAmount?) : Staking

        /**
         * The asset goes to a validator or a pool.
         *
         * @property amount what was staked, `null` when the transaction does not say, as a failed one
         * ([TxStatus.Failed]) does not, or moved several assets
         * @property validatorAddress who it is staked with, `null` when the transaction names none (Tron freezes
         * its own balance)
         * @property reward the rewards of the stake the account already had there, which some contracts pay out when it
         * adds to it (the validators of Polygon do); `null` when none were paid
         */
        data class Stake(
            val amount: TxAmount?,
            val validatorAddress: String?,
            val reward: TxAmount? = null,
        ) : Staking

        /**
         * The stake starts leaving.
         *
         * @property amount what is unstaked, `null` when the transaction does not say, as a failed one
         * ([TxStatus.Failed]) does not
         * @property validatorAddress who it is unstaked from, `null` when the transaction names none
         */
        data class Unstake(val amount: TxAmount?, val validatorAddress: String?) : Staking

        /**
         * The unstaked asset is taken back.
         *
         * @property amount what came back, `null` when the transaction does not say, as a failed one
         * ([TxStatus.Failed]) does not, or moved several assets
         * @property validatorAddress who it was staked with, `null` when the transaction names none
         */
        data class Withdraw(val amount: TxAmount?, val validatorAddress: String?) : Staking

        /**
         * The stake moves to another validator without leaving.
         *
         * @property amount what moves, `null` when the transaction does not say, as a failed one
         * ([TxStatus.Failed]) does not
         * @property validatorAddress who it moves to, `null` when the transaction names none
         */
        data class Restake(val amount: TxAmount?, val validatorAddress: String?) : Staking
    }

    /**
     * The account's own yield module, a contract that supplies the account's assets to a lending protocol. A send or a
     * swap of an asset that is supplied is not a withdrawal: the module pays the funds out first, and that step belongs
     * to the send or the swap, so they keep their own type.
     */
    sealed interface Yield : TxType {

        /**
         * The asset goes from the wallet into the protocol.
         *
         * @property tokenContract the token supplied, `null` for the coin of the network
         * @property amount what was supplied, the coin or the token: one asset, and a leg of another is skipped. `null`
         * only when the transaction shows nothing moved, as a failed one ([TxStatus.Failed]) does
         * @property moduleAddress the module the asset went to
         */
        data class Deposit(
            val tokenContract: String?,
            val amount: TxAmount?,
            val moduleAddress: String?,
        ) : Yield

        /**
         * More of an asset that is already supplied.
         *
         * @property amount what was added: one asset, and a leg of another is skipped. `null` only when the transaction
         * shows nothing moved, as a failed one ([TxStatus.Failed]) does
         * @property moduleAddress the module the asset went to
         */
        data class TopUp(val amount: TxAmount?, val moduleAddress: String?) : Yield

        /**
         * The account turns the yield of an asset off: the whole position comes back to the wallet and the supply of
         * the asset stops.
         *
         * @property tokenContract the token, `null` for the coin of the network
         * @property amount what the module paid out to the wallet: a payout is one asset, and a leg of another is
         * skipped. `null` only when the transaction shows nothing paid out: it failed ([TxStatus.Failed]), or it
         * exited an empty position
         * @property moduleAddress the module that paid it out
         */
        data class Exit(
            val tokenContract: String?,
            val amount: TxAmount?,
            val moduleAddress: String?,
        ) : Yield

        /**
         * Part of the supplied asset comes back from the protocol to the wallet, not as the whole position: a partial
         * withdrawal of the coin, or the payout that freed the funds for a send of the module itself or for a gasless
         * call. What the account did with the funds is not part of it, see [WithYieldWithdrawal].
         *
         * @property tokenContract the token withdrawn, `null` for the coin of the network
         * @property requestedAmount the amount a partial withdrawal asked for; `null` when the call does not ask for
         * one or it is not known
         * @property amount what the module paid out to the wallet: a payout is one asset, and a leg of another is
         * skipped. `null` only when the transaction shows nothing paid out: it failed ([TxStatus.Failed]), or it
         * withdrew from an empty position; a withdrawal carried by another type ([WithYieldWithdrawal]) always has it
         * @property moduleAddress the module that paid it out
         */
        data class Withdraw(
            val tokenContract: String?,
            val requestedAmount: BigDecimal?,
            val amount: TxAmount?,
            val moduleAddress: String?,
        ) : Yield

        /** The account's module is created; [moduleAddress] is the contract the call was sent to */
        data class DeployModule(val moduleAddress: String) : Yield

        /** A token is set up in the module for the first time */
        data class InitToken(val tokenContract: String) : Yield

        /** A token the module had stopped supplying is switched on again */
        data class ReactivateToken(val tokenContract: String) : Yield
    }

    /** An operation of a joint account, which acts through a Safe */
    sealed interface Joint : TxType {

        /**
         * A token sent from the Safe, read from the `execTransaction` calldata.
         *
         * @property recipient receiver of the token
         * @property amount the token and the amount sent, in whole units of the token
         * @property signaturesCount how many owners signed the operation
         * @property refundCap the most the Safe may refund its relayer, the fee the operation was signed with: in the
         * coin or in the token it names; `null` while nothing knows that token. What was refunded in fact is a leg of
         * the transaction
         */
        data class Transfer(
            val recipient: String,
            val amount: TxAmount,
            val signaturesCount: Int,
            val refundCap: TxAmount?,
        ) : Joint
    }
}