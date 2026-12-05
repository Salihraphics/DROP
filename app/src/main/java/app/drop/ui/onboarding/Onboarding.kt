package app.drop.ui.onboarding

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.drop.DropApplication
import app.drop.R
import app.drop.data.CaptureWhere
import app.drop.data.ExperienceStyle
import app.drop.data.Familiarity
import app.drop.data.Personalization
import app.drop.data.ThemeMode
import app.drop.data.UseCase
import app.drop.experience.Capture
import app.drop.experience.captureOrder
import app.drop.ui.icons.ActionIcons
import app.drop.ui.icons.FormatIcons
import app.drop.ui.theme.DropLogoTile
import app.drop.ui.theme.DropTheme
import app.drop.ui.theme.accentTextButtonColors
import kotlinx.coroutines.launch

const val QUESTION_POOL_SIZE = 15
const val MORE_QUESTIONS_TAG = "more_questions"
const val PERSONALIZE_TAG = "personalize"
const val INTRO_TAG = "intro"

/** The three questions everyone is asked; "skip" leaves each unanswered. */
internal enum class Question { Use, Style, Familiar }

/** The optional follow-up questions, asked only after "Answer a few more". */
internal enum class Extra { Where, Voice, Speech, Paper, Links, Journal, LongWriting, Repeat, Reminders, Private, Echo, Theme }

internal class Point(val icon: ImageVector, @StringRes val text: Int)

internal class Page(@StringRes val title: Int, @StringRes val body: Int?, val points: List<Point>, val logo: Boolean = false)

/** True when the phone's animations are switched off. */
@Composable
fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember {
        runCatching { Settings.Global.getFloat(resolver, "animator_duration_scale", 1f) == 0f }.getOrDefault(false)
    }
}

/**
 * First launch: the optional questions, then the introduction shaped by the answers. Skipping the
 * questions still shows the introduction, which can then be skipped too.
 */
@Composable
fun OnboardingFlow(initial: Personalization, onFinished: (Personalization) -> Unit) {
    var answers by remember { mutableStateOf(initial) }
    var introducing by rememberSaveable { mutableStateOf(false) }
    var answered by rememberSaveable { mutableStateOf(false) }
    val reduced = rememberReducedMotion()
    AnimatedContent(
        targetState = introducing,
        transitionSpec = {
            if (reduced) EnterTransition.None togetherWith ExitTransition.None
            else fadeIn(tween(220)) togetherWith fadeOut(tween(160))
        },
        label = "onboarding",
    ) { intro ->
        if (intro) {
            IntroPages(answers, onDone = { onFinished(answers) }, allowSkip = !answered)
        } else {
            PersonalizeQuestions(
                initial = answers,
                editing = false,
                onDone = {
                    answers = it
                    answered = true
                    introducing = true
                },
                onSkip = { introducing = true },
            )
        }
    }
}

/** The personalisation questions, at first launch or from Settings ([editing]). */
@Composable
fun PersonalizeQuestions(initial: Personalization, editing: Boolean, onDone: (Personalization) -> Unit, onSkip: () -> Unit) {
    val c = DropTheme.colors
    val reduced = rememberReducedMotion()
    val app = LocalContext.current.applicationContext as DropApplication
    var step by rememberSaveable { mutableIntStateOf(0) }
    var useCases by rememberSaveable { mutableStateOf(initial.useCases.map { it.name }) }
    var style by rememberSaveable { mutableStateOf(initial.style?.name) }
    var familiar by rememberSaveable { mutableStateOf(initial.familiarity?.name) }
    var extras by rememberSaveable { mutableStateOf(initial.extras().map { (k, v) -> "$k=$v" }) }
    var extended by rememberSaveable { mutableStateOf(false) }
    var theme by rememberSaveable { mutableStateOf<String?>(null) }
    var echo by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var speech by rememberSaveable { mutableStateOf<String?>(null) }

    val extraMap = extras.associate { it.substringBefore('=') to it.substringAfter('=') }
    val current = Personalization(
        useCases = useCases.mapNotNull { n -> UseCase.entries.firstOrNull { it.name == n } }.toSet(),
        style = style?.let { n -> ExperienceStyle.entries.firstOrNull { it.name == n } },
        familiarity = familiar?.let { n -> Familiarity.entries.firstOrNull { it.name == n } },
    ).withExtras(extraMap)
    fun setExtra(key: String, value: String?) {
        extras = extras.filterNot { it.startsWith("$key=") } + listOfNotNull(value?.let { "$key=$it" })
    }

    val core = Question.entries.size
    // Which speech language is asked only of people who dictate.
    val visibleExtras = Extra.entries.filter { it != Extra.Speech || current.dictation == true }
    val count = if (extended) visibleExtras.size + core else core
    val finish: () -> Unit = {
        theme?.let { t -> ThemeMode.entries.firstOrNull { it.name == t } }?.let(app.settings::setThemeMode)
        echo?.let(app.settings::setEchoEnabled)
        speech?.let(app.settings::setSpeechLanguage)
        onDone(current)
    }
    BackHandler(enabled = step > 0) { step-- }

    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding().testTag(PERSONALIZE_TAG)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            StepBar(step, count, Modifier.weight(1f))
            TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp).testTag("personalize-skip"), colors = accentTextButtonColors()) {
                Text(stringResource(if (editing) R.string.dialog_cancel else R.string.onb_skip))
            }
        }
        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f),
            transitionSpec = { slide(targetState > initialState, reduced) },
            label = "question",
        ) { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                if (s == 0 && !editing) {
                    DropLogoTile(48.dp)
                    Spacer(Modifier.height(16.dp))
                }
                if (s < core) {
                    when (Question.entries[s]) {
                        Question.Use -> {
                            Title(R.string.personal_use_title)
                            Text(stringResource(R.string.personal_use_hint), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(16.dp))
                            listOf(
                                UseCase.Notes to R.string.use_notes, UseCase.Tasks to R.string.use_tasks, UseCase.Study to R.string.use_study,
                                UseCase.Projects to R.string.use_projects, UseCase.Research to R.string.use_research,
                            ).forEach { (u, label) ->
                                val on = u.name in useCases
                                Choice(stringResource(label), null, on, multiple = true, tag = "use-${u.name}") {
                                    useCases = if (on) useCases - u.name else useCases + u.name
                                }
                            }
                        }
                        Question.Style -> {
                            Title(R.string.personal_style_title)
                            Spacer(Modifier.height(16.dp))
                            listOf(
                                Triple(ExperienceStyle.Simple, R.string.style_simple, R.string.style_simple_desc),
                                Triple(ExperienceStyle.Organized, R.string.style_organized, R.string.style_organized_desc),
                                Triple(ExperienceStyle.Explore, R.string.style_explore, R.string.style_explore_desc),
                            ).forEach { (v, label, desc) ->
                                Choice(stringResource(label), stringResource(desc), style == v.name, multiple = false, tag = "style-${v.name}") {
                                    style = if (style == v.name) null else v.name
                                }
                            }
                        }
                        Question.Familiar -> {
                            Title(R.string.personal_familiar_title)
                            Spacer(Modifier.height(16.dp))
                            listOf(Familiarity.New to R.string.fam_new, Familiarity.Regular to R.string.fam_regular, Familiarity.Experienced to R.string.fam_experienced)
                                .forEach { (v, label) ->
                                    Choice(stringResource(label), null, familiar == v.name, multiple = false, tag = "familiar-${v.name}") {
                                        familiar = if (familiar == v.name) null else v.name
                                    }
                                }
                        }
                    }
                } else {
                    val extra = visibleExtras[s - core]
                    Title(extraTitle(extra))
                    Text(stringResource(extraHint(extra)), color = c.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    when (extra) {
                        Extra.Where -> CaptureWhere.entries.forEach { w ->
                            val label = when (w) {
                                CaptureWhere.OnTheGo -> R.string.extra_where_go
                                CaptureWhere.Desk -> R.string.extra_where_desk
                                CaptureWhere.Both -> R.string.extra_where_both
                            }
                            Choice(stringResource(label), null, extraMap["where"] == w.name, multiple = false, tag = "where-${w.name}") {
                                setExtra("where", if (extraMap["where"] == w.name) null else w.name)
                            }
                        }
                        Extra.Speech -> listOf("tr-TR" to R.string.extra_speech_tr, "en-US" to R.string.extra_speech_en).forEach { (tag, label) ->
                            Choice(stringResource(label), null, speech == tag, multiple = false, tag = "speech-$tag") {
                                speech = if (speech == tag) null else tag
                            }
                        }
                        Extra.Echo -> YesNo(echo) { echo = it }
                        Extra.Theme -> listOf(ThemeMode.System to R.string.theme_system, ThemeMode.Light to R.string.theme_light, ThemeMode.Dark to R.string.theme_dark)
                            .forEach { (mode, label) ->
                                Choice(stringResource(label), null, theme == mode.name, multiple = false, tag = "theme-${mode.name}") {
                                    theme = if (theme == mode.name) null else mode.name
                                }
                            }
                        else -> {
                            val key = extraKey(extra)
                            YesNo(extraMap[key]?.toBooleanStrictOrNull()) { setExtra(key, it?.toString()) }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) {
                TextButton(onClick = { step-- }, modifier = Modifier.heightIn(min = 48.dp).testTag("personalize-back"), colors = accentTextButtonColors()) {
                    Text(stringResource(R.string.onb_back))
                }
            }
            Spacer(Modifier.weight(1f))
            val last = step == count - 1
            val advance: () -> Unit = { if (last) finish() else step++ }
            if (!last && !extended) {
                TextButton(
                    onClick = {
                        extended = true
                        step++
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag(MORE_QUESTIONS_TAG),
                    colors = accentTextButtonColors(),
                ) { Text(stringResource(R.string.onb_more_questions)) }
            } else if (step >= core) {
                TextButton(onClick = advance, modifier = Modifier.heightIn(min = 48.dp).testTag("personalize-skip-question"), colors = accentTextButtonColors()) {
                    Text(stringResource(R.string.onb_skip_question))
                }
            }
            PrimaryButton(stringResource(if (last && editing) R.string.onb_save else R.string.onb_continue), Modifier.testTag("personalize-next"), advance)
        }
    }
}

@Composable
private fun YesNo(value: Boolean?, onChange: (Boolean?) -> Unit) {
    Column {
        Choice(stringResource(R.string.prop_yes), null, value == true, multiple = false, tag = "answer-yes") { onChange(if (value == true) null else true) }
        Choice(stringResource(R.string.prop_no), null, value == false, multiple = false, tag = "answer-no") { onChange(if (value == false) null else false) }
    }
}

internal fun extraKey(e: Extra): String = when (e) {
    Extra.Voice -> "dictation"
    Extra.Paper -> "paper"
    Extra.Links -> "links"
    Extra.Journal -> "journal"
    Extra.LongWriting -> "long_writing"
    Extra.Repeat -> "repeat_notes"
    Extra.Reminders -> "reminders"
    Extra.Private -> "private_notes"
    Extra.Where -> "where"
    Extra.Speech, Extra.Echo, Extra.Theme -> e.name.lowercase()
}

@StringRes
private fun extraTitle(e: Extra): Int = when (e) {
    Extra.Voice -> R.string.extra_voice_title
    Extra.Paper -> R.string.extra_paper_title
    Extra.Links -> R.string.extra_links_title
    Extra.Journal -> R.string.extra_journal_title
    Extra.LongWriting -> R.string.extra_long_title
    Extra.Repeat -> R.string.extra_repeat_title
    Extra.Reminders -> R.string.extra_reminders_title
    Extra.Private -> R.string.extra_private_title
    Extra.Where -> R.string.extra_where_title
    Extra.Speech -> R.string.extra_speech_title
    Extra.Echo -> R.string.extra_echo_title
    Extra.Theme -> R.string.extra_theme_title
}

@StringRes
private fun extraHint(e: Extra): Int = when (e) {
    Extra.Voice -> R.string.extra_voice_hint
    Extra.Paper -> R.string.extra_paper_hint
    Extra.Links -> R.string.extra_links_hint
    Extra.Journal -> R.string.extra_journal_hint
    Extra.LongWriting -> R.string.extra_long_hint
    Extra.Repeat -> R.string.extra_repeat_hint
    Extra.Reminders -> R.string.extra_reminders_hint
    Extra.Private -> R.string.extra_private_hint
    Extra.Where -> R.string.extra_where_hint
    Extra.Speech -> R.string.extra_speech_hint
    Extra.Echo -> R.string.extra_echo_hint
    Extra.Theme -> R.string.extra_theme_hint
}

private fun slide(forward: Boolean, reduced: Boolean): ContentTransform {
    if (reduced) return EnterTransition.None togetherWith ExitTransition.None
    val dir = if (forward) 1 else -1
    return (slideInHorizontally(tween(260)) { it / 6 * dir } + fadeIn(tween(260))) togetherWith
        (slideOutHorizontally(tween(200)) { -it / 6 * dir } + fadeOut(tween(160)))
}

@Composable
private fun Title(@StringRes text: Int) {
    Text(
        stringResource(text),
        modifier = Modifier.padding(bottom = 6.dp).semantics { heading() },
        color = DropTheme.colors.textPrimary,
        style = MaterialTheme.typography.headlineSmall,
    )
}

@Composable
private fun Choice(label: String, description: String?, selected: Boolean, multiple: Boolean, tag: String, onToggle: () -> Unit) {
    val c = DropTheme.colors
    val border by animateColorAsState(if (selected) c.accentContent else c.border, label = "choice")
    val select = if (multiple) {
        Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
    } else {
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onToggle)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).then(select).testTag(tag),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) c.accentSubtle else c.surface,
        border = BorderStroke(1.dp, border),
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (multiple) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) c.accent else c.background)
                        .border(1.dp, if (selected) c.accent else c.textSecondary, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.onAccent)
                }
            } else {
                RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.accentContent, unselectedColor = c.textSecondary))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
                if (description != null) Text(description, color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun StepBar(step: Int, count: Int, modifier: Modifier = Modifier) {
    val c = DropTheme.colors
    val label = stringResource(R.string.onb_step, step + 1, count)
    Row(modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until count) {
            val color by animateColorAsState(if (i <= step) c.accentContent else c.border, label = "step")
            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(color))
        }
    }
}

@Composable
private fun PrimaryButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = DropTheme.colors
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
    ) { Text(text) }
}

/** The introduction pages, ordered and chosen by the answers. */
internal fun pages(p: Personalization): List<Page> {
    val captureText = mapOf(
        Capture.Note to Point(Icons.Filled.Add, R.string.onb_cap_note),
        Capture.Task to Point(Icons.Filled.CheckCircle, R.string.onb_cap_task),
        Capture.Link to Point(ActionIcons.Link, R.string.onb_cap_link),
        Capture.Voice to Point(ActionIcons.Mic, R.string.onb_cap_voice),
        Capture.Scan to Point(ActionIcons.Document, R.string.onb_cap_scan),
    )
    val organise = mutableListOf(
        Point(ActionIcons.Library, R.string.onb_org_library),
        Point(Icons.Filled.Search, R.string.onb_org_search),
        Point(ActionIcons.Spaces, R.string.onb_org_projects),
        Point(ActionIcons.FitScreen, R.string.onb_org_canvas),
    )
    if (UseCase.Projects in p.useCases || p.style == ExperienceStyle.Organized) organise.add(0, organise.removeAt(2))
    val rediscover = mutableListOf(
        Point(ActionIcons.Schedule, R.string.onb_re_resurface),
        Point(ActionIcons.Bolt, R.string.onb_re_echo),
        Point(ActionIcons.Link, R.string.onb_re_links),
    )
    if (p.style == ExperienceStyle.Explore || UseCase.Research in p.useCases) rediscover.add(0, rediscover.removeAt(1))
    if (p.reminders == true) rediscover.add(0, rediscover.removeAt(rediscover.indexOfFirst { it.text == R.string.onb_re_resurface }))

    val interests = buildList {
        if (p.longWriting == true) {
            add(
                Page(
                    R.string.onb_write_title, R.string.onb_write_body,
                    listOf(Point(FormatIcons.Title, R.string.onb_write_format), Point(FormatIcons.Fullscreen, R.string.onb_write_focus), Point(FormatIcons.History, R.string.onb_write_history)),
                ),
            )
        }
        if (p.repeatNotes == true || p.journal == true) {
            add(
                Page(
                    R.string.onb_templates_title, R.string.onb_templates_body,
                    listOfNotNull(Point(FormatIcons.Template, R.string.onb_templates_point), if (p.journal == true) Point(ActionIcons.Schedule, R.string.onb_journal_point) else null),
                ),
            )
        }
        if (p.privateNotes == true) {
            add(Page(R.string.onb_vault_title, R.string.onb_vault_body, listOf(Point(Icons.Filled.Lock, R.string.onb_vault_point), Point(Icons.Filled.Warning, R.string.onb_vault_warning))))
        }
    }
    val privacy = Page(
        R.string.onb_privacy_title, null,
        listOf(Point(Icons.Filled.Lock, R.string.onb_privacy_local), Point(ActionIcons.Document, R.string.onb_privacy_backup), Point(Icons.Filled.Warning, R.string.onb_privacy_loss)),
    )
    if (p.familiarity == Familiarity.Experienced) {
        return listOf(
            Page(R.string.onb_welcome_title, null, emptyList(), logo = true),
            Page(
                R.string.onb_diff_title, null,
                listOf(
                    Point(ActionIcons.Bolt, R.string.onb_diff_echo), Point(FormatIcons.History, R.string.onb_diff_history),
                    Point(FormatIcons.Filter, R.string.onb_diff_collections), Point(FormatIcons.Export, R.string.onb_diff_portable),
                ),
            ),
        ) + interests + privacy
    }
    val newcomer = p.familiarity == Familiarity.New
    return listOf(
        Page(R.string.onb_welcome_title, R.string.onb_welcome_body, emptyList(), logo = true),
        Page(R.string.onb_capture_title, R.string.onb_capture_body, captureOrder(p).map { captureText.getValue(it) }),
        Page(R.string.onb_organize_title, if (newcomer) R.string.onb_organize_body_new else null, organise),
        Page(R.string.onb_rediscover_title, if (newcomer) R.string.onb_rediscover_body_new else null, rediscover),
    ) + interests + privacy
}

/** The introduction, page by page. [allowSkip] offers "Skip" before the last page. */
@Composable
fun IntroPages(personalization: Personalization, onDone: () -> Unit, allowSkip: Boolean = true) {
    val c = DropTheme.colors
    val reduced = rememberReducedMotion()
    val list = remember(personalization) { pages(personalization) }
    val pager = rememberPagerState { list.size }
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { target ->
        scope.launch { if (reduced) pager.scrollToPage(target) else pager.animateScrollToPage(target) }
    }
    val last = pager.currentPage == list.lastIndex
    BackHandler(enabled = pager.currentPage > 0) { go(pager.currentPage - 1) }

    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding().testTag(INTRO_TAG)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Dots(pager.currentPage, list.size, reduced, Modifier.weight(1f))
            if (!last && allowSkip) {
                TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp).testTag("intro-skip"), colors = accentTextButtonColors()) {
                    Text(stringResource(R.string.onb_skip))
                }
            }
        }
        HorizontalPager(pager, modifier = Modifier.weight(1f)) { index ->
            val page = list[index]
            val shown by animateFloatAsState(
                if (pager.currentPage == index) 1f else 0f,
                animationSpec = tween(if (reduced) 0 else 320),
                label = "page",
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .graphicsLayer {
                        alpha = shown * 0.65f + 0.35f
                        translationY = (1f - shown) * 24.dp.toPx()
                    }
                    .testTag("intro-page-$index"),
            ) { PageContent(page) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pager.currentPage > 0) {
                TextButton(onClick = { go(pager.currentPage - 1) }, modifier = Modifier.heightIn(min = 48.dp).testTag("intro-back"), colors = accentTextButtonColors()) {
                    Text(stringResource(R.string.onb_back))
                }
            }
            Spacer(Modifier.weight(1f))
            PrimaryButton(stringResource(if (last) R.string.onb_finish else R.string.onb_continue), Modifier.testTag("intro-next")) {
                if (last) onDone() else go(pager.currentPage + 1)
            }
        }
    }
}

@Composable
private fun ColumnScope.PageContent(page: Page) {
    val c = DropTheme.colors
    if (page.logo) {
        DropLogoTile(88.dp, Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(28.dp))
    }
    Text(
        stringResource(page.title),
        modifier = Modifier.fillMaxWidth().semantics { heading() },
        color = c.textPrimary,
        style = MaterialTheme.typography.headlineMedium,
        textAlign = if (page.logo) TextAlign.Center else TextAlign.Start,
    )
    page.body?.let {
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(it),
            modifier = Modifier.fillMaxWidth(),
            color = c.textSecondary,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = if (page.logo) TextAlign.Center else TextAlign.Start,
        )
    }
    if (page.points.isNotEmpty()) Spacer(Modifier.height(20.dp))
    page.points.forEach { point ->
        Row(Modifier.fillMaxWidth().widthIn(max = 560.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.accentSubtle), contentAlignment = Alignment.Center) {
                Icon(point.icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = c.textPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Text(stringResource(point.text), modifier = Modifier.weight(1f).padding(top = 2.dp), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun Dots(current: Int, count: Int, reduced: Boolean, modifier: Modifier = Modifier) {
    val c = DropTheme.colors
    val label = stringResource(R.string.onb_step, current + 1, count)
    Row(modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until count) {
            val width by animateDpAsState(if (i == current) 22.dp else 8.dp, tween(if (reduced) 0 else 220), label = "dot")
            Box(Modifier.width(width).height(8.dp).clip(CircleShape).background(if (i == current) c.accentContent else c.border))
        }
    }
}
