package com.tangem.domain.tangempay.model

enum class CachePolicy {

    /** Returns the cached value when present, otherwise fetches it from the network and caches it. */
    CACHE_FIRST,

    /** Always fetches a fresh value from the network and updates the cache with it. */
    REFRESH,
}