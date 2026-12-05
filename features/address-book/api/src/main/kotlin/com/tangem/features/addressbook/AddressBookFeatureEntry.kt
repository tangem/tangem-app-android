package com.tangem.features.addressbook

import com.tangem.core.navigation.FeatureEntry

data class AddressBookFeatureEntry(
    val addressBookOpenMode: AddressBookOpenMode = AddressBookOpenMode.Default,
) : FeatureEntry