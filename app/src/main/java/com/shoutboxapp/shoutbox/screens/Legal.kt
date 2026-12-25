package com.shoutboxapp.shoutbox.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.shoutboxapp.shoutbox.R

/** The public pages the backend serves (wire-format.md "Web pages"; Google Play requires them). */
object LegalLinks {
    const val PRIVACY = "https://shoutboxapp.com/privacy"
    const val TERMS = "https://shoutboxapp.com/terms"
}

/**
 * "By continuing you agree to the Terms of use and Privacy policy", with both as links that open the browser.
 * Shown on the first login step: continuing is the acceptance (open-questions #26).
 */
@Composable
fun LegalNotice(modifier: Modifier = Modifier) {
    val links = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val terms = stringResource(R.string.legal_terms)
    val privacy = stringResource(R.string.legal_privacy)
    // The sentence has %1$s and %2$s where the two links go, so translations can move them.
    val sentence = stringResource(R.string.legal_notice, "\u0001", "\u0002")
    val text = buildAnnotatedString {
        for (c in sentence) {
            when (c) {
                '\u0001' -> withLink(LinkAnnotation.Url(LegalLinks.TERMS, links)) { append(terms) }
                '\u0002' -> withLink(LinkAnnotation.Url(LegalLinks.PRIVACY, links)) { append(privacy) }
                else -> append(c)
            }
        }
    }
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        modifier = modifier.padding(top = 24.dp).testTag("LegalNotice"),
    )
}
