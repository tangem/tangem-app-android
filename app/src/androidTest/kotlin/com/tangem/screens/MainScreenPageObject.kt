package com.tangem.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import com.tangem.common.BaseTestCase
import com.tangem.common.extensions.displayedTextsInVisualOrder
import com.tangem.common.extensions.allTexts
import com.tangem.common.extensions.firstTextForTestTag
import com.tangem.common.extensions.firstTextOrNull
import com.tangem.common.extensions.hasLazyListItemPosition
import com.tangem.common.utils.LazyListItemNode
import com.tangem.core.ui.test.*
import com.tangem.core.ui.utils.LazyListItemPositionSemantics
import com.tangem.screens.tangempay.expandTangemPayGroupIfCollapsed
import io.github.kakaocup.compose.node.element.ComposeScreen
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import io.github.kakaocup.compose.node.element.KNode
import io.github.kakaocup.compose.node.element.lazylist.KLazyListNode
import io.github.kakaocup.kakao.common.utilities.getResourceString
import kotlin.math.abs
import androidx.compose.ui.test.hasTestTag as withTestTag
import androidx.compose.ui.test.hasText as withText
import com.tangem.core.res.R as CoreResR

class MainScreenPageObject(private val semanticsProvider: SemanticsNodeInteractionsProvider) :
    ComposeScreen<MainScreenPageObject>(semanticsProvider = semanticsProvider) {

    private val lazyList = KLazyListNode(
        semanticsProvider = semanticsProvider,
        viewBuilderAction = { hasTestTag(MainScreenTestTags.SCREEN_CONTAINER) },
        itemTypeBuilder = {
            itemType(::LazyListItemNode)
        },
        positionMatcher = { position ->
            SemanticsMatcher.expectValue(
                LazyListItemPositionSemantics,
                position
            )
        }
    )

    val screenContainer: KNode = child {
        hasTestTag(MainScreenTestTags.SCREEN_CONTAINER)
    }

    val synchronizeAddressesButton: KNode = lazyList.child {
        hasText(getResourceString(CoreResR.string.common_generate_addresses))
    }

    val buyButton: KNode = child {
        hasTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_buy)))
        useUnmergedTree = true
    }

    val addFundsButton: KNode = child {
        hasTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_add_funds)))
        useUnmergedTree = true
    }

    val sendButton: KNode = child {
        hasTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_send)))
        useUnmergedTree = true
    }

    val receiveButton: KNode = child {
        hasTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_receive)))
        useUnmergedTree = true
    }

    val transferButton: KNode = child {
        hasTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_transfer)))
        useUnmergedTree = true
    }

    val swapButton: KNode = child {
        hasTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_swap)))
        useUnmergedTree = true
    }

    val walletNameText: KNode = child {
        hasTestTag(MainScreenTestTags.CARD_TITLE)
        useUnmergedTree = true
    }

    fun walletNameText(name: String): KNode = child {
        hasTestTag(MainScreenTestTags.CARD_TITLE)
        hasText(name)
        useUnmergedTree = true
    }

    val walletImage: KNode = child {
        hasTestTag(MainScreenTestTags.CARD_IMAGE)
        useUnmergedTree = true
    }

    // A half-collapsed header leaves the action buttons under the top bar, where an injected tap lands on the bar.
    fun clickActionButtonViaOnClickAction(title: String) {
        semanticsProvider.onNode(
            hasClickAction() and hasAnyAncestor(
                withTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON) and hasAnyDescendant(withText(title)),
            ),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
    }

    /**
     * Collapses the collapsing header via a touch-based swipe so that items near the bottom
     * of the lazy list fall within screen bounds before programmatic childWith scroll.
     * Required because TangemTopNavigation.Collapsing places the body at y=collapsingHeight, which
     * pushes lower list items off-screen when the header is expanded.
     */
    fun collapseHeader() {
        screenContainer {
            performTouchInput { swipeUp(startY = visibleSize.height * 0.6f, endY = visibleSize.height * 0.1f) }
        }
    }

    fun expandHeader() {
        if (isActionButtonsRowDisplayed()) return
        screenContainer {
            performTouchInput { swipeDown(startY = visibleSize.height * 0.3f, endY = visibleSize.height * 0.8f) }
        }
    }

    /** Not a drag: once collapsed, the header does not reopen from a drag on a wallet whose list is too short to scroll. */
    fun expandHeaderOf(walletName: String) {
        walletHeader(walletName).invoke {
            performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy -> scrollBy(0f, HEADER_EXPAND_DELTA_PX) }
        }
    }

    private fun walletHeader(walletName: String): KNode = child {
        hasTestTag(MainScreenTestTags.WALLET_LIST_ITEM)
        hasAnyDescendant(withText(walletName))
        useUnmergedTree = true
    }

    private fun isActionButtonsRowDisplayed(): Boolean = runCatching {
        semanticsProvider.onAllNodes(withTestTag(BaseActionButtonsBlockTestTags.ACTION_BUTTON), useUnmergedTree = true)
            .onFirst()
            .assertIsDisplayed()
    }.isSuccess

    /** Scrolls to [accountName] via ScrollToIndex semantics, not a touch swipe — a bottom-edge drag is stolen by the Markets sheet's nested scroll. The account row is clickable, so it merges its title: match the row's own text, not a descendant. */
    @OptIn(ExperimentalTestApi::class)
    fun scrollToAccount(accountName: String) {
        semanticsProvider.onNode(withTestTag(MainScreenTestTags.SCREEN_CONTAINER))
            .performScrollToNode(
                withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM) and withText(accountName),
            )
    }

    /** Like [scrollToAccount], but matches the row by a substring of its merged text, so a row that also carries a subtitle (token count, members) is found. */
    @OptIn(ExperimentalTestApi::class)
    fun scrollToAccountWithSubtitle(accountName: String) {
        semanticsProvider.onNode(withTestTag(MainScreenTestTags.SCREEN_CONTAINER))
            .performScrollToNode(
                withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM) and withText(accountName, substring = true),
            )
    }

    /** Brings the 'Synchronize addresses' button up into the clear: collapsing the header first lifts it above the Markets sheet's bottom overlap, so its tap isn't swallowed by the sheet. */
    @OptIn(ExperimentalTestApi::class)
    fun scrollToSynchronizeAddressesButton() {
        collapseHeader()
        semanticsProvider.onNode(withTestTag(MainScreenTestTags.SCREEN_CONTAINER))
            .performScrollToNode(withText(getResourceString(CoreResR.string.common_generate_addresses)))
    }

    @OptIn(ExperimentalTestApi::class)
    fun scrollToTokenList() {
        collapseHeader()
        semanticsProvider.onNode(withTestTag(MainScreenTestTags.SCREEN_CONTAINER))
            .performScrollToNode(withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM))
    }

    // Wallet pager keeps the adjacent page composed (beyondViewportPageCount=1), so the token is mounted on two pages — click the displayed copy.
    fun clickDisplayedToken(tokenName: String) {
        val matcher = withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and hasAnyDescendant(withText(tokenName))
        val nodes = semanticsProvider.onAllNodes(matcher, useUnmergedTree = true)
        for (i in 0 until nodes.fetchSemanticsNodes().size) {
            val isClicked = runCatching {
                nodes[i].assertIsDisplayed()
                nodes[i].performTouchInput { click(Offset(x = width * TOKEN_ICON_TAP_X_FRACTION, y = centerY)) }
            }.isSuccess
            if (isClicked) return
        }
        error("Token '$tokenName' is not displayed on the current wallet page")
    }

    fun clickDisplayedGetTangemPayBannerLearnMoreButton() {
        val matcher = withTestTag(BaseButtonTestTags.BUTTON) and
            hasAnyDescendant(withText(getResourceString(CoreResR.string.common_learn_more)))
        val nodes = semanticsProvider.onAllNodes(matcher, useUnmergedTree = true)
        for (i in 0 until nodes.fetchSemanticsNodes().size) {
            if (runCatching { nodes[i].assertIsDisplayed(); nodes[i].performClick() }.isSuccess) return
        }
        throw AssertionError("'Get Tangem Pay' banner is not displayed on the current wallet page")
    }

    /**
     * Switches to the previous/next wallet in the pager. A horizontal swipe is a silent no-op unless
     * the collapsing balance header is fully expanded and pinned to the top, so we retry: swipe, and
     * whenever the on-screen page doesn't change, expand the header and try again.
     */
    fun swipeToAdjacentWallet(toPrevious: Boolean) {
        val before = onScreenPageId()
        repeat(times = WALLET_SWITCH_ATTEMPTS) {
            swipeCurrentPage(toPrevious)
            val now = onScreenPageId()
            if (now != null && now != before) return
            expandCollapsingHeader()
        }
        error("Wallet page did not switch from node $before after $WALLET_SWITCH_ATTEMPTS attempts")
    }

    // The identity flips mid-animation, and a tap while the pager is still settling only stops the scroll.
    fun assertOnScreenPageSettled() {
        val left = onScreenPage()?.fetchSemanticsNode()?.positionInRoot?.x
        if (left == null || abs(left) >= 1f) throw AssertionError("Wallet pager page is not settled, left = $left")
    }

    // Expand only *after* a swipe that didn't page: if the header is already pinned, a swipe-down here
    // would trigger pull-to-refresh and un-pin it, breaking the horizontal swipe.
    private fun expandCollapsingHeader() {
        onScreenPage()?.performTouchInput {
            swipeDown(startY = visibleSize.height * 0.3f, endY = visibleSize.height * 0.8f)
        }
    }

    fun collapseOnScreenPageHeader() {
        onScreenPage()?.performTouchInput {
            swipeUp(startY = visibleSize.height * 0.6f, endY = visibleSize.height * 0.1f)
        }
    }

    fun pullToRefreshOnScreenPage() {
        checkNotNull(onScreenPage()) { "No wallet page is on screen" }.performTouchInput {
            swipeDown(startY = 0f, endY = visibleSize.height.toFloat() * 6f, durationMillis = 800)
        }
    }

    fun clickOnScreenAccountSection(accountName: String) {
        val matcher = withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM) and hasAnyDescendant(withText(accountName))
        checkNotNull(onScreenPageChild(matcher)) { "Account '$accountName' is not on the on-screen wallet page" }
            .performClick()
    }

    // Account names vary per wallet, so the E2E reveal expands accounts positionally rather than by name.
    fun accountSectionCount(): Int =
        semanticsProvider.onAllNodes(withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM), useUnmergedTree = true)
            .fetchSemanticsNodes().size

    fun expandAccountSection(index: Int) {
        semanticsProvider.onAllNodes(withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM), useUnmergedTree = true)[index]
            .performClick()
    }

    fun clickOnScreenTangemPayTile() {
        semanticsProvider.expandTangemPayGroupIfCollapsed()
        checkNotNull(onScreenPageChild(withTestTag(TangemPayTestTags.MAIN_SCREEN_TILE))) {
            "Tangem Pay tile is not on the on-screen wallet page"
        }.performClick()
    }

    fun isTokenOnScreenPage(tokenName: String): Boolean = onScreenTokenRow(tokenName) != null

    fun hasTokenRowsOnScreenPage(): Boolean = onScreenPageChild(
        withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and
            hasAnyDescendant(withTestTag(TokenElementsTestTags.TOKEN_TITLE)) and
            hasAnyDescendant(withTestTag(TokenElementsTestTags.TOKEN_FIAT_AMOUNT))
    ) != null

    fun onScreenTokenCryptoAmount(tokenName: String): String? =
        onScreenTokenRow(tokenName)?.fetchSemanticsNode()?.firstTextForTestTag(TokenElementsTestTags.TOKEN_CRYPTO_AMOUNT)

    // A row below the screen edge has zero clipped bounds, so its unclipped position decides the page.
    private fun onScreenTokenRow(tokenName: String): SemanticsNodeInteraction? {
        val page = onScreenPage()?.fetchSemanticsNode()?.boundsInRoot ?: return null
        val matcher = withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and hasAnyDescendant(withText(tokenName))
        val nodes = semanticsProvider.onAllNodes(matcher, useUnmergedTree = true)
        repeat(times = nodes.fetchSemanticsNodes().size) { index ->
            val centerX = runCatching {
                nodes[index].fetchSemanticsNode().let { it.positionInRoot.x + it.size.width / 2f }
            }.getOrNull()
            if (centerX != null && centerX >= page.left && centerX < page.right) return nodes[index]
        }
        return null
    }

    private fun swipeCurrentPage(toPrevious: Boolean) {
        onScreenPage()?.performTouchInput { if (toPrevious) swipeRight() else swipeLeft() }
    }

    // The page node, not its content: title and balance can change while the pager stays on the same page.
    private fun onScreenPageId(): Int? = onScreenPage()?.fetchSemanticsNode()?.id

    /**
     * The full-width pager-page container currently on-screen. The pager keeps adjacent pages composed
     * off-screen at ±pageWidth (so [assertIsDisplayed] can't tell them apart), hence selection by
     * geometry: the on-screen page is the only one whose left edge is within half a page of x=0.
     */
    private fun onScreenPage(): SemanticsNodeInteraction? =
        firstNodeMatching(withTestTag(MainScreenTestTags.SCREEN_CONTAINER), useUnmergedTree = false) {
            abs(it.left) < it.width / 2f
        }

    /** A node matching [matcher] whose centre lies within the on-screen page (skips zero-size off-screen copies). */
    private fun onScreenPageChild(matcher: SemanticsMatcher): SemanticsNodeInteraction? {
        val page = onScreenPage()?.fetchSemanticsNode()?.boundsInRoot ?: return null
        return firstNodeMatching(matcher) {
            it.width > 0f && it.height > 0f && it.center.x >= page.left && it.center.x < page.right
        }
    }

    // Single geometry primitive behind the pager helpers: the first node matching [matcher] whose
    // bounds satisfy [predicate]. Replaces the per-caller onAllNodes(...)[i] loops.
    private fun firstNodeMatching(
        matcher: SemanticsMatcher,
        useUnmergedTree: Boolean = true,
        predicate: (Rect) -> Boolean,
    ): SemanticsNodeInteraction? {
        val nodes = semanticsProvider.onAllNodes(matcher, useUnmergedTree = useUnmergedTree)
        repeat(times = nodes.fetchSemanticsNodes().size) { index ->
            val node = nodes[index]
            val matches = runCatching { predicate(node.fetchSemanticsNode().boundsInRoot) }.getOrDefault(false)
            if (matches) return node
        }
        return null
    }

    val restoringProgressText: KNode = child {
        hasTestTag(MainScreenTestTags.SYNC_PROGRESS_TEXT)
        useUnmergedTree = true
    }

    val walletImportedBanner: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.initial_wallet_sync_banner_title))
        useUnmergedTree = true
    }

    val walletImportedBannerCheckHereButton: KNode = child {
        hasAnyAncestor(withTestTag(NotificationTestTags.CONTAINER))
        hasText(getResourceString(CoreResR.string.main_manage_tokens))
        useUnmergedTree = true
    }

    @OptIn(ExperimentalTestApi::class)
    fun marketPriceBlock(): LazyListItemNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MarketPriceBlockTestTags.BLOCK)
            useUnmergedTree = true
        }
    }

    val marketPriceText: KNode = child {
        hasTestTag(MarketPriceBlockTestTags.TEXT)
        useUnmergedTree = true
    }

    val transactionsExplorerIcon: KNode = child {
        hasTestTag(TransactionHistoryBlockTestTags.EXPLORER_ICON)
        useUnmergedTree = true
    }

    val transactionsTitle: KNode = child {
        hasTestTag(TransactionHistoryBlockTestTags.TITLE_TEXT)
        hasText(getResourceString(CoreResR.string.common_transactions))
        useUnmergedTree = true
    }

    val transactionsExplorerText: KNode = child {
        hasTestTag(TransactionHistoryBlockTestTags.EXPLORER_TEXT)
        hasText(getResourceString(CoreResR.string.common_explorer))
        useUnmergedTree = true
    }

    val emptyTransactionBlock: KNode = child {
        hasTestTag(EmptyTransactionBlockTestTags.BLOCK)
    }

    val emptyTransactionBlockIcon: KNode = child {
        hasTestTag(EmptyTransactionBlockTestTags.ICON)
    }

    val emptyTransactionBlockText: KNode = child {
        hasTestTag(EmptyTransactionBlockTestTags.TEXT)
    }

    val emptyTransactionBlockExploreButton: KNode = child {
        hasTestTag(EmptyTransactionBlockTestTags.EXPLORE_BUTTON)
    }

    val notificationContainer: KNode = child {
        hasTestTag(NotificationTestTags.CONTAINER)
        useUnmergedTree = true
    }

    val getTangemPayBanner: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.tangempay_onboarding_banner_title))
        useUnmergedTree = true
    }

    // The banner's buttons carry no tag of their own, and no matcher binds one to its own banner, so the
    // CTA is told apart by its label — sound while no other Main banner offers a 'Learn more'.
    val getTangemPayBannerLearnMoreButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_learn_more)))
        useUnmergedTree = true
    }

    val getTangemPayBannerLaterButton: KNode = child {
        hasTestTag(BaseButtonTestTags.BUTTON)
        hasAnyDescendant(withText(getResourceString(CoreResR.string.common_later)))
        hasAnyAncestor(
            withTestTag(NotificationTestTags.CONTAINER) and androidx.compose.ui.test.hasAnyDescendant(
                withText(getResourceString(CoreResR.string.tangempay_onboarding_banner_title))
            )
        )
        useUnmergedTree = true
    }

    val promoBannerButton: KNode = child {
        hasText(getResourceString(CoreResR.string.wallet_promo_banner_button_title))
        hasClickAction()
    }

    val promoBannerTitle: KNode = child {
        hasText(getResourceString(CoreResR.string.wallet_promo_banner_title))
    }

    val devCardNotificationIcon: KNode = child {
        hasAnySibling(withText(getResourceString(CoreResR.string.warning_developer_card_title)))
        hasTestTag(NotificationTestTags.ICON)
        useUnmergedTree = true
    }

    val devCardNotificationTitle: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.warning_developer_card_title))
        useUnmergedTree = true
    }

    val devCardNotificationMessage: KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(getResourceString(CoreResR.string.warning_developer_card_message))
        useUnmergedTree = true
    }

    val missingAddressNotificationIcon: KNode = child {
        hasAnySibling(withText(getResourceString(CoreResR.string.warning_missing_derivation_title)))
        hasTestTag(NotificationTestTags.ICON)
        useUnmergedTree = true
    }

    val missingAddressNotificationTitle: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.warning_missing_derivation_title))
        useUnmergedTree = true
    }

    // The message is pluralised over the underived-network count, which varies by card.
    val missingAddressNotificationMessage: KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasAnyAncestor(
            withTestTag(NotificationTestTags.CONTAINER)
                .and(
                    androidx.compose.ui.test.hasAnyDescendant(
                        withText(getResourceString(CoreResR.string.warning_missing_derivation_title))
                    )
                )
        )
        useUnmergedTree = true
    }

    val lowSignaturesNotificationTitle: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.warning_low_signatures_title))
        useUnmergedTree = true
    }

    fun lowSignaturesNotificationMessage(remainingSignatures: Int): KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(getResourceString(CoreResR.string.warning_low_signatures_message, remainingSignatures.toString()))
        useUnmergedTree = true
    }

    val rateAppNotificationTitle: KNode = child {
        hasTestTag(NotificationTestTags.TITLE)
        hasText(getResourceString(CoreResR.string.warning_rate_app_title))
        useUnmergedTree = true
    }

    val rateAppNotificationMessage: KNode = child {
        hasTestTag(NotificationTestTags.MESSAGE)
        hasText(getResourceString(CoreResR.string.warning_rate_app_message))
        useUnmergedTree = true
    }

    val rateAppCouldBeBetterButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.warning_button_could_be_better))
        useUnmergedTree = true
    }

    val rateAppLikeItButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.warning_button_like_it))
        useUnmergedTree = true
    }

    val totalBalanceContainer: KNode = child {
        hasTestTag(MainScreenTestTags.WALLET_LIST_ITEM)
    }

    val totalBalanceShimmer: KNode = child {
        hasTestTag(MainScreenTestTags.WALLET_BALANCE_SHIMMER)
        useUnmergedTree = true
    }

    val totalBalanceMenuRenameWallet: KNode = child {
        hasTestTag(MainScreenTestTags.TOTAL_BALANCE_MENU_ITEM)
        hasText(getResourceString(CoreResR.string.common_rename))
    }

    val totalBalanceMenuDeleteWallet: KNode = child {
        hasTestTag(MainScreenTestTags.TOTAL_BALANCE_MENU_ITEM)
        hasText(getResourceString(CoreResR.string.common_delete))
    }

    val totalBalanceText: KNode = child {
        hasAnyAncestor(withTestTag(MainScreenTestTags.WALLET_BALANCE))
        addSemanticsMatcher(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
    }

    val notificationYesButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.common_yes))
        useUnmergedTree = true
    }

    val notificationNoButton: KNode = child {
        hasTestTag(BaseButtonTestTags.TEXT)
        hasText(getResourceString(CoreResR.string.common_no))
        useUnmergedTree = true
    }

    val snackbarCopiedAddressMessage: KNode = child {
        hasText(getResourceString(CoreResR.string.wallet_notification_address_copied))
    }

    val addAndManageButtonNode: KNode = child {
        hasTestTag(MainScreenTestTags.ADD_AND_MANAGE_BUTTON)
        useUnmergedTree = true
    }

    /**
     * Empty-tokens placeholder shown under an expanded account that has no tokens.
     */
    val emptyAccountTokensPlaceholder: KNode = child {
        hasTestTag(MainScreenTestTags.EMPTY_TOKENS_PLACEHOLDER)
        useUnmergedTree = true
    }

    /**
     * 'Add tokens' button inside the empty-account placeholder. Click opens manage tokens for that account.
     */
    val emptyAccountAddTokensButton: KNode = child {
        hasTestTag(MainScreenTestTags.EMPTY_TOKENS_ADD_BUTTON)
        useUnmergedTree = true
    }

    /**
     * Main account header on the main screen. Click to expand/collapse its tokens list.
     */
    fun mainAccount(): LazyListItemNode = accountWithName(getResourceString(CoreResR.string.account_main_account_title))

    /**
     * Account header on the main screen, located by its visible name. Click to expand/collapse its tokens list.
     * The account's title text lives on a descendant of the test-tagged node, so we match by descendant.
     */
    @OptIn(ExperimentalTestApi::class)
    fun accountWithName(name: String): LazyListItemNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasAnyDescendant(withText(name))
            useUnmergedTree = true
        }
    }

    @OptIn(ExperimentalTestApi::class)
    fun tokenRowWithTitle(tokenTitle: String): LazyListItemNode {
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasText(tokenTitle)
            useUnmergedTree = true
        }
    }

    /**
     * 'Earn' APY/APR badge shown on a token row (staking or yield-supply indicator). Present only
     * when the token has an earn rate to display.
     */
    @OptIn(ExperimentalTestApi::class)
    fun tokenEarnApyBadge(tokenTitle: String): KNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasText(tokenTitle)
            useUnmergedTree = true
        }.child<KNode> {
            hasTestTag(TokenElementsTestTags.TOKEN_EARN_APY_BADGE)
            useUnmergedTree = true
        }.child<KNode> {
            addSemanticsMatcher(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            useUnmergedTree = true
        }
    }

    /**
     * Fiat-amount text of a token row (the balance shown on the top-right of the row). The tagged
     * container is a plain Row that merges into the clickable row, so we read its inner balance
     * Text node from the unmerged tree.
     */
    @OptIn(ExperimentalTestApi::class)
    fun tokenFiatAmountText(tokenTitle: String): KNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasText(tokenTitle)
            useUnmergedTree = true
        }.child<KNode> {
            hasTestTag(TokenElementsTestTags.TOKEN_FIAT_AMOUNT)
            useUnmergedTree = true
        }.child<KNode> {
            addSemanticsMatcher(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
            useUnmergedTree = true
        }
    }

    /**
     * Find token list item with title and address
     */
    @OptIn(ExperimentalTestApi::class)
    fun tokenWithTitleAndAddress(tokenTitle: String): KNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasText(tokenTitle)
            useUnmergedTree = true
        }.child<KNode> {
            hasTestTag(TokenElementsTestTags.TOKEN_FIAT_AMOUNT)
            useUnmergedTree = true
        }
    }

    // The custom-derivation badge renders a beat after the row (it waits on the derivation/balance load)
    // and the wallet pager mounts the row on two pages, so scroll the on-screen page to the token first
    // (the row can sit below the fold) and then assert the badge on the on-screen copy. performScrollToNode
    // walks the merged tree, where a clickable token row carries its title as its own text, so match that.
    @OptIn(ExperimentalTestApi::class)
    fun assertTokenCustomDerivationIconDisplayed(tokenTitle: String) {
        runCatching {
            checkNotNull(onScreenPage()) { "No wallet page is on screen" }
                .performScrollToNode(
                    withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and withText(tokenTitle, substring = true),
                )
        }
        val icon = onScreenPageChild(
            withTestTag(TokenElementsTestTags.TOKEN_CUSTOM_DERIVATION_ICON) and
                hasAnyAncestor(withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and hasAnyDescendant(withText(tokenTitle))),
        )
        if (icon == null || runCatching { icon.assertIsDisplayed() }.isFailure) {
            throw AssertionError("Custom derivation icon for '$tokenTitle' is not displayed on the main screen")
        }
    }

    @OptIn(ExperimentalTestApi::class)
    fun addAndManageButton(): KNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.ADD_AND_MANAGE_BUTTON)
        }.child<KNode> {
            hasText(getResourceString(CoreResR.string.main_add_and_manage_tokens))
            useUnmergedTree = true
        }
    }

    val addAndManageButtonWithoutLazySearch: KNode = child {
        hasTestTag(MainScreenTestTags.ADD_AND_MANAGE_BUTTON)
        hasText(getResourceString(CoreResR.string.main_add_and_manage_tokens))
        useUnmergedTree = true
    }

    /** Collapses the header, scrolls to and clicks the 'Add & manage' button on the on-screen wallet page. */
    @OptIn(ExperimentalTestApi::class)
    fun clickDisplayedAddAndManageButton() {
        val container = onScreenPage() ?: error("No on-screen wallet page found")
        // Best-effort: the button is a footer outside the scrollable list, so performScrollToNode can
        // throw when it's already visible — that must not abort the click below.
        runCatching {
            container.performTouchInput {
                swipeUp(startY = visibleSize.height * 0.6f, endY = visibleSize.height * 0.1f)
            }
            container.performScrollToNode(withTestTag(MainScreenTestTags.ADD_AND_MANAGE_BUTTON))
        }
        val button = onScreenPageChild(withTestTag(MainScreenTestTags.ADD_AND_MANAGE_BUTTON))
            ?: error("'Add & manage' button is not displayed on the current wallet page")
        button.performClick()
    }

    val searchThroughMarketPlaceholder: KNode = child {
        hasText(getResourceString(CoreResR.string.markets_search_title_placeholder))
        useUnmergedTree = true
    }

    /**
     * Tap target that raises the markets sheet. The shtorka drags instead of clicking, so it tags its
     * search bar, which raises the sheet with the keyboard up.
     */
    val marketsSheetDragHandle: KNode = child {
        hasTestTag(MainScreenTestTags.MARKETS_SHEET_EXPAND_AREA)
        useUnmergedTree = true
    }

    /**
     * The 'NFT collections' row on Main, shown once NFT is enabled in wallet settings. Gated on the click
     * action: the row is also composed while the collections are still loading, and taps are dropped there.
     */
    val nftBlock: KNode = lazyList.child {
        hasTestTag(MainScreenTestTags.NFT_BLOCK)
        hasClickAction()
    }

    @OptIn(ExperimentalTestApi::class)
    fun scrollToNFTBlock() {
        collapseHeader()
        semanticsProvider.onNode(withTestTag(MainScreenTestTags.SCREEN_CONTAINER))
            .performScrollToNode(withTestTag(MainScreenTestTags.NFT_BLOCK))
    }

    // The grouped network header is a TOKEN_LIST_ITEM whose own text is the network name, and the wallet
    // pager keeps the adjacent page composed. Scroll the on-screen page's list to the header (it can sit
    // above the fold after returning from Organize) and assert the on-screen copy is displayed.
    @OptIn(ExperimentalTestApi::class)
    fun assertNetworkGroupTitleDisplayed(tokenNetwork: String) {
        val page = onScreenPage() ?: throw AssertionError("No wallet page is on screen")
        val header = withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and withText(tokenNetwork, substring = true)
        val displayed = runCatching {
            page.performScrollToNode(header)
            checkNotNull(onScreenPageChild(header)).assertIsDisplayed()
        }.isSuccess
        if (!displayed) {
            throw AssertionError("Network group '$tokenNetwork' is not displayed on the main screen")
        }
    }

    // Absence is confirmed only by a verified no-match while scrolling the on-screen page's full lazy list:
    // performScrollToNode throws a "no node found" AssertionError when the header is nowhere in the
    // scrollable, which is the single outcome we accept as absence. Any other failure (no scroll action,
    // stale node, Compose sync error) is not a verified absence, so it propagates and flakySafely retries
    // rather than passing a false 'not displayed'. A missing page is not absence either, so require one.
    @OptIn(ExperimentalTestApi::class)
    fun assertNetworkGroupTitleNotDisplayed(tokenNetwork: String) {
        val page = onScreenPage() ?: throw AssertionError("No wallet page is on screen")
        val header = withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and withText(tokenNetwork, substring = true)
        val present = try {
            page.performScrollToNode(header)
            true
        } catch (e: AssertionError) {
            if (e.message?.contains("No node found", ignoreCase = true) != true) throw e
            false
        }
        if (present) {
            throw AssertionError("Network group '$tokenNetwork' is still present on the main screen")
        }
    }

    @OptIn(ExperimentalTestApi::class)
    fun tokenWithTitleAndPosition(tokenTitle: String, index: Int): KNode {
        collapseHeader()
        return lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasText(tokenTitle)
            hasLazyListItemPosition(index)
            useUnmergedTree = true
        }.child<KNode> {
            hasTestTag(TokenElementsTestTags.TOKEN_TITLE)
            useUnmergedTree = true
        }
    }

    /**
     * Account row on the main screen. Tappable — click to expand/collapse its tokens.
     */
    @OptIn(ExperimentalTestApi::class)
    fun findAccountSectionByName(accountName: String): KNode {
        return lazyList.child {
            hasTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM)
            hasAnyDescendant(withText(accountName))
            useUnmergedTree = true
        }
    }

    /** Counts account rows composed on Main, including a row still under shimmer, which has no title to match by name. */
    fun accountSectionsCount(): Int =
        semanticsProvider.onAllNodes(withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .size

    fun findAccountSectionByNameAndDescription(accountName: String, description: String): KNode {
        return lazyList.child {
            hasTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM)
            hasAnyDescendant(withText(accountName))
            hasAnyDescendant(withText(description))
            useUnmergedTree = true
        }
    }

    /**
     * Scrolls the account row into view and collapses the top bar so the account's tokens (or the
     * empty placeholder) land within screen bounds after expansion. Click via [findAccountSectionByName].
     */
    @OptIn(ExperimentalTestApi::class)
    fun scrollToAccountSection(accountName: String) {
        collapseHeader()
        lazyList.childWith<LazyListItemNode> {
            hasTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM)
            hasAnyDescendant(withText(accountName))
            useUnmergedTree = true
        }
    }

    /**
     * Find a token row on the main screen by token name. Tokens belonging to collapsed accounts
     * are hidden from the semantics tree, so expanding a single account before calling this
     * effectively scopes the lookup to that account's tokens.
     */
    @OptIn(ExperimentalTestApi::class)
    fun findTokenInAnyAccountByName(tokenName: String): KNode {
        return lazyList.child {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasAnyDescendant(withText(tokenName))
            useUnmergedTree = true
        }
    }

    /**
     * The token's fiat amount, located by its row in any account and WITHOUT collapsing the header. Unlike
     * [tokenFiatAmountText], this never swipes: the collapse swipe is stolen by the Markets sheet when its peek
     * is on screen and re-opens Markets, hiding the token. Use it once the token is already revealed on Main.
     */
    @OptIn(ExperimentalTestApi::class)
    fun tokenFiatAmountInAnyAccount(tokenName: String): KNode {
        return findTokenInAnyAccountByName(tokenName)
            .child<KNode> {
                hasTestTag(TokenElementsTestTags.TOKEN_FIAT_AMOUNT)
                useUnmergedTree = true
            }.child<KNode> {
                addSemanticsMatcher(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                useUnmergedTree = true
            }
    }

    /**
     * Account names shown on the main screen, in order (index 0 = first/main account). The name is the first
     * text of each account row (it precedes the balance in the header).
     */
    @OptIn(ExperimentalTestApi::class)
    fun accountTitles(): List<String> =
        semanticsProvider.onAllNodes(withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .mapNotNull { it.firstTextOrNull() }

    // The token row of [tokenName] that belongs to [accountName], found positionally: account headers and
    // token rows are flat siblings on the main list, so a token can't be matched as a descendant of its
    // account. Walk headers and rows top-to-bottom and return the first token row after the target header
    // (before the next one). Needed when the same token exists in several accounts.
    @OptIn(ExperimentalTestApi::class)
    private fun accountTokenNode(accountName: String, tokenName: String): SemanticsNode? {
        val nodes = semanticsProvider.onAllNodes(
            withTestTag(MainScreenTestTags.ACCOUNT_LIST_ITEM) or withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }
        var inTargetAccount = false
        for (node in nodes) {
            when (node.config.getOrNull(SemanticsProperties.TestTag)) {
                MainScreenTestTags.ACCOUNT_LIST_ITEM -> inTargetAccount = node.allTexts().any { it == accountName }
                MainScreenTestTags.TOKEN_LIST_ITEM ->
                    if (inTargetAccount && node.allTexts().any { it == tokenName }) return node
            }
        }
        return null
    }

    fun isTokenInAccountOnScreen(accountName: String, tokenName: String): Boolean =
        accountTokenNode(accountName, tokenName) != null

    fun tokenCryptoAmountInAccount(accountName: String, tokenName: String): String? =
        accountTokenNode(accountName, tokenName)?.firstTextForTestTag(TokenElementsTestTags.TOKEN_CRYPTO_AMOUNT)

    @OptIn(ExperimentalTestApi::class)
    fun clickTokenInAccount(accountName: String, tokenName: String) {
        val target = checkNotNull(accountTokenNode(accountName, tokenName)) {
            "'$tokenName' is not shown in account '$accountName'"
        }
        val candidates = semanticsProvider.onAllNodes(
            withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM) and hasAnyDescendant(withText(tokenName)),
            useUnmergedTree = true,
        )
        for (index in 0 until candidates.fetchSemanticsNodes().size) {
            if (candidates[index].fetchSemanticsNode().boundsInRoot == target.boundsInRoot) {
                candidates[index].performClick()
                return
            }
        }
        error("Could not click '$tokenName' in account '$accountName'")
    }

    fun KNode.assertIsUnreachable() {
        this {
            hasAnyAncestor(withText(getResourceString(CoreResR.string.common_unreachable)))
            assertIsDisplayed()
        }
    }

    /**
     * This assertion is required to properly verify the token's absence in the semantic tree.
     * Tests will fail if assertIsNotDisplayed() or assertDoesNotExist() are used instead.
     */
    fun assertTokenDoesNotExist(tokenTitle: String) {
        lazyList.child<KNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasAnyDescendant(withText(tokenTitle))
            useUnmergedTree = true
        }.assertDoesNotExist()
    }

    fun assertTokensCount(expectedCount: Int) {
        semanticsProvider
            .onAllNodes(withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM), useUnmergedTree = true)
            .assertCountEquals(expectedCount)
    }

    fun assertTokenExists(tokenTitle: String) {
        lazyList.child<KNode> {
            hasTestTag(MainScreenTestTags.TOKEN_LIST_ITEM)
            hasAnyDescendant(withText(tokenTitle))
            useUnmergedTree = true
        }.assertIsDisplayed()
    }

    /**
     * Token titles displayed on the current wallet page, in visual order. Reads the
     * [TokenElementsTestTags.TOKEN_TITLE] rows so network group headers (which share the
     * TOKEN_LIST_ITEM tag) are excluded, keeping the result symmetric with the 'Organize tokens' reader.
     */
    fun getDisplayedTokenTitles(): List<String> =
        semanticsProvider.onAllNodes(
            withTestTag(TokenElementsTestTags.TOKEN_TITLE),
            useUnmergedTree = true,
        ).displayedTextsInVisualOrder()

    /**
     * (title to fiat amount) for every token row currently composed on the wallet page. A coin held on
     * several derivations renders one row per occurrence, so a title may repeat; a custom token with no
     * quote yields the dash sign as its fiat amount. Network-group header rows carry the same
     * [MainScreenTestTags.TOKEN_LIST_ITEM] tag but have no fiat amount, so they're skipped.
     *
     * onAllNodes escape hatch (same pattern as [getDisplayedTokenTitles]): the row is a merged-semantics
     * node — its title/fiat texts collapse into it, so a `childWith { hasAnyDescendant(text) }` can't reach
     * them and duplicate titles make `childWith` ambiguous. Reading the unmerged subtree per row pairs
     * title and fiat reliably.
     */
    fun getDisplayedTokenBalances(): List<Pair<String, String>> {
        collapseHeader()
        val rows = semanticsProvider.onAllNodes(withTestTag(MainScreenTestTags.TOKEN_LIST_ITEM), useUnmergedTree = true)
        val rowNodes = rows.fetchSemanticsNodes()
        return buildList {
            rowNodes.forEach { row ->
                val title = row.firstTextForTestTag(TokenElementsTestTags.TOKEN_TITLE) ?: return@forEach
                val fiatAmount = row.firstTextForTestTag(TokenElementsTestTags.TOKEN_FIAT_AMOUNT) ?: return@forEach
                add(title to fiatAmount)
            }
        }
    }

    /**
     * Asserts the token context menu (opened by a long-tap on a token row) shows every action in
     * [expectedActionIds]. When [exact] is `true` it additionally asserts the menu shows *no other* actions
     * (count matches exactly); when `false` it only checks the expected ones are present and tolerates extra
     * actions.
     *
     * The context menu renders inside a separate Popup root, i.e. NOT under [MainScreenTestTags.SCREEN_CONTAINER]
     * — that's why its rows are absent from `onMainScreen`'s subtree / a plain semantic-tree dump. So nodes are
     * matched globally via [semanticsProvider] (which spans every root, including popups) with
     * `useUnmergedTree` (each row merges its label/icon).
     *
     * Usage:
     * - [DERIVED_TOKEN_ACTIONS] with `exact = false` — a fully-derived token always exposes at least this
     *   stable subset, but the full set (e.g. 'Buy'/'Sell') varies per token/environment, so we assert
     *   presence only.
     * - [UNDERIVED_TOKEN_ACTIONS] with `exact = true` — a token without addresses exposes *only* 'Hide token',
     *   so the exact count matters.
     */
    fun assertTokenContextMenuActions(expectedActionIds: List<String>, exact: Boolean = true) {
        expectedActionIds.forEach { actionId ->
            semanticsProvider
                .onNode(withTestTag(TokenActionMenuTestTags.action(actionId)), useUnmergedTree = true)
                .assertIsDisplayed()
        }
        if (exact) {
            // Exactly the expected actions are shown — no more, no fewer.
            semanticsProvider
                .onAllNodes(withTestTag(BaseBottomSheetTestTags.ACTION_BUTTON), useUnmergedTree = true)
                .assertCountEquals(expectedActionIds.size)
        }
    }

    private companion object {
        const val WALLET_SWITCH_ATTEMPTS = 4
        const val HEADER_EXPAND_DELTA_PX = 10_000f
    }
}

/**
 * Context-menu actions a fully-derived token (with a resolved address) always exposes on the mocked
 * environment. This is a stable subset asserted for presence only (see [assertTokenContextMenuActions] with
 * `exact = false`) — the full set may additionally include environment-dependent actions like 'Buy'/'Sell'.
 */
internal val DERIVED_TOKEN_ACTIONS = listOf(
    TokenActionMenuTestTags.ANALYTICS,
    TokenActionMenuTestTags.COPY_ADDRESS,
    TokenActionMenuTestTags.RECEIVE,
    TokenActionMenuTestTags.HIDE_TOKEN,
    TokenActionMenuTestTags.SEND,
    TokenActionMenuTestTags.SWAP,
)

/** Context-menu actions expected for an underived token (no address) — only hiding is available. */
internal val UNDERIVED_TOKEN_ACTIONS = listOf(TokenActionMenuTestTags.HIDE_TOKEN)

internal fun BaseTestCase.onMainScreen(function: MainScreenPageObject.() -> Unit) =
    onComposeScreen(composeTestRule, function)

private const val TOKEN_ICON_TAP_X_FRACTION = 0.1f