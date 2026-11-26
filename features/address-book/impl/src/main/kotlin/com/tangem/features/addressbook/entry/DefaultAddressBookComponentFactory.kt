package com.tangem.features.addressbook.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.addressbook.AddressBookComponent
import com.tangem.features.addressbook.AddressBookFeatureEntry
import javax.inject.Inject

internal class DefaultAddressBookComponentFactory @Inject constructor(
    private val addressBookComponentFactory: AddressBookComponent.Factory,
) : FeatureComponentFactory<AddressBookFeatureEntry> {

    override fun create(context: AppComponentContext, entry: AddressBookFeatureEntry): ComposableContentComponent {
        return addressBookComponentFactory.create(
            context = context,
            params = AddressBookComponent.Params(addressBookOpenMode = entry.addressBookOpenMode),
        )
    }
}