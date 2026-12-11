package com.tangem.features.details.utils

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.components.block.model.BlockUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.analytics.Settings
import com.tangem.features.addressbook.AddressBookFeatureEntry
import com.tangem.features.details.entity.DetailsItemUM
import com.tangem.features.walletconnect.components.WalletConnectFeatureEntry
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import com.tangem.core.ui.R as CoreUiR

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ItemsBuilderTest {

    private val router: Router = mockk(relaxUnitFun = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private val itemsBuilder = ItemsBuilder(
        router = router,
        analyticsEventHandler = analyticsEventHandler,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(router, analyticsEventHandler)
    }

    @Test
    fun `GIVEN walletConnect available WHEN buildAll THEN combined block with both items`() {
        // Act
        val result = buildAll(isWalletConnectAvailable = true)

        // Assert
        assertThat(result.map { it.id }).containsExactly(
            "wallet_connect_address_book",
            "user_wallet_list",
            "shop",
            "settings",
            "support",
        ).inOrder()

        val block = result.first() as DetailsItemUM.WalletActionBlock
        assertThat(block.items.map { it::class.java }).containsExactly(
            DetailsItemUM.WalletActionBlock.Item.WalletConnect::class.java,
            DetailsItemUM.WalletActionBlock.Item.AddressBook::class.java,
        ).inOrder()
    }

    @Test
    fun `GIVEN walletConnect unavailable WHEN buildAll THEN combined block with addressBook only`() {
        // Act
        val result = buildAll(isWalletConnectAvailable = false)

        // Assert
        assertThat(result.map { it.id }).containsExactly(
            "wallet_connect_address_book",
            "user_wallet_list",
            "shop",
            "settings",
            "support",
        ).inOrder()

        val block = result.first() as DetailsItemUM.WalletActionBlock
        assertThat(block.items.map { it::class.java }).containsExactly(
            DetailsItemUM.WalletActionBlock.Item.AddressBook::class.java,
        )
    }

    @Test
    fun `GIVEN combined block walletConnect item WHEN clicked THEN router pushes WalletConnectSessions`() {
        // Arrange
        val result = buildAll(isWalletConnectAvailable = true)
        val block = result.first() as DetailsItemUM.WalletActionBlock
        val walletConnect = block.items
            .filterIsInstance<DetailsItemUM.WalletActionBlock.Item.WalletConnect>()
            .single()

        // Act
        walletConnect.onClick()

        // Assert
        verify(exactly = 1) { router.push(route = WalletConnectFeatureEntry(USER_WALLET_ID), onComplete = any()) }
    }

    @Test
    fun `GIVEN walletConnect item WHEN clicked THEN connections button event is sent`() {
        // Arrange
        val block = buildAll(isWalletConnectAvailable = true).first() as DetailsItemUM.WalletActionBlock
        val walletConnect = block.items
            .filterIsInstance<DetailsItemUM.WalletActionBlock.Item.WalletConnect>()
            .single()

        // Act
        walletConnect.onClick()

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(Settings.ButtonConnections()) }
    }

    @Test
    fun `GIVEN combined block addressBook item WHEN clicked THEN router pushes AddressBook`() {
        // Arrange
        val result = buildAll(isWalletConnectAvailable = true)
        val block = result.first() as DetailsItemUM.WalletActionBlock
        val addressBook = block.items
            .filterIsInstance<DetailsItemUM.WalletActionBlock.Item.AddressBook>()
            .single()

        // Act
        addressBook.onClick()

        // Assert
        verify(exactly = 1) { router.push(route = AddressBookFeatureEntry(), onComplete = any()) }
    }

    @Test
    fun `GIVEN any flags WHEN buildAll THEN unconditional blocks are always present`() {
        // Act — most restrictive combination: nothing optional is added
        val result = buildAll(isWalletConnectAvailable = false)

        // Assert
        assertThat(result.map { it.id }).containsAtLeast(
            "user_wallet_list",
            "shop",
            "settings",
            "support",
        )
        assertThat(result.filterIsInstance<DetailsItemUM.UserWalletList>()).hasSize(1)

        val shop = result.single { it.id == "shop" } as DetailsItemUM.Basic
        assertThat(shop.items.map { it.id }).containsExactly("buy_tangem_wallet")

        val support = result.single { it.id == "support" } as DetailsItemUM.Basic
        assertThat(support.items.map { it.id }).containsExactly("contact_support", "disclaimer").inOrder()
    }

    @Test
    fun `GIVEN shop block WHEN addTangemPayItem THEN tangem pay item appended to shop only`() {
        // Arrange
        val onClick: () -> Unit = {}
        val items: ImmutableList<DetailsItemUM> = persistentListOf(
            basicBlock(id = "shop", itemIds = listOf("buy_tangem_wallet")),
            basicBlock(id = "settings", itemIds = listOf("app_settings")),
        )

        // Act
        val result = itemsBuilder.addTangemPayItem(items = items, onClick = onClick)

        // Assert
        val shop = result.single { it.id == "shop" } as DetailsItemUM.Basic
        assertThat(shop.items.map { it.id }).containsExactly("buy_tangem_wallet", "get_tangem_pay").inOrder()

        val settings = result.single { it.id == "settings" } as DetailsItemUM.Basic
        assertThat(settings.items.map { it.id }).containsExactly("app_settings")
    }

    @Test
    fun `GIVEN shop block with tangem pay item WHEN addTangemPayItem THEN item not duplicated`() {
        // Arrange
        val items: ImmutableList<DetailsItemUM> = persistentListOf(
            basicBlock(id = "shop", itemIds = listOf("buy_tangem_wallet", "get_tangem_pay")),
        )

        // Act
        val result = itemsBuilder.addTangemPayItem(items = items, onClick = {})

        // Assert
        val shop = result.single { it.id == "shop" } as DetailsItemUM.Basic
        assertThat(shop.items.map { it.id }).containsExactly("buy_tangem_wallet", "get_tangem_pay").inOrder()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun hasTangemPayItem(model: HasTangemPayItemModel) {
        // Act
        val actual = itemsBuilder.hasTangemPayItem(items = persistentListOf(basicBlock(id = "shop", model.itemIds)))

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN shop block with tangem pay item WHEN removeTangemPayItem THEN item removed from shop only`() {
        // Arrange
        val items: ImmutableList<DetailsItemUM> = persistentListOf(
            basicBlock(id = "shop", itemIds = listOf("buy_tangem_wallet", "get_tangem_pay")),
            basicBlock(id = "settings", itemIds = listOf("app_settings")),
        )

        // Act
        val result = itemsBuilder.removeTangemPayItem(items = items)

        // Assert
        val shop = result.single { it.id == "shop" } as DetailsItemUM.Basic
        assertThat(shop.items.map { it.id }).containsExactly("buy_tangem_wallet")

        val settings = result.single { it.id == "settings" } as DetailsItemUM.Basic
        assertThat(settings.items.map { it.id }).containsExactly("app_settings")
    }

    @Test
    fun `GIVEN connections row WHEN availability disabled THEN row is disabled with given callback`() {
        // Arrange
        var disabledClicks = 0
        val items = buildAll(isWalletConnectAvailable = true)

        // Act
        val result = itemsBuilder.updateConnectionsAvailability(
            items = items,
            isDisabled = true,
            onDisabledClick = { disabledClicks++ },
        )

        // Assert
        val connections = (result.first() as DetailsItemUM.WalletActionBlock)
            .items
            .filterIsInstance<DetailsItemUM.WalletActionBlock.Item.WalletConnect>()
            .single()
        assertThat(connections.isDisabled).isTrue()
        connections.onDisabledClick()
        assertThat(disabledClicks).isEqualTo(1)
    }

    @Test
    fun `GIVEN disabled connections row WHEN availability enabled THEN row is enabled and keeps navigation`() {
        // Arrange
        val disabled = itemsBuilder.updateConnectionsAvailability(
            items = buildAll(isWalletConnectAvailable = true),
            isDisabled = true,
            onDisabledClick = {},
        )

        // Act
        val result = itemsBuilder.updateConnectionsAvailability(
            items = disabled,
            isDisabled = false,
            onDisabledClick = {},
        )

        // Assert
        val connections = (result.first() as DetailsItemUM.WalletActionBlock)
            .items
            .filterIsInstance<DetailsItemUM.WalletActionBlock.Item.WalletConnect>()
            .single()
        assertThat(connections.isDisabled).isFalse()
        connections.onClick()
        verify(exactly = 1) { router.push(route = WalletConnectFeatureEntry(USER_WALLET_ID), onComplete = any()) }
    }

    @Test
    fun `GIVEN walletConnect unavailable WHEN availability updated THEN address book row is untouched`() {
        // Arrange
        val items = buildAll(isWalletConnectAvailable = false)

        // Act
        val result = itemsBuilder.updateConnectionsAvailability(items = items, isDisabled = true, onDisabledClick = {})

        // Assert
        assertThat(result).isEqualTo(items)
    }

    private fun buildAll(isWalletConnectAvailable: Boolean = false): ImmutableList<DetailsItemUM> =
        itemsBuilder.buildAll(
            isWalletConnectAvailable = isWalletConnectAvailable,
            userWalletId = USER_WALLET_ID,
            onSupportClick = {},
            onBuyClick = {},
        )

    private fun basicBlock(id: String, itemIds: List<String>): DetailsItemUM.Basic = DetailsItemUM.Basic(
        id = id,
        items = itemIds.map { itemId ->
            DetailsItemUM.Basic.Item(
                id = itemId,
                block = BlockUM(
                    text = resourceReference(R.string.common_unknown_error),
                    iconRes = CoreUiR.drawable.ic_tangem_24,
                    onClick = {},
                ),
            )
        }.toImmutableList(),
    )

    private fun provideTestModels() = listOf(
        HasTangemPayItemModel(itemIds = listOf("buy_tangem_wallet", "get_tangem_pay"), expected = true),
        HasTangemPayItemModel(itemIds = listOf("buy_tangem_wallet"), expected = false),
    )

    data class HasTangemPayItemModel(val itemIds: List<String>, val expected: Boolean)

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}