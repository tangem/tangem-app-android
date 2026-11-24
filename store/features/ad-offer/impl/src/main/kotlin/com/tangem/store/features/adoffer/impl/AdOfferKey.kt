package com.tangem.store.features.adoffer.impl

@JvmInline
internal value class AdOfferKey private constructor(val value: String) {

    companion object {

        private val KEY_REGEX = Regex("offer_[A-Za-z0-9_-]+")

        fun from(value: String?): AdOfferKey? = value?.takeIf(KEY_REGEX::matches)?.let(::AdOfferKey)
    }
}