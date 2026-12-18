package com.tangem.features.tokenreceive.entity

import androidx.compose.ui.graphics.Color
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.notifications.NotificationConfig
import com.tangem.common.ui.extensions.networkIconResId
import com.tangem.core.ui.extensions.*
import com.tangem.domain.models.ReceiveAddressModel
import com.tangem.domain.models.TokenReceiveNotification
import com.tangem.domain.models.TokenReceiveType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.ens.EnsAddress
import com.tangem.domain.models.network.Network
import com.tangem.features.tokenreceive.entity.ReceiveAddress.Type.Ens
import com.tangem.features.tokenreceive.entity.ReceiveAddress.Type.Primary
import com.tangem.features.tokenreceive.ui.state.TokenReceiveUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toPersistentList

@Suppress("MagicNumber")
internal class TokenReceiveStateFactory(
    private val cryptoCurrency: CryptoCurrency,
    private val addresses: List<ReceiveAddressModel>,
    private val tokenReceiveNotification: List<TokenReceiveNotification>,
    private val tokenReceiveType: TokenReceiveType,
    private val shouldShowCustomBadge: Boolean,
) {

    private val iconStateConverter by lazy(::CryptoCurrencyToIconStateConverter)

    fun getInitialState(tokenName: String): TokenReceiveUM {
        return TokenReceiveUM(
            addresses = mapAddresses(
                addresses = addresses,
                cryptoCurrency = cryptoCurrency,
            ),
            iconState = when (tokenReceiveType) {
                is TokenReceiveType.Default -> getDefaultCurrencyIconState()
                is TokenReceiveType.Custom -> getCustomCurrencyIconState(tokenReceiveType)
            },
            network = cryptoCurrency.network.name,
            isEnsResultLoading = cryptoCurrency.network.nameResolvingType == Network.NameResolvingType.ENS,
            notificationConfigs = getNotifications(tokenName = tokenName).toImmutableList(),
        )
    }

    fun getLoadingState(currentState: TokenReceiveUM): TokenReceiveUM {
        return currentState.copy(isEnsResultLoading = true)
    }

    fun getLoadedState(currentState: TokenReceiveUM, ensAddress: List<EnsAddress>): TokenReceiveUM {
        val currentAddressValues = currentState.addresses.map { it.value }.toSet()

        val newEnsAddresses = ensAddress
            .filterIsInstance<EnsAddress.Address>()
            .filterNot { it.name in currentAddressValues }
            .map { ens -> ReceiveAddress(value = ens.name, type = Ens) }

        val combinedAddresses = (currentState.addresses + newEnsAddresses)
            .sortedWith(
                compareBy { address ->
                    when (address.type) {
                        is Ens -> 0
                        is Primary.Dynamic -> 1
                        is Primary.Default -> 2
                        is Primary.Legacy -> 3
                    }
                },
            )

        return currentState.copy(
            isEnsResultLoading = false,
            addresses = combinedAddresses.toPersistentList(),
        )
    }

    private fun mapAddresses(
        addresses: List<ReceiveAddressModel>,
        cryptoCurrency: CryptoCurrency,
    ): ImmutableList<ReceiveAddress> {
        val shouldUseToLegacyAndDefaultName = addresses.any { it.displayType == ReceiveAddressModel.DisplayType.Legacy }

        val receiveAddresses = addresses.map { model ->
            val type = when (model.displayType) {
                ReceiveAddressModel.DisplayType.Default -> {
                    Primary.Default(displayName = defaultDisplayName(cryptoCurrency, shouldUseToLegacyAndDefaultName))
                }
                ReceiveAddressModel.DisplayType.Dynamic -> {
                    Primary.Dynamic(displayName = coinAddressDisplayName(cryptoCurrency))
                }
                ReceiveAddressModel.DisplayType.Ens -> Ens
                ReceiveAddressModel.DisplayType.Legacy -> Primary.Legacy(
                    displayName = resourceReference(
                        R.string.domain_receive_assets_legacy_address,
                        WrappedList(listOf(cryptoCurrency.name)),
                    ),
                )
            }
            ReceiveAddress(
                value = model.value,
                type = type,
            )
        }

        val sortedAddresses = receiveAddresses.sortedWith(
            compareBy { address ->
                when (address.type) {
                    is Ens -> 0
                    is Primary.Dynamic -> 1
                    is Primary.Default -> 2
                    is Primary.Legacy -> 3
                }
            },
        )

        return sortedAddresses.toPersistentList()
    }

    private fun getNotifications(tokenName: String): List<NotificationUM> {
        return buildList {
            add(
                NotificationUM.Info(
                    title = resourceReference(
                        R.string.receive_bottom_sheet_warning_title,
                        wrappedList(
                            tokenName,
                            cryptoCurrency.network.name,
                        ),
                    ),
                    subtitle = resourceReference(R.string.receive_bottom_sheet_warning_message_description),
                    iconTint = NotificationConfig.IconTint.Accent,
                ),
            )
            addAll(getWarnings())
        }
    }

    fun getWarnings(): List<NotificationUM> {
        return tokenReceiveNotification.filter { !it.isYieldSupplyNotification }.map { notification ->
            NotificationUM.Warning(
                title = resourceReference(notification.title),
                subtitle = resourceReference(
                    id = notification.subtitle,
                    formatArgs = WrappedList(notification.formatArgs),
                ),
            )
        }
    }

    private fun getDefaultCurrencyIconState(): CurrencyIconState {
        val iconState = iconStateConverter.convert(cryptoCurrency)
        return iconState.copySealed(showCustomBadge = iconState.shouldShowCustomBadge && shouldShowCustomBadge)
    }

    private fun getCustomCurrencyIconState(type: TokenReceiveType.Custom) = CurrencyIconState.TokenIcon(
        url = type.tokenIconUrl,
        topBadgeIconResId = cryptoCurrency.networkIconResId,
        fallbackTint = Color(type.fallbackTint),
        fallbackBackground = Color(type.fallbackBackground),
        isGrayscale = false,
        shouldShowCustomBadge = false,
    )

    private fun defaultDisplayName(
        cryptoCurrency: CryptoCurrency,
        needUseToLegacyAndDefaultName: Boolean,
    ): TextReference {
        return if (needUseToLegacyAndDefaultName) {
            TextReference.Res(R.string.domain_receive_assets_default_address)
        } else {
            coinAddressDisplayName(cryptoCurrency)
        }
    }

    private fun coinAddressDisplayName(cryptoCurrency: CryptoCurrency): TextReference {
        val displayName = when (cryptoCurrency) {
            is CryptoCurrency.Coin -> cryptoCurrency.name
            is CryptoCurrency.Token -> cryptoCurrency.symbol
        }
        return TextReference.Combined(
            wrappedList(
                TextReference.Str(displayName),
                TextReference.Str(" "),
                TextReference.Res(R.string.common_address),
            ),
        )
    }
}