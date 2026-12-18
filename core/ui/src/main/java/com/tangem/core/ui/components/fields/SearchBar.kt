package com.tangem.core.ui.components.fields

import android.content.res.Configuration
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.R
import com.tangem.core.ui.components.fields.entity.SearchBarUM
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.BaseSearchBarTestTags
import com.tangem.core.ui.test.SearchBarTestTags
import com.tangem.core.res.R as CoreResR

@Composable
fun SearchBar(
    state: SearchBarUM,
    modifier: Modifier = Modifier,
    colors: TextFieldColors = TangemSearchBarDefaults.defaultTextFieldColors,
    enabled: Boolean = true,
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val interactionSource = remember { MutableInteractionSource() }
    var isInitialComposition by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        isInitialComposition = false
    }

    BasicTextField(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .onFocusChanged { focusState ->
                if (!isInitialComposition) {
                    if (focusState.isFocused) {
                        state.onActiveChange(true)
                    } else {
                        state.onActiveChange(false)
                    }
                }
            }
            .focusRequester(focusRequester)
            .testTag(BaseSearchBarTestTags.SEARCH_BAR),
        enabled = enabled,
        value = state.query,
        onValueChange = state.onQueryChange,
        interactionSource = interactionSource,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(
            onSearch = {
                keyboardController?.hide()
                focusManager.clearFocus()
            },
        ),
        singleLine = true,
        maxLines = 1,
        textStyle = TangemTheme.typography.body2.copy(
            color = TangemTheme.colors3.text.primary,
        ),
        cursorBrush = SolidColor(TangemTheme.colors3.icon.primary),
        decorationBox = @Composable { innerTextField ->
            DecorationBox(
                state = state,
                innerTextField = innerTextField,
                interactionSource = interactionSource,
                colors = colors,
                focusManager = focusManager,
                keyboardController = keyboardController,
            )
        },
    )
}

@Suppress("LongParameterList")
@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun DecorationBox(
    state: SearchBarUM,
    interactionSource: MutableInteractionSource,
    colors: TextFieldColors,
    focusManager: FocusManager,
    keyboardController: SoftwareKeyboardController?,
    innerTextField: @Composable () -> Unit,
) {
    TextFieldDefaults.DecorationBox(
        value = state.query,
        innerTextField = innerTextField,
        enabled = true,
        singleLine = true,
        visualTransformation = VisualTransformation.None,
        interactionSource = interactionSource,
        shape = TangemTheme.shapes.roundedCornersXLarge,
        colors = colors,
        contentPadding = PaddingValues(all = 12.dp),
        leadingIcon = {
            Icon(
                modifier = Modifier
                    .size(20.dp)
                    .testTag(SearchBarTestTags.ICON),
                painter = painterResource(id = R.drawable.ic_search_24),
                tint = TangemTheme.colors3.icon.secondary,
                contentDescription = null,
            )
        },
        trailingIcon = {
            ClearButton(
                state = state,
                focusManager = focusManager,
                keyboardController = keyboardController,
                modifier = Modifier.testTag(SearchBarTestTags.CLEAR_BUTTON),
            )
        },
        placeholder = {
            Text(
                text = state.placeholderText.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography.body2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(SearchBarTestTags.PLACEHOLDER_TEXT),
            )
        },
    )
}

@Composable
private fun ClearButton(
    state: SearchBarUM,
    focusManager: FocusManager,
    keyboardController: SoftwareKeyboardController?,
    modifier: Modifier = Modifier,
) {
    if (state.query.isNotEmpty() || state.isActive) {
        IconButton(
            modifier = modifier,
            onClick = {
                if (state.query.isNotEmpty()) {
                    state.onQueryChange("")
                }
                focusManager.clearFocus()
                keyboardController?.hide()
                state.onActiveChange(false)
                state.onClearClick()
            },
        ) {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(id = R.drawable.ic_close_24),
                tint = TangemTheme.colors3.icon.secondary,
                contentDescription = null,
            )
        }
    }
}

object TangemSearchBarDefaults {
    val defaultTextFieldColors: TextFieldColors
        @Composable @Stable get() = TextFieldDefaults.colors().copy(
            focusedContainerColor = TangemTheme.colors3.bg.tertiary,
            unfocusedContainerColor = TangemTheme.colors3.bg.tertiary,
            focusedTextColor = TangemTheme.colors3.text.primary,
            unfocusedTextColor = TangemTheme.colors3.text.primary,
            cursorColor = TangemTheme.colors3.icon.primary,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        )
    val secondaryTextFieldColors: TextFieldColors
        @Composable @Stable get() = TextFieldDefaults.colors().copy(
            focusedContainerColor = TangemTheme.colors3.bg.transparent.secondary,
            unfocusedContainerColor = TangemTheme.colors3.bg.transparent.secondary,
            focusedTextColor = TangemTheme.colors3.text.primary,
            unfocusedTextColor = TangemTheme.colors3.text.primary,
            cursorColor = TangemTheme.colors3.icon.primary,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        )
}

// region Previews
@Preview(widthDp = 328)
@Preview(widthDp = 328, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_TokensSearchBar(@PreviewParameter(SearchBarkConfigProvider::class) state: SearchBarUM) {
    TangemThemePreview {
        SearchBar(state)
    }
}

private class SearchBarkConfigProvider : CollectionPreviewParameterProvider<SearchBarUM>(
    collection = listOf(
        SearchBarUM(
            placeholderText = resourceReference(CoreResR.string.manage_tokens_search_placeholder),
            query = "BTC",
            onQueryChange = {},
            isActive = true,
            onActiveChange = {},
        ),
        SearchBarUM(
            placeholderText = resourceReference(CoreResR.string.manage_tokens_search_placeholder),
            query = "",
            onQueryChange = {},
            isActive = false,
            onActiveChange = {},
        ),
    ),
)
// endregion