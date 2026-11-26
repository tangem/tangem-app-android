package com.tangem.domain.polymarket.model

/**
 * Reads a search again from its first page and replaces the loaded pages.
 *
 * @property isListComplete the loaded pages are all there was, so the search is read to its end and results that
 * have grown since are taken in; otherwise it is read as far as it was loaded
 */
data class PolymarketSearchUpdateRequest(val config: PolymarketSearchConfig, val isListComplete: Boolean)