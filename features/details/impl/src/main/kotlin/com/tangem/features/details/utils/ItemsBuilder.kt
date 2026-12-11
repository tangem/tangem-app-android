package com.tangem.features.details.utils

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.navigation.Router
import com.tangem.core.res.R
import com.tangem.core.ui.components.block.model.BlockUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.analytics.Settings
import com.tangem.features.addressbook.AddressBookFeatureEntry
import com.tangem.features.details.entity.DetailsItemUM
import com.tangem.features.disclaimer.api.components.DisclaimerFeatureEntry
import com.tangem.features.walletconnect.components.WalletConnectFeatureEntry
import com.tangem.store.features.appsettings.api.AppSettingsFeatureEntry
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList
import com.tangem.core.ui.R as CoreUiR

private const val TANGEM_PAY_ITEM_ID = "get_tangem_pay"

@ModelScoped
internal class ItemsBuilder @Inject constructor(
    private val router: Router,
    private val analyticsEventHandler: AnalyticsEventHandler,
) {

    @Suppress("LongParameterList")
    fun buildAll(
        isWalletConnectAvailable: Boolean,
        userWalletId: UserWalletId,
        onSupportClick: () -> Unit,
        onBuyClick: () -> Unit,
    ): ImmutableList<DetailsItemUM> = buildList {
        buildWalletActionBlock(isWalletConnectAvailable, userWalletId)
        add(buildUserWalletListBlock())

        add(buildShopBlock(onBuyClick))
        add(buildSettingsBlock())
        add(buildSupportBlock(onSupportClick = onSupportClick))
    }.toImmutableList()

    fun updateConnectionsAvailability(
        items: ImmutableList<DetailsItemUM>,
        isDisabled: Boolean,
        onDisabledClick: () -> Unit,
    ): ImmutableList<DetailsItemUM> = items.map { block ->
        if (block is DetailsItemUM.WalletActionBlock) {
            block.copy(
                items = block.items.map { item ->
                    if (item is DetailsItemUM.WalletActionBlock.Item.WalletConnect) {
                        item.copy(isDisabled = isDisabled, onDisabledClick = onDisabledClick)
                    } else {
                        item
                    }
                }.toImmutableList(),
            )
        } else {
            block
        }
    }.toImmutableList()

    fun addTangemPayItem(items: ImmutableList<DetailsItemUM>, onClick: () -> Unit): ImmutableList<DetailsItemUM> {
        return removeTangemPayItem(items).map { block ->
            if (block.id == "shop" && block is DetailsItemUM.Basic) {
                val newItems = block
                    .items
                    .toMutableList()
                    .apply { add(getTangemPayItem(onClick = onClick)) }
                block.copy(items = newItems.toImmutableList())
            } else {
                block
            }
        }.toImmutableList()
    }

    fun hasTangemPayItem(items: ImmutableList<DetailsItemUM>): Boolean = items.any { block ->
        block is DetailsItemUM.Basic && block.items.any { it.id == TANGEM_PAY_ITEM_ID }
    }

    fun removeTangemPayItem(items: ImmutableList<DetailsItemUM>): ImmutableList<DetailsItemUM> {
        return items.map { block ->
            if (block is DetailsItemUM.Basic && block.items.any { it.id == TANGEM_PAY_ITEM_ID }) {
                block.copy(items = block.items.filter { it.id != TANGEM_PAY_ITEM_ID }.toImmutableList())
            } else {
                block
            }
        }.toImmutableList()
    }

    private fun MutableList<DetailsItemUM>.buildWalletActionBlock(
        isWalletConnectAvailable: Boolean,
        userWalletId: UserWalletId,
    ) {
        val walletActionItems = buildList {
            if (isWalletConnectAvailable) add(buildWalletConnectButton(userWalletId))
            add(buildAddressBookButton())
        }.toImmutableList()
        if (walletActionItems.isNotEmpty()) {
            add(DetailsItemUM.WalletActionBlock(walletActionItems))
        }
    }

    private fun buildWalletConnectButton(
        userWalletId: UserWalletId,
    ): DetailsItemUM.WalletActionBlock.Item.WalletConnect {
        return DetailsItemUM.WalletActionBlock.Item.WalletConnect(
            onClick = {
                analyticsEventHandler.send(Settings.ButtonConnections())
                router.push(WalletConnectFeatureEntry(userWalletId))
            },
        )
    }

    private fun buildAddressBookButton(): DetailsItemUM.WalletActionBlock.Item.AddressBook {
        return DetailsItemUM.WalletActionBlock.Item.AddressBook(
            onClick = { router.push(AddressBookFeatureEntry()) },
        )
    }

    private fun buildUserWalletListBlock(): DetailsItemUM = DetailsItemUM.UserWalletList

    private fun buildShopBlock(onBuyClick: () -> Unit): DetailsItemUM = DetailsItemUM.Basic(
        id = "shop",
        items = persistentListOf(
            DetailsItemUM.Basic.Item(
                id = "buy_tangem_wallet",
                block = BlockUM(
                    text = resourceReference(R.string.details_buy_wallet),
                    iconRes = CoreUiR.drawable.ic_tangem_24,
                    onClick = onBuyClick,
                ),
            ),
        ),
    )

    private fun buildSettingsBlock(): DetailsItemUM = DetailsItemUM.Basic(
        id = "settings",
        items = buildList {
            add(
                DetailsItemUM.Basic.Item(
                    id = "app_settings",
                    block = BlockUM(
                        text = resourceReference(R.string.app_settings_title),
                        iconRes = CoreUiR.drawable.ic_settings_24,
                        onClick = { router.push(AppSettingsFeatureEntry) },
                    ),
                ),
            )
        }.toImmutableList(),
    )

    private fun buildSupportBlock(onSupportClick: () -> Unit): DetailsItemUM = DetailsItemUM.Basic(
        id = "support",
        items = buildList {
            add(
                DetailsItemUM.Basic.Item(
                    id = "contact_support",
                    block = BlockUM(
                        text = resourceReference(R.string.common_contact_support),
                        iconRes = CoreUiR.drawable.ic_comment_24,
                        onClick = onSupportClick,
                    ),
                ),
            )

            add(
                DetailsItemUM.Basic.Item(
                    id = "disclaimer",
                    block = BlockUM(
                        text = resourceReference(R.string.disclaimer_title),
                        iconRes = CoreUiR.drawable.ic_text_24,
                        onClick = { router.push(DisclaimerFeatureEntry(isTosAccepted = true)) },
                    ),
                ),
            )
        }.toPersistentList(),
    )

    private fun getTangemPayItem(onClick: () -> Unit): DetailsItemUM.Basic.Item = DetailsItemUM.Basic.Item(
        id = TANGEM_PAY_ITEM_ID,
        block = BlockUM(
            text = resourceReference(R.string.tangempay_get_tangem_pay),
            iconRes = CoreUiR.drawable.ic_tangem_pay_24,
            onClick = onClick,
        ),
    )
}