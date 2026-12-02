package com.tangem.features.txhistory.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_copy_24
import com.tangem.core.ui.res.generated.icons.ic_globe_24
import com.tangem.core.ui.res.generated.icons.ic_share_android_24
import com.tangem.core.ui.res.generated.icons.ic_user_plus_24
import com.tangem.domain.express.models.ExpressExchangeStatus
import com.tangem.domain.express.models.ExpressOnrampStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.models.network.TxInfo.TransactionType
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.txhistory.model.TxHistoryInfo
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R
import com.tangem.features.txhistory.model.TxHistoryLookupContext
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Test

/**
 * The dispatcher owns three things: routing each [TxHistoryInfo] shape to its sub-converter, building the shared header
 * menu once from the callbacks, and handing the shared lookup to both sub-converters. Per-shape conversion detail
 * is covered by [OnChainTxToDetailsUMConverterTest] / [ExpressTxToDetailsUMConverterTest].
 */
internal class TxHistoryInfoToTxHistoryDetailsUMConverterTest : TxDetailsConverterTestBase() {

    // region Routing

    @Test
    fun `GIVEN on-chain tx WHEN convert THEN SingleAsset`() {
        // Act
        val result = dispatcher().convert(onChain(type = TransactionType.Transfer))

        // Assert
        assertThat(result).isInstanceOf(TxHistoryDetailsUM.SingleAsset::class.java)
    }

    @Test
    fun `GIVEN express swap WHEN convert THEN TwoAssets`() {
        // Act
        val result = dispatcher().convert(expressSwap(status = ExpressExchangeStatus.Exchanging))

        // Assert
        assertThat(result).isInstanceOf(TxHistoryDetailsUM.TwoAssets::class.java)
    }

    @Test
    fun `GIVEN express onramp WHEN convert THEN TwoAssets`() {
        // Act
        val result = dispatcher().convert(expressOnramp(status = ExpressOnrampStatus.Finished))

        // Assert
        assertThat(result).isInstanceOf(TxHistoryDetailsUM.TwoAssets::class.java)
    }

    @Test
    fun `GIVEN earn vault operation WHEN convert THEN SingleAsset titled by the operation`() {
        // Arrange
        val vaultTx = EarnVaultTx(
            operation = MockEarnVault.createEarnVaultOperation(txHash = TX_HASH, submittedAtMillis = TIMESTAMP),
            isIncoming = false,
            legs = emptyList(),
        )

        // Act
        val result = dispatcher().convert(vaultTx)

        // Assert
        assertThat(result.header.title).isEqualTo(resourceReference(R.string.transaction_history_deposited))
        assertThat(result).isInstanceOf(TxHistoryDetailsUM.SingleAsset::class.java)
    }

    // endregion

    // region Balance hiding

    @Test
    fun `GIVEN balances hidden WHEN convert on-chain tx THEN isBalanceHidden set`() {
        // Act
        val result = dispatcher(isBalanceHidden = true).convert(onChain(type = TransactionType.Transfer))

        // Assert
        assertThat(result.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN balances hidden WHEN convert express tx THEN isBalanceHidden set`() {
        // Act
        val swap = dispatcher(isBalanceHidden = true).convert(expressSwap(status = ExpressExchangeStatus.Finished))
        val onramp = dispatcher(isBalanceHidden = true).convert(expressOnramp(status = ExpressOnrampStatus.Finished))

        // Assert
        assertThat(swap.isBalanceHidden).isTrue()
        assertThat(onramp.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN balances shown WHEN convert THEN isBalanceHidden not set`() {
        // Act
        val onChain = dispatcher().convert(onChain(type = TransactionType.Transfer))
        val swap = dispatcher().convert(expressSwap(status = ExpressExchangeStatus.Finished))

        // Assert
        assertThat(onChain.isBalanceHidden).isFalse()
        assertThat(swap.isBalanceHidden).isFalse()
    }

    // endregion

    // region Header menu building

    @Test
    fun `GIVEN all menu callbacks WHEN convert THEN header menu has address, copy-id, share and explore rows wired`() {
        // Arrange
        var copiedTxId = false
        val sharedTexts = mutableListOf<String>()
        var explored = false
        val converter = dispatcher(
            onCopyTxId = { copiedTxId = true },
            shareText = stringReference("deal summary"),
            onShare = sharedTexts::add,
            onExplore = { explored = true },
        )

        // Act — an outgoing transfer to a recipient, so the counterparty-driven row is present too.
        val tx = onChain(
            type = TransactionType.Transfer,
            isOutgoing = true,
            interactionAddressType = TxInfo.InteractionAddressType.User(USER_ADDRESS),
        )
        val menu = converter.convert(tx).header.menu

        // Assert
        assertThat(menu).hasSize(4)
        assertThat(menu[0].icon).isEqualTo(Icons.ic_copy_24)
        assertThat(menu[0].title).isEqualTo(resourceReference(R.string.common_copy_address))
        assertThat(menu[1].icon).isEqualTo(Icons.ic_copy_24)
        assertThat(menu[1].title).isEqualTo(resourceReference(R.string.common_transaction_id))
        assertThat(menu[2].icon).isEqualTo(Icons.ic_share_android_24)
        assertThat(menu[2].title).isEqualTo(resourceReference(R.string.common_share))
        assertThat(menu[3].icon).isEqualTo(Icons.ic_globe_24)
        assertThat(menu[3].title).isEqualTo(resourceReference(R.string.common_explore))

        menu[1].clickDirect()
        menu[3].clickDirect()
        val share = menu[2].action as TxHistoryDetailsUM.MenuItemUM.Action.Share
        assertThat(share.text).isEqualTo(stringReference("deal summary"))
        share.onShare("resolved summary")
        assertThat(copiedTxId).isTrue()
        assertThat(explored).isTrue()
        assertThat(sharedTexts).containsExactly("resolved summary")
    }

    @Test
    fun `GIVEN add-contact callback WHEN convert THEN header menu leads with a wired add-contact row`() {
        // Arrange
        var addedContact = false
        val converter = dispatcher(
            onCopyTxId = {},
            onAddContact = { addedContact = true },
        )

        // Act
        val menu = converter.convert(onChain(type = TransactionType.Transfer)).header.menu

        // Assert
        assertThat(menu).hasSize(2)
        assertThat(menu[0].icon).isEqualTo(Icons.ic_user_plus_24)
        assertThat(menu[0].title).isEqualTo(resourceReference(R.string.address_book_add_contact))
        menu[0].clickDirect()
        assertThat(addedContact).isTrue()
    }

    @Test
    fun `GIVEN no add-contact callback WHEN convert THEN header menu has no add-contact row`() {
        // Arrange — the counterparty is already a contact, or is not an address worth saving.
        val converter = dispatcher(onCopyTxId = {}, onAddContact = null)

        // Act
        val menu = converter.convert(onChain(type = TransactionType.Transfer)).header.menu

        // Assert
        assertThat(menu.map { it.icon }).doesNotContain(Icons.ic_user_plus_24)
    }

    @Test
    fun `GIVEN no share text and no explore callback WHEN convert THEN header menu drops those rows`() {
        // Arrange — an on-chain row has no summary to share, and no on-chain leg means nothing to open either.
        val converter = dispatcher(onCopyTxId = {}, shareText = null, onExplore = null)

        // Act
        val menu = converter.convert(onChain(type = TransactionType.Transfer)).header.menu

        // Assert
        assertThat(menu).hasSize(1)
        assertThat(menu[0].title).isEqualTo(resourceReference(R.string.common_transaction_id))
    }

    @Test
    fun `GIVEN no menu callbacks WHEN convert THEN header menu is empty`() {
        // Arrange — every menu action is absent (e.g. a blank tx id with no on-chain leg to share or open), and the
        // fixture names no counterparty either.
        val converter = dispatcher(onCopyTxId = null, shareText = null, onExplore = null)

        // Act
        val menu = converter.convert(onChain(type = TransactionType.Transfer)).header.menu

        // Assert
        assertThat(menu).isEmpty()
    }

    @Test
    fun `GIVEN menu WHEN convert express swap THEN the shared rows carry no Copy address`() {
        // Arrange — the menu is built once and handed to both sub-converters.
        val converter = dispatcher(onCopyTxId = {})

        // Act
        val menu = converter.convert(expressSwap(status = ExpressExchangeStatus.Exchanging)).header.menu

        // Assert — a swap names a payout address of the deal, not a recipient the user picked, so it is not copyable.
        assertThat(menu).hasSize(1)
        assertThat(menu[0].title).isEqualTo(resourceReference(R.string.common_transaction_id))
    }

    @Test
    fun `GIVEN swap payout into an own account WHEN convert THEN no Copy address row`() {
        // Arrange — the leg reads as the user's own account; a swap offers no address copy either way.
        val converter = dispatcher(
            lookup = lookupOf(bitcoin.network.id.rawId to mapOf(PAYOUT_ADDRESS to ownAccount)),
        )

        // Act
        val menu = converter.convert(expressSwap(status = ExpressExchangeStatus.Exchanging)).header.menu

        // Assert
        assertThat(menu).isEmpty()
    }

    @Test
    fun `GIVEN onramp WHEN convert THEN no Copy address row`() {
        // Act
        val menu = dispatcher().convert(expressOnramp(status = ExpressOnrampStatus.Finished)).header.menu

        // Assert — the payout address of a top-up is the provider's business, not an address the user copies.
        assertThat(menu).isEmpty()
    }

    // endregion

    // region Lookup threading

    @Test
    fun `GIVEN incoming Transfer from an address owned on the currency network WHEN convert THEN transferred title`() {
        // Arrange — the dispatcher hands the lookup to the on-chain converter, driving the own-vs-external title.
        val converter = dispatcher(
            lookup = lookupOf(currency.network.id.rawId to mapOf(USER_ADDRESS to ownAccount)),
        )
        val tx = onChain(
            type = TransactionType.Transfer,
            interactionAddressType = TxInfo.InteractionAddressType.User(USER_ADDRESS),
        )

        // Act
        val header = converter.convert(tx).header

        // Assert
        assertThat(header.title).isEqualTo(resourceReference(R.string.common_transferred))
    }

    @Test
    fun `GIVEN incoming Transfer from an address owned only on another network WHEN convert THEN received title`() {
        // Arrange — the address is owned, but on bitcoin, not the viewed ethereum currency, so it is not "own" here.
        val converter = dispatcher(
            lookup = lookupOf(bitcoin.network.id.rawId to mapOf(USER_ADDRESS to ownAccount)),
        )
        val tx = onChain(
            type = TransactionType.Transfer,
            interactionAddressType = TxInfo.InteractionAddressType.User(USER_ADDRESS),
        )

        // Act
        val header = converter.convert(tx).header

        // Assert
        assertThat(header.title).isEqualTo(resourceReference(R.string.common_received))
    }

    // endregion

    // region Refunded express swap

    @Test
    fun `GIVEN refunded express swap with resolved refund token WHEN convert THEN refunded-in banner with link`() {
        // Arrange
        var learnMoreClicked = false
        val refundConverter = refundConverter(onLearnMore = { learnMoreClicked = true })

        // Act
        val result = refundConverter.convert(refundedSwap()) as TxHistoryDetailsUM.TwoAssets

        // Assert — the subtitle's trailing "Learn more" is a styled reference carrying a lambda, so the subtitle is
        // nulled out for the whole-object comparison and its parts are checked apart.
        val banner = requireNotNull(result.statusBanner)
        assertThat(banner.copy(subtitle = null)).isEqualTo(
            TxHistoryDetailsUM.StatusBannerUM(
                style = TxHistoryDetailsUM.StatusBannerUM.Style.Refunded,
                title = resourceReference(
                    id = R.string.express_exchange_notification_refunded_in_title,
                    formatArgs = wrappedList(bitcoin.symbol),
                ),
                isLoading = false,
            ),
        )
        assertThat(banner.subtitle).isInstanceOf(TextReference.Combined::class.java)
        val subtitle = banner.subtitle as TextReference.Combined
        assertThat(subtitle.refs.data.first()).isEqualTo(
            resourceReference(
                id = R.string.express_exchange_notification_refunded_in_text,
                formatArgs = wrappedList(bitcoin.symbol, bitcoin.network.name),
            ),
        )
        val link = subtitle.refs.data.last() as TextReference.StyledRes
        assertThat(link.id).isEqualTo(R.string.common_learn_more)
        link.onClick?.invoke()
        assertThat(learnMoreClicked).isTrue()
    }

    @Test
    fun `GIVEN refunded express swap with resolved refund token WHEN convert THEN go-to-token button with the token`() {
        // Arrange
        val goToTokenClicks = mutableListOf<CryptoCurrency>()
        val refundConverter = refundConverter(onGoToToken = goToTokenClicks::add)

        // Act
        val result = refundConverter.convert(refundedSwap()) as TxHistoryDetailsUM.TwoAssets

        // Assert
        val button = result.providerButton
        assertThat(button?.text).isEqualTo(resourceReference(R.string.common_go_to_token))
        button?.onClick?.invoke()
        assertThat(goToTokenClicks).containsExactly(bitcoin)
    }

    @Test
    fun `GIVEN refunded express swap without refund token WHEN convert THEN fallback refunded banner and no button`() {
        // Act — the refund token is unresolved (e.g. offline / not a bridge deal), even though a provider url exists.
        val result = dispatcher().convert(
            expressSwap(status = ExpressExchangeStatus.Refunded, externalTxUrl = EXTERNAL_URL),
        ) as TxHistoryDetailsUM.TwoAssets

        // Assert
        assertThat(result.statusBanner).isEqualTo(
            TxHistoryDetailsUM.StatusBannerUM(
                style = TxHistoryDetailsUM.StatusBannerUM.Style.Refunded,
                title = resourceReference(R.string.express_exchange_status_refunded),
                isLoading = false,
            ),
        )
        assertThat(result.providerButton).isNull()
    }

    @Test
    fun `GIVEN finished express swap with resolved refund token WHEN convert THEN refund banner not applied`() {
        // Act — a stale refund resolution must not leak into non-refunded terminals.
        val result = refundConverter().convert(refundedSwap(status = ExpressExchangeStatus.Finished))
            as TxHistoryDetailsUM.TwoAssets

        // Assert
        assertThat(result.statusBanner?.style).isEqualTo(TxHistoryDetailsUM.StatusBannerUM.Style.Success)
        assertThat(result.providerButton).isNull()
    }

    // endregion

    private fun dispatcher(
        onCopyTxId: (() -> Unit)? = null,
        shareText: TextReference? = null,
        onShare: (String) -> Unit = {},
        onExplore: (() -> Unit)? = null,
        lookup: TxHistoryLookupContext = lookupOf(),
        isBalanceHidden: Boolean = false,
        onAddContact: (() -> Unit)? = null,
    ) = TxHistoryInfoToTxHistoryDetailsUMConverter(
        currency = currency,
        onCopyAddress = copiedAddresses::add,
        onGoToProvider = openedUrls::add,
        isBalanceHidden = isBalanceHidden,
        onCopyTxId = onCopyTxId,
        shareText = shareText,
        onShare = onShare,
        onExplore = onExplore,
        lookup = lookup,
        onAddContact = onAddContact,
    )

    private fun TxHistoryDetailsUM.MenuItemUM.clickDirect() {
        (action as TxHistoryDetailsUM.MenuItemUM.Action.Direct).onClick()
    }

    /** Converter with the refund callbacks wired. */
    private fun refundConverter(
        onLearnMore: () -> Unit = {},
        onGoToToken: (CryptoCurrency) -> Unit = {},
    ) = TxHistoryInfoToTxHistoryDetailsUMConverter(
        currency = currency,
        onCopyAddress = copiedAddresses::add,
        onGoToProvider = openedUrls::add,
        isBalanceHidden = false,
        onLearnMoreAboutRefundsClick = onLearnMore,
        onGoToRefundedTokenClick = onGoToToken,
    )

    /** A swap carrying a resolved refund token — the shape that surfaces the "Refunded in {token}" terminal. */
    private fun refundedSwap(status: ExpressExchangeStatus = ExpressExchangeStatus.Refunded) = expressSwap(
        status = status,
        refundCurrency = bitcoin,
    )
}