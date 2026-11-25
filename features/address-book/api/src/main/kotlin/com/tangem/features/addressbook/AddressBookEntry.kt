package com.tangem.features.addressbook

import com.tangem.core.navigation.FeatureEntry

data class AddressBookEntry(
    val addressBookOpenMode: AddressBookOpenMode = AddressBookOpenMode.Default,
) : FeatureEntry