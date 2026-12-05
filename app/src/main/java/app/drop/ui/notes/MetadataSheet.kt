package app.drop.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.drop.R
import app.drop.data.NoteProperty
import app.drop.meta.AliasResult
import app.drop.meta.Metadata
import app.drop.meta.Properties
import app.drop.meta.PropertyResult
import app.drop.meta.PropertyType
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import app.drop.ui.theme.dropTextFieldColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

const val META_TAG = "metadata"
const val ALIAS_INPUT_TAG = "alias_input"
const val PROP_NAME_TAG = "prop_name"
const val PROP_VALUE_TAG = "prop_value"

/** How a property's stored value reads: dates in the reader's style, yes / no in words. */
@Composable
fun propertyDisplay(property: NoteProperty): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    return when (PropertyType.of(property.type)) {
        PropertyType.Date -> formatDate(property.value, locale)
        PropertyType.Boolean -> stringResource(if (property.value == "true") R.string.prop_yes else R.string.prop_no)
        else -> property.value
    }
}

fun formatDate(iso: String, locale: Locale): String = try {
    LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
} catch (e: DateTimeParseException) {
    iso
}

/** One line under the note's text with its aliases and properties; opens the sheet. Nothing when there are none. */
@Composable
fun MetadataSummary(metadata: Metadata, noteId: Long, onOpen: () -> Unit) {
    val c = DropTheme.colors
    val aliases by remember(noteId) { metadata.observeAliases(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val properties by remember(noteId) { metadata.observeProperties(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    if (aliases.isEmpty() && properties.isEmpty()) return
    val parts = buildList {
        if (aliases.isNotEmpty()) add(stringResource(R.string.meta_also, aliases.joinToString(", ") { it.alias }))
        properties.forEach { add("${it.name}: ${propertyDisplay(it)}") }
    }
    val title = stringResource(R.string.meta_title)
    Spacer(Modifier.height(10.dp))
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = c.surface,
        border = BorderStroke(1.dp, c.border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .semantics { contentDescription = "$title: ${parts.joinToString(", ")}" }
            .testTag("metadata-summary"),
    ) {
        Text(
            parts.joinToString(" · "),
            color = c.textSecondary,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).heightIn(min = 24.dp),
        )
    }
}

/** The note's aliases and properties, full screen. Every change is saved at once. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MetadataSheet(metadata: Metadata, noteId: Long, noteTitle: String, onDismiss: () -> Unit) {
    val c = DropTheme.colors
    val scope = rememberCoroutineScope()
    val aliases by remember(noteId) { metadata.observeAliases(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val properties by remember(noteId) { metadata.observeProperties(noteId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    var aliasInput by rememberSaveable { mutableStateOf("") }
    var aliasMessage by rememberSaveable { mutableStateOf<String?>(null) }
    // null: no editor; "": a new property; otherwise the key of the one being edited.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    val messages = mapOf(
        AliasResult.Invalid to stringResource(R.string.alias_invalid),
        AliasResult.AlreadyThere to stringResource(R.string.alias_already),
        AliasResult.SameAsTitle to stringResource(R.string.alias_same_as_title),
        AliasResult.TooMany to stringResource(R.string.alias_too_many, Metadata.MAX_ALIASES),
    )
    val sharedTemplate = stringResource(R.string.alias_shared)

    fun addAlias() {
        val raw = aliasInput
        scope.launch {
            val result = metadata.addAlias(noteId, noteTitle, raw)
            if (result == AliasResult.Added) {
                aliasInput = ""
                val others = metadata.othersNamed(noteId, raw)
                aliasMessage = if (others.isEmpty()) null else sharedTemplate.format(others.joinToString(", ") { cardTitle(it) })
            } else {
                aliasMessage = messages[result]
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler { if (editing != null) editing = null else onDismiss() }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = c.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = c.background, titleContentColor = c.textPrimary),
                    title = { Text(stringResource(R.string.meta_title)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("metadata-close")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.dialog_close), tint = c.textPrimary)
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag(META_TAG),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.alias_heading), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(stringResource(R.string.alias_explain), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    aliases.forEach { alias ->
                        val remove = stringResource(R.string.alias_remove, alias.alias)
                        Surface(shape = RoundedCornerShape(16.dp), color = c.surface, border = BorderStroke(1.dp, c.border), modifier = Modifier.testTag("alias-${alias.key}")) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp)) {
                                Text(alias.alias, color = c.textPrimary, style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { scope.launch { metadata.removeAlias(noteId, alias.key) } }, modifier = Modifier.testTag("alias-remove-${alias.key}")) {
                                    Icon(Icons.Default.Close, contentDescription = remove, tint = c.textSecondary)
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = aliasInput,
                        onValueChange = {
                            aliasInput = it.replace('\n', ' ')
                            aliasMessage = null
                        },
                        label = { Text(stringResource(R.string.alias_add)) },
                        singleLine = true,
                        colors = dropTextFieldColors(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { addAlias() }),
                        modifier = Modifier.weight(1f).testTag(ALIAS_INPUT_TAG),
                    )
                    TextButton(onClick = ::addAlias, colors = accentTextButtonColors(), modifier = Modifier.testTag("alias-add")) {
                        Text(stringResource(R.string.alias_add_button))
                    }
                }
                aliasMessage?.let { Text(it, color = c.textSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("alias-message")) }

                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.prop_heading), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                Text(stringResource(R.string.prop_explain), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                properties.forEach { p ->
                    if (editing == p.key) {
                        PropertyEditor(metadata, noteId, p, onDismiss = { editing = null })
                    } else {
                        val remove = stringResource(R.string.prop_remove, p.name)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = c.surface,
                            border = BorderStroke(1.dp, c.border),
                            modifier = Modifier.fillMaxWidth().clickable { editing = p.key }.testTag("prop-${p.key}"),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp)) {
                                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                    Text(p.name, color = c.textSecondary, style = MaterialTheme.typography.labelMedium)
                                    Text(propertyDisplay(p), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("prop-value-${p.key}"))
                                }
                                IconButton(onClick = { scope.launch { metadata.removeProperty(noteId, p.key) } }, modifier = Modifier.testTag("prop-remove-${p.key}")) {
                                    Icon(Icons.Default.Close, contentDescription = remove, tint = c.textSecondary)
                                }
                            }
                        }
                    }
                }
                if (editing == "") {
                    PropertyEditor(metadata, noteId, null, onDismiss = { editing = null })
                } else {
                    TextButton(onClick = { editing = "" }, colors = accentTextButtonColors(), modifier = Modifier.testTag("prop-add")) {
                        Text(stringResource(R.string.prop_add))
                    }
                }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

/**
 * Adds or changes one property. Shown in place in the sheet (0.10.0 used a dialog over it): the
 * name suggests names already in use, and a name in use starts with the type it has elsewhere.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PropertyEditor(metadata: Metadata, noteId: Long, existing: NoteProperty?, onDismiss: () -> Unit) {
    val c = DropTheme.colors
    val scope = rememberCoroutineScope()
    val locale = LocalContext.current.resources.configuration.locales[0]
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(existing?.let { PropertyType.of(it.type) } ?: PropertyType.Text) }
    var value by rememberSaveable { mutableStateOf(existing?.value.orEmpty()) }
    var typeTouched by rememberSaveable { mutableStateOf(existing != null) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var picking by remember { mutableStateOf(false) }
    val allNames by remember { metadata.observePropertyNames() }.collectAsStateWithLifecycle(initialValue = emptyList())
    val suggestions = remember(name, allNames) {
        val typed = Properties.key(name)
        if (typed.isEmpty()) emptyList() else allNames.filter { Properties.key(it).startsWith(typed) && Properties.key(it) != typed }.take(5)
    }

    // A name already used elsewhere starts with that type, until the type is chosen by hand.
    LaunchedEffect(name) {
        if (!typeTouched && name.isNotBlank()) metadata.typeInUse(name)?.let { if (it != type) { type = it; value = "" } }
    }

    fun save() {
        scope.launch {
            error = when (metadata.setProperty(noteId, name, type, value)) {
                PropertyResult.Saved -> {
                    // A renamed property replaces the old one.
                    if (existing != null && existing.key != Properties.key(name)) metadata.removeProperty(noteId, existing.key)
                    onDismiss()
                    null
                }
                PropertyResult.InvalidName -> R.string.prop_invalid_name
                PropertyResult.InvalidValue -> when (type) {
                    PropertyType.Text -> R.string.prop_invalid_text
                    PropertyType.Number -> R.string.prop_invalid_number
                    PropertyType.Date -> R.string.prop_invalid_date
                    PropertyType.Boolean -> R.string.prop_invalid_text
                }
                PropertyResult.TooMany -> R.string.prop_too_many
            }
        }
    }

    val chip = FilterChipDefaults.filterChipColors(selectedContainerColor = c.accent, selectedLabelColor = c.onAccent, labelColor = c.textPrimary)
    Surface(shape = RoundedCornerShape(12.dp), color = c.surface, border = BorderStroke(1.dp, c.accentContent), modifier = Modifier.fillMaxWidth().testTag("prop-editor")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (existing == null) R.string.prop_add else R.string.prop_edit), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.replace('\n', ' ')
                    error = null
                },
                label = { Text(stringResource(R.string.prop_name)) },
                singleLine = true,
                colors = dropTextFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag(PROP_NAME_TAG),
            )
            if (suggestions.isNotEmpty()) {
                FlowRow {
                    suggestions.forEach { s ->
                        TextButton(onClick = { name = s }, colors = accentTextButtonColors(), modifier = Modifier.testTag("prop-suggestion")) { Text(s) }
                    }
                }
            }
            Text(stringResource(R.string.prop_type), style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PropertyType.entries.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = {
                            if (type != t) value = ""
                            type = t
                            typeTouched = true
                            error = null
                        },
                        label = { Text(stringResource(typeLabel(t))) },
                        colors = chip,
                        modifier = Modifier.testTag("prop-type-${t.id}"),
                    )
                }
            }
            when (type) {
                PropertyType.Text, PropertyType.Number -> OutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        error = null
                    },
                    label = { Text(stringResource(R.string.prop_value)) },
                    singleLine = type == PropertyType.Number,
                    colors = dropTextFieldColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = if (type == PropertyType.Number) KeyboardType.Decimal else KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth().testTag(PROP_VALUE_TAG),
                )
                PropertyType.Boolean -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = value == "true", onClick = { value = "true"; error = null }, label = { Text(stringResource(R.string.prop_yes)) }, colors = chip, modifier = Modifier.testTag("prop-yes"))
                    FilterChip(selected = value == "false", onClick = { value = "false"; error = null }, label = { Text(stringResource(R.string.prop_no)) }, colors = chip, modifier = Modifier.testTag("prop-no"))
                }
                PropertyType.Date -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (value.isEmpty()) stringResource(R.string.prop_no_date) else formatDate(value, locale),
                        color = if (value.isEmpty()) c.textSecondary else c.textPrimary,
                        modifier = Modifier.weight(1f).testTag("prop-date"),
                    )
                    TextButton(onClick = { picking = true }, colors = accentTextButtonColors(), modifier = Modifier.testTag("prop-pick-date")) {
                        Text(stringResource(R.string.prop_pick_date))
                    }
                }
            }
            error?.let { Text(stringResource(it, Properties.MAX_PER_NOTE), color = c.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("prop-error")) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, colors = accentTextButtonColors(), modifier = Modifier.testTag("prop-cancel")) { Text(stringResource(R.string.dialog_cancel)) }
                Button(
                    onClick = ::save,
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.testTag("prop-save"),
                ) { Text(stringResource(R.string.spaces_save)) }
            }
        }
    }

    if (picking) {
        val initial = runCatching { LocalDate.parse(value) }.getOrNull() ?: LocalDate.now()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { value = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                    error = null
                    picking = false
                }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }, colors = accentTextButtonColors()) { Text(stringResource(R.string.dialog_cancel)) } },
        ) { DatePicker(state = state) }
    }
}

internal fun typeLabel(type: PropertyType): Int = when (type) {
    PropertyType.Text -> R.string.prop_type_text
    PropertyType.Number -> R.string.prop_type_number
    PropertyType.Date -> R.string.prop_type_date
    PropertyType.Boolean -> R.string.prop_type_boolean
}
