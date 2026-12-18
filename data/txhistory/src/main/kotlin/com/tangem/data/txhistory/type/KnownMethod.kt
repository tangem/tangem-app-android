package com.tangem.data.txhistory.type

/**
 * The methods whose meaning the detector knows, each by the selectors of its contracts.
 *
 * A call is recognised by its selector and by nothing else. A name does not do: one name is shared by several
 * selectors (`claim` is a staking withdrawal in one contract and the claim of an NFT in another). A selector that is
 * not here is still a contract call, it just has no meaning of its own; the swap detector looks at what such a call
 * moved. A generic selector such as the standard `multicall` is here, but it has no meaning of its own: what it did is
 * what the calls it carries did.
 *
 * The selectors are lowercase with `0x`. The names in the comments are the signatures they stand for.
 */
internal enum class KnownMethod(vararg selectors: String) {

    /** `transfer(address,uint256)` of ERC-20 */
    TRANSFER("0xa9059cbb"),

    /** `approve(address,uint256)` of ERC-20 */
    APPROVE("0x095ea7b3"),

    /** 1inch `swap` (v5 and v6), the swaps of the ETC routers, and the `swap` of the yield module */
    SWAP(
        "0x12aa3caf",
        "0x07ed2379",
        "0x7c025200",
        "0x9f50973e",
        "0x3417c606",
        "0x65f705d3",
        "0xb4bc722b",
        "0x4c3f521d",
    ),

    /** `buyVoucher`, `buyVoucherPOL` (Polygon), `delegate` (BSC), `pooledStake` (P2P) */
    STAKE("0x6ab15071", "0xe4457a8a", "0x982ef0a7", "0xf9609f08"),

    /** `sellVoucher_new`, `sellVoucher_newPOL` (Polygon), `undelegate` (BSC) */
    UNSTAKE("0xc83ec04d", "0xe570b78b", "0x4d99dd16"),

    /** `unstakeClaimTokens_new`, `unstakeClaimTokens_newPOL` (Polygon), `claim` of the BSC staking contract */
    WITHDRAW_STAKE("0xe97fddc2", "0x8759c234", "0xaad3ec96"),

    /** `enterExitQueue(uint256,address)` of a StakeWise vault (the P2P pool is one): the stake starts leaving */
    ENTER_EXIT_QUEUE("0x8ceab9aa"),

    /** `claimExitedAssets(uint256,uint256,uint256)` of a StakeWise vault: the unstaked coin is taken back */
    CLAIM_EXITED_ASSETS("0x8697d2c2"),

    /** The standard `multicall(bytes[])`, which many contracts have; it batches the calls of the same contract */
    MULTICALL("0xac9650d8"),

    /** `withdrawRewards`, `withdrawRewardsPOL` (Polygon) */
    CLAIM_STAKING_REWARDS("0xc7b8981c", "0xe0db556b"),

    /** `redelegate` (BSC) */
    RESTAKE("0x59491871"),

    /** `claimMerklRewardsOwner`, `claimMerklRewards` of the yield module */
    CLAIM_MERKL_REWARDS("0xb4701e3e", "0xbebc896c"),

    /** `gaslessTransaction`, as the three versions of the gasless service contract have it */
    GASLESS("0x6234d42b", "0x4b072692", "0xf9b181bf"),

    /** Safe `execTransaction` and Multicall3 `aggregate3`, the second one is how the backend deploys a Safe */
    SAFE_EXECUTION("0x6a761202", "0x82ad56cb"),

    /** `enterProtocolByOwner` of the yield module, the two versions of it */
    YIELD_ENTER("0x79be55f7", "0x3e44dfd2"),

    /** `enterProtocolByOwnerWithNative` of the yield module */
    YIELD_ENTER_NATIVE("0x0921ecd4"),

    /** The top-up of a yield module, which a relayer calls on a contract of the service and not on the module */
    YIELD_TOP_UP("0xb9de6a93"),

    /** `withdrawAndDeactivate` of the yield module */
    YIELD_EXIT("0xc65e6dcf"),

    /** `withdrawNative` of the yield module */
    YIELD_WITHDRAW_NATIVE("0x84276d81"),

    /** `withdrawAndDeactivateNative` of the yield module */
    YIELD_EXIT_NATIVE("0x4423380d"),

    /** `yieldSend` of the yield module: a token leaves the module for the wallet or another address */
    YIELD_SEND("0x0779afe6"),

    /** `deployYieldModule` of the yield module factory */
    YIELD_DEPLOY("0xcbeda14c"),

    /** `initYieldToken` of the yield module */
    YIELD_INIT_TOKEN("0xebd4b81c"),

    /** `reactivateToken` of the yield module */
    YIELD_REACTIVATE_TOKEN("0xc478e956"),
    ;

    val selectors: Set<String> = selectors.toSet()

    /** A call of the yield module: the only calls that may come wrapped in the generic `upgradeToAndCall` */
    val isYieldModuleCall: Boolean
        get() = this in yieldModuleCalls

    companion object {

        private val yieldModuleCalls: Set<KnownMethod> = setOf(
            CLAIM_MERKL_REWARDS,
            YIELD_ENTER,
            YIELD_ENTER_NATIVE,
            YIELD_TOP_UP,
            YIELD_EXIT,
            YIELD_WITHDRAW_NATIVE,
            YIELD_EXIT_NATIVE,
            YIELD_SEND,
            YIELD_INIT_TOKEN,
            YIELD_REACTIVATE_TOKEN,
        )

        private val bySelector: Map<String, KnownMethod> = entries
            .flatMap { method -> method.selectors.map { selector -> selector to method } }
            .toMap()

        /** The method a [selector] stands for, `null` when it is not known; [selector] is lowercase with `0x` */
        fun of(selector: String?): KnownMethod? = selector?.let(bySelector::get)
    }
}