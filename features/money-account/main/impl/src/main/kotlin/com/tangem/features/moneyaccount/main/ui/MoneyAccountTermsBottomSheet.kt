package com.tangem.features.moneyaccount.main.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfigContent
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.modal.TangemModal
import com.tangem.core.ui.ds2.modal.TopNavigation
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.annotatedReference
import com.tangem.core.ui.extensions.appendWithStyledPlaceholder
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_scan_face_28
import com.tangem.features.moneyaccount.main.impl.R
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountTermsUM
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun MoneyAccountTermsBottomSheet(state: MoneyAccountTermsUM) {
    val linkStyle = SpanStyle(
        color = TangemTheme.colors3.text.primary,
        textDecoration = TextDecoration.None,
    )
    val description = stringResourceSafe(R.string.money_account_eur_main_status_dialog_accept_terms_description)
    TangemModal<TangemBottomSheetConfigContent.Empty>(
        config = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = state.onDismiss,
            content = TangemBottomSheetConfigContent.Empty,
        ),
        onBack = state.onDismiss,
        scrollableContent = false,
        title = {
            TangemModal.TopNavigation(
                endButton = { TangemButton.Close(onClick = state.onDismiss) },
            )
        },
        content = {
            TangemModalStatus(
                variant = TangemModalStatus.Variant.Info,
                title = resourceReference(R.string.money_account_eur_main_status_dialog_accept_terms_title),
                description = annotatedReference {
                    append(description)
                    addProviderLink(linkStyle = linkStyle, onProviderClick = state.onProviderClick)
                },
                asset = {
                    TangemModalStatus.Avatar(
                        variant = TangemModalStatus.Variant.Info,
                        imageVector = Icons.ic_scan_face_28,
                    )
                },
            )
            Footer(
                termsDocuments = state.termsDocuments,
                linkStyle = linkStyle,
                onProviderClick = state.onProviderClick,
                isAgreeInProgress = state.isAgreeInProgress,
                onAgreeClick = state.onAgreeClick,
            )
        },
    )
}

@Composable
private fun Footer(
    termsDocuments: ImmutableList<MoneyAccountTermsUM.TermsDocumentUM>,
    linkStyle: SpanStyle,
    onProviderClick: () -> Unit,
    isAgreeInProgress: Boolean,
    onAgreeClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Primary,
            size = TangemButton.Size.X12,
            text = resourceReference(R.string.money_account_eur_main_status_dialog_accept_terms_action),
            isLoading = isAgreeInProgress,
            onClick = onAgreeClick,
        )
        TermsNotice(termsDocuments = termsDocuments, linkStyle = linkStyle, onProviderClick = onProviderClick)
    }
}

@Composable
private fun TermsNotice(
    termsDocuments: ImmutableList<MoneyAccountTermsUM.TermsDocumentUM>,
    linkStyle: SpanStyle,
    onProviderClick: () -> Unit,
) {
    val singleDocumentTemplate = stringResourceSafe(R.string.money_account_eur_main_status_dialog_accept_terms_notice)
    val multipleDocumentsTemplate =
        stringResourceSafe(R.string.money_account_eur_main_status_dialog_accept_terms_notice_multiple)
    val text = buildAnnotatedString {
        if (termsDocuments.size <= 1) {
            appendWithStyledPlaceholder(template = singleDocumentTemplate) {
                termsDocuments.firstOrNull()?.let { document ->
                    appendDocumentLink(document = document, linkStyle = linkStyle)
                }
            }
        } else {
            appendWithPositionalPlaceholders(
                template = multipleDocumentsTemplate,
                arguments = listOf(
                    {
                        termsDocuments.dropLast(1).forEachIndexed { index, document ->
                            if (index > 0) append(DOCUMENTS_SEPARATOR)
                            appendDocumentLink(document = document, linkStyle = linkStyle)
                        }
                    },
                    { appendDocumentLink(document = termsDocuments.last(), linkStyle = linkStyle) },
                ),
            )
        }
        addProviderLink(linkStyle = linkStyle, onProviderClick = onProviderClick)
    }
    Text(
        modifier = Modifier.fillMaxWidth(),
        text = text,
        style = TangemTheme.typography3.caption.medium,
        color = TangemTheme.colors3.text.secondary,
        textAlign = TextAlign.Center,
    )
}

private fun AnnotatedString.Builder.appendDocumentLink(
    document: MoneyAccountTermsUM.TermsDocumentUM,
    linkStyle: SpanStyle,
) {
    withLink(
        LinkAnnotation.Clickable(
            tag = document.id,
            styles = TextLinkStyles(style = linkStyle),
            linkInteractionListener = { document.onClick() },
        ),
    ) {
        append(document.name)
    }
}

private fun AnnotatedString.Builder.addProviderLink(linkStyle: SpanStyle, onProviderClick: () -> Unit) {
    val current = toAnnotatedString()
    val match = PROVIDER_NAME.findAll(current.text)
        .firstOrNull { match -> current.getLinkAnnotations(match.range.first, match.range.last + 1).isEmpty() }
        ?: return
    addLink(
        clickable = LinkAnnotation.Clickable(
            tag = "provider",
            styles = TextLinkStyles(style = linkStyle),
            linkInteractionListener = { onProviderClick() },
        ),
        start = match.range.first,
        end = match.range.last + 1,
    )
}

private fun AnnotatedString.Builder.appendWithPositionalPlaceholders(
    template: String,
    arguments: List<AnnotatedString.Builder.() -> Unit>,
) {
    var cursor = 0
    POSITIONAL_PLACEHOLDER.findAll(template).forEach { match ->
        append(template.substring(cursor, match.range.first))
        arguments.getOrNull(match.groupValues[1].toInt() - 1)?.invoke(this)
        cursor = match.range.last + 1
    }
    append(template.substring(cursor))
}

private const val DOCUMENTS_SEPARATOR = ", "
private val PROVIDER_NAME = Regex.fromLiteral("MoonPay")
private val POSITIONAL_PLACEHOLDER = Regex("%(\\d+)\\\$s")

@Preview(widthDp = 402, heightDp = 874, showBackground = true)
@Preview(widthDp = 402, heightDp = 874, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MoneyAccountTermsBottomSheet_Preview() {
    TangemThemePreviewRedesign(alwaysShowBottomSheets = true) {
        MoneyAccountTermsBottomSheet(
            state = MoneyAccountTermsUM(
                termsDocuments = persistentListOf(
                    MoneyAccountTermsUM.TermsDocumentUM(id = "1", name = "Terms and Conditions", onClick = {}),
                    MoneyAccountTermsUM.TermsDocumentUM(id = "2", name = "Privacy Policy", onClick = {}),
                    MoneyAccountTermsUM.TermsDocumentUM(id = "3", name = "Another Document", onClick = {}),
                ),
                isAgreeInProgress = false,
                onProviderClick = {},
                onAgreeClick = {},
                onDismiss = {},
            ),
        )
    }
}