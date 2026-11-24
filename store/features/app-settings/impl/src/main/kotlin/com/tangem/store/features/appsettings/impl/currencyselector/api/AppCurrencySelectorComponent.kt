package com.tangem.store.features.appsettings.impl.currencyselector.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

internal interface AppCurrencySelectorComponent : ComposableContentComponent {

    interface Factory : ComponentFactory<Unit, AppCurrencySelectorComponent>
}