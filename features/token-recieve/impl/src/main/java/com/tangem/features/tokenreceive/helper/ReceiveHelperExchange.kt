package com.tangem.features.tokenreceive.helper

import androidx.annotation.StringRes
import com.tangem.core.ui.R

internal enum class ReceiveHelperExchange(val texts: ReceiveHelperExchangeTexts?) {
    Coinbase(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_coinbase_open_title,
            openDescription = R.string.receive_helper_coinbase_open_description,
            pasteTitle = R.string.receive_helper_coinbase_paste_title,
            pasteDescription = R.string.receive_helper_coinbase_paste_description,
            networkTitle = R.string.receive_helper_coinbase_network_title,
            networkDescription = R.string.receive_helper_coinbase_network_description,
            sendTitle = R.string.receive_helper_coinbase_send_title,
            sendDescription = R.string.receive_helper_coinbase_send_description,
        ),
    ),
    Robinhood(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_robinhood_open_title,
            openDescription = R.string.receive_helper_robinhood_open_description,
            pasteTitle = R.string.receive_helper_robinhood_paste_title,
            pasteDescription = R.string.receive_helper_robinhood_paste_description,
            networkTitle = R.string.receive_helper_robinhood_network_title,
            networkDescription = R.string.receive_helper_robinhood_network_description,
            sendTitle = R.string.receive_helper_robinhood_send_title,
            sendDescription = R.string.receive_helper_robinhood_send_description,
        ),
    ),
    Kraken(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_kraken_open_title,
            openDescription = R.string.receive_helper_kraken_open_description,
            pasteTitle = R.string.receive_helper_kraken_paste_title,
            pasteDescription = R.string.receive_helper_kraken_paste_description,
            networkTitle = R.string.receive_helper_kraken_network_title,
            networkDescription = R.string.receive_helper_kraken_network_description,
            sendTitle = R.string.receive_helper_kraken_send_title,
            sendDescription = R.string.receive_helper_kraken_send_description,
        ),
    ),
    Binance(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_binance_open_title,
            openDescription = R.string.receive_helper_binance_open_description,
            pasteTitle = R.string.receive_helper_binance_paste_title,
            pasteDescription = R.string.receive_helper_binance_paste_description,
            networkTitle = R.string.receive_helper_binance_network_title,
            networkDescription = R.string.receive_helper_binance_network_description,
            sendTitle = R.string.receive_helper_binance_send_title,
            sendDescription = R.string.receive_helper_binance_send_description,
        ),
    ),
    CryptoCom(
        texts = ReceiveHelperExchangeTexts(
            intro = R.string.receive_helper_cryptocom_intro,
            openTitle = R.string.receive_helper_cryptocom_open_title,
            openDescription = R.string.receive_helper_cryptocom_open_description,
            pasteTitle = R.string.receive_helper_cryptocom_paste_title,
            pasteDescription = R.string.receive_helper_cryptocom_paste_description,
            networkTitle = R.string.receive_helper_cryptocom_network_title,
            networkDescription = R.string.receive_helper_cryptocom_network_description,
            sendTitle = R.string.receive_helper_cryptocom_send_title,
            sendDescription = R.string.receive_helper_cryptocom_send_description,
        ),
    ),
    Uphold(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_uphold_open_title,
            openDescription = R.string.receive_helper_uphold_open_description,
            pasteTitle = R.string.receive_helper_uphold_paste_title,
            pasteDescription = R.string.receive_helper_uphold_paste_description,
            networkTitle = R.string.receive_helper_uphold_network_title,
            networkDescription = R.string.receive_helper_uphold_network_description,
            sendTitle = R.string.receive_helper_uphold_send_title,
            sendDescription = R.string.receive_helper_uphold_send_description,
        ),
    ),
    Okx(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_okx_open_title,
            openDescription = R.string.receive_helper_okx_open_description,
            pasteTitle = R.string.receive_helper_okx_paste_title,
            pasteDescription = R.string.receive_helper_okx_paste_description,
            networkTitle = R.string.receive_helper_okx_network_title,
            networkDescription = R.string.receive_helper_okx_network_description,
            sendTitle = R.string.receive_helper_okx_send_title,
            sendDescription = R.string.receive_helper_okx_send_description,
        ),
    ),
    Mexc(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_mexc_open_title,
            openDescription = R.string.receive_helper_mexc_open_description,
            pasteTitle = R.string.receive_helper_mexc_paste_title,
            pasteDescription = R.string.receive_helper_mexc_paste_description,
            networkTitle = R.string.receive_helper_mexc_network_title,
            networkDescription = R.string.receive_helper_mexc_network_description,
            sendTitle = R.string.receive_helper_mexc_send_title,
            sendDescription = R.string.receive_helper_mexc_send_description,
        ),
    ),
    CoinSpot(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_coinspot_open_title,
            openDescription = R.string.receive_helper_coinspot_open_description,
            pasteTitle = R.string.receive_helper_coinspot_paste_title,
            pasteDescription = R.string.receive_helper_coinspot_paste_description,
            networkTitle = R.string.receive_helper_coinspot_network_title,
            networkDescription = R.string.receive_helper_coinspot_network_description,
            sendTitle = R.string.receive_helper_coinspot_send_title,
            sendDescription = R.string.receive_helper_coinspot_send_description,
        ),
    ),
    Bybit(
        texts = ReceiveHelperExchangeTexts(
            openTitle = R.string.receive_helper_bybit_open_title,
            openDescription = R.string.receive_helper_bybit_open_description,
            pasteTitle = R.string.receive_helper_bybit_paste_title,
            pasteDescription = R.string.receive_helper_bybit_paste_description,
            networkTitle = R.string.receive_helper_bybit_network_title,
            networkDescription = R.string.receive_helper_bybit_network_description,
            sendTitle = R.string.receive_helper_bybit_send_title,
            sendDescription = R.string.receive_helper_bybit_send_description,
        ),
    ),
    Other(texts = null),
}

internal data class ReceiveHelperExchangeTexts(
    @StringRes val intro: Int? = null,
    @StringRes val openTitle: Int,
    @StringRes val openDescription: Int,
    @StringRes val pasteTitle: Int,
    @StringRes val pasteDescription: Int,
    @StringRes val networkTitle: Int,
    @StringRes val networkDescription: Int,
    @StringRes val sendTitle: Int,
    @StringRes val sendDescription: Int,
)