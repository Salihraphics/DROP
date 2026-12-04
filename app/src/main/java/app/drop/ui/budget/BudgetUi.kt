package app.drop.ui.budget

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.drop.R
import app.drop.budget.Amounts
import app.drop.budget.NoteTotals
import app.drop.ui.theme.DropTheme

/**
 * The total of a note's amount lines, under the text. Shown only when a line names a currency
 * (see [Amounts]); tapping it lists the lines that were added.
 */
@Composable
fun NoteTotalsPanel(text: String, modifier: Modifier = Modifier) {
    val totals = remember(text) { Amounts.totals(text) }
    if (!totals.isEmpty) TotalsCard(text, totals, modifier)
}

@Composable
private fun TotalsCard(text: String, totals: NoteTotals, modifier: Modifier) {
    val c = DropTheme.colors
    val locale = LocalConfiguration.current.locales[0]
    var open by rememberSaveable { mutableStateOf(false) }
    Surface(
        onClick = { open = !open },
        shape = RoundedCornerShape(12.dp),
        color = c.accentSubtle,
        border = BorderStroke(1.dp, c.border),
        modifier = modifier.fillMaxWidth().padding(top = 16.dp).testTag("note-total"),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            totals.totals.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.budget_total), color = c.textPrimary, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        pluralStringResource(R.plurals.budget_lines, t.lines, t.lines),
                        color = c.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        Amounts.formatMoney(t.total, t.currency, locale),
                        color = c.textPrimary,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.testTag("note-total-${t.currency}"),
                    )
                }
            }
            if (totals.ignored > 0) {
                Text(pluralStringResource(R.plurals.budget_ignored, totals.ignored, totals.ignored), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
            if (open) {
                val single = totals.totals.singleOrNull()?.currency
                Amounts.lines(text).forEach { l ->
                    Row(Modifier.padding(top = 4.dp)) {
                        Text(l.label, color = c.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        val cur = l.currency ?: single
                        Text(if (cur != null) Amounts.formatMoney(l.amount, cur, locale) else Amounts.format(l.amount, locale), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(stringResource(R.string.budget_how), color = c.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}
