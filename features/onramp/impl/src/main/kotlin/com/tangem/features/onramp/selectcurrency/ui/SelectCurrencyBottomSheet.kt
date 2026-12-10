package com.tangem.features.onramp.selectcurrency.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import coil.compose.AsyncImage
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.BuyTokenFiatListTestTags
import com.tangem.domain.onramp.model.OnrampCurrency
import com.tangem.features.onramp.impl.R
import com.tangem.features.onramp.selectcurrency.entity.CurrenciesListUM
import com.tangem.features.onramp.selectcurrency.entity.CurrenciesSection
import com.tangem.features.onramp.selectcurrency.entity.CurrencyItemState
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun OnrampCurrencyList(state: CurrenciesListUM, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSourceTangem()
                .background(TangemTheme.colors3.bg.primary),
        ) {
            when (state) {
                is CurrenciesListUM.Content -> CurrencyListContent(state = state)
                is CurrenciesListUM.Error -> CurrencyListError(state = state)
                is CurrenciesListUM.Loading -> CurrencyListLoading(state = state)
            }
        }
        TangemFooter(
            modifier = Modifier.align(Alignment.BottomCenter),
            windowInsets = TangemFooter.ModalWindowInsets,
        ) {
            TangemSearch(
                state = state.search,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun CurrencyListContent(state: CurrenciesListUM.Content, modifier: Modifier = Modifier) {
    CurrencyLazyList(modifier = modifier) {
        state.sections.fastForEach { section ->
            sectionHeader(section)
            items(items = section.items, key = { it.id }, contentType = { it::class.java }) { item ->
                CurrencyRow(item = item)
            }
        }
    }
}

@Composable
private fun CurrencyListLoading(state: CurrenciesListUM.Loading, modifier: Modifier = Modifier) {
    ProvideTangemShimmer {
        CurrencyLazyList(modifier = modifier) {
            state.sections.fastForEach { section ->
                sectionHeader(section)
                items(items = section.items, key = { it.id }, contentType = { it::class.java }) {
                    CurrencyRowLoading()
                }
            }
        }
    }
}

@Composable
private fun CurrencyLazyList(modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag(BuyTokenFiatListTestTags.LAZY_LIST),
        contentPadding = PaddingValues(bottom = 84.dp),
        content = content,
    )
}

private fun LazyListScope.sectionHeader(section: CurrenciesSection<*>) {
    item(key = section.title.toString()) {
        Text(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            text = section.title.resolveReference(),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
        )
    }
}

@Composable
private fun CurrencyRow(item: CurrencyItemState.Content) {
    TangemRow(
        modifier = Modifier.testTag(BuyTokenFiatListTestTags.LAZY_LIST_ITEM),
        verticalAlignment = TangemRowVerticalAlignment.Center,
        onClick = item.onClick,
        startSlot = {
            AsyncImage(
                model = item.onrampCurrency.image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color = TangemTheme.colors3.bg.transparent.primary),
            )
        },
        titleSlot = { TangemRowText(text = item.onrampCurrency.code, role = TangemRowTextRole.Title) },
        subtitleSlot = { TangemRowText(text = item.onrampCurrency.name, role = TangemRowTextRole.Subtitle) },
    )
}

@Composable
private fun CurrencyRowLoading() {
    TangemRow(
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = { TangemShimmer(modifier = Modifier.size(40.dp), radius = 20.dp) },
        titleSlot = {
            TangemShimmer(style = TangemTheme.typography3.body.medium, modifier = Modifier.weight(weight = 1f))
        },
    )
}

@Composable
private fun CurrencyListError(state: CurrenciesListUM.Error, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 64.dp),
        verticalArrangement = Arrangement.spacedBy(space = 12.dp, alignment = Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResourceSafe(id = R.string.markets_loading_error_title),
            textAlign = TextAlign.Center,
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
        )
        TangemButton(
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X8,
            text = resourceReference(id = R.string.try_to_load_data_again_button_title),
            onClick = state.onRetry,
        )
    }
}

@Preview(widthDp = 402, heightDp = 874, showBackground = true)
@Preview(widthDp = 402, heightDp = 874, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_OnrampCurrencyList() {
    TangemThemePreviewRedesign {
        OnrampCurrencyList(
            state = CurrenciesListUM.Content(
                search = previewSearch(),
                sections = persistentListOf(
                    CurrenciesSection(
                        title = resourceReference(R.string.onramp_currency_popular),
                        items = persistentListOf(previewCurrency("USD", "US Dollar"), previewCurrency("EUR", "Euro")),
                    ),
                    CurrenciesSection(
                        title = resourceReference(R.string.onramp_currency_other),
                        items = persistentListOf(previewCurrency("PLN", "Polish Zloty")),
                    ),
                ),
            ),
        )
    }
}

@Preview(widthDp = 402, heightDp = 874, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_OnrampCurrencyListLoading() {
    TangemThemePreviewRedesign {
        OnrampCurrencyList(
            state = CurrenciesListUM.Loading(
                search = previewSearch(),
                sections = persistentListOf(
                    CurrenciesSection(
                        title = stringReference("Popular Fiats"),
                        items = persistentListOf(CurrencyItemState.Loading("1"), CurrencyItemState.Loading("2")),
                    ),
                ),
            ),
        )
    }
}

@Preview(widthDp = 402, heightDp = 874, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_OnrampCurrencyListError() {
    TangemThemePreviewRedesign {
        OnrampCurrencyList(state = CurrenciesListUM.Error(search = previewSearch(), onRetry = {}))
    }
}

private fun previewSearch() = TangemSearch.State(
    placeholderText = resourceReference(R.string.onramp_currency_search),
    query = "",
    onQueryChange = {},
    isActive = false,
    onActiveChange = {},
)

private fun previewCurrency(code: String, name: String) = CurrencyItemState.Content(
    id = code,
    onrampCurrency = OnrampCurrency(name = name, code = code, image = null, precision = 2, unit = code),
    onClick = {},
)