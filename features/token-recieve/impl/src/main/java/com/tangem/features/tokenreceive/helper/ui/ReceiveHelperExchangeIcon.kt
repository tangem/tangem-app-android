package com.tangem.features.tokenreceive.helper.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds.image.TangemIcon
import com.tangem.core.ui.ds.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dots_horizontal_20
import com.tangem.features.tokenreceive.helper.ReceiveHelperExchange
import com.tangem.features.tokenreceive.impl.R

@Composable
internal fun ReceiveHelperExchangeIcon(exchange: ReceiveHelperExchange, modifier: Modifier = Modifier) {
    val logo = exchange.logo()
    if (logo != null) {
        Image(
            painter = painterResource(logo),
            contentDescription = null,
            modifier = modifier
                .size(40.dp)
                .clip(CircleShape),
        )
        return
    }
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(TangemTheme.colors3.bg.transparent.primary),
        contentAlignment = Alignment.Center,
    ) {
        if (exchange == ReceiveHelperExchange.Other) {
            TangemIcon(
                TangemIconUM.Icon(
                    imageVector = Icons.ic_dots_horizontal_20,
                    tintReference = { TangemTheme.colors3.icon.secondary },
                ),
            )
        } else {
            Text(
                text = exchange.name.take(1),
                style = TangemTheme.typography3.body.medium,
                color = TangemTheme.colors3.text.primary,
            )
        }
    }
}

internal fun ReceiveHelperExchange.title(): TextReference = when (this) {
    ReceiveHelperExchange.Coinbase -> stringReference("Coinbase")
    ReceiveHelperExchange.Robinhood -> stringReference("Robinhood")
    ReceiveHelperExchange.Kraken -> stringReference("Kraken")
    ReceiveHelperExchange.Binance -> stringReference("Binance")
    ReceiveHelperExchange.CryptoCom -> stringReference("Crypto.com")
    ReceiveHelperExchange.Uphold -> stringReference("Uphold")
    ReceiveHelperExchange.Okx -> stringReference("OKX")
    ReceiveHelperExchange.Mexc -> stringReference("MEXC")
    ReceiveHelperExchange.CoinSpot -> stringReference("CoinSpot")
    ReceiveHelperExchange.Bybit -> stringReference("Bybit")
    ReceiveHelperExchange.Other -> resourceReference(R.string.common_other)
}

@DrawableRes
private fun ReceiveHelperExchange.logo(): Int? = when (this) {
    ReceiveHelperExchange.Coinbase -> R.drawable.img_exchange_coinbase_40
    ReceiveHelperExchange.Robinhood -> R.drawable.img_robinhood_22
    ReceiveHelperExchange.Binance -> R.drawable.img_exchange_binance_40
    ReceiveHelperExchange.CryptoCom -> R.drawable.img_exchange_cryptocom_40
    ReceiveHelperExchange.Okx -> R.drawable.img_exchange_okx_40
    ReceiveHelperExchange.Mexc -> R.drawable.img_exchange_mexc_40
    ReceiveHelperExchange.Bybit -> R.drawable.img_exchange_bybit_40
    ReceiveHelperExchange.Kraken,
    ReceiveHelperExchange.Uphold,
    ReceiveHelperExchange.CoinSpot,
    ReceiveHelperExchange.Other,
    -> null
}