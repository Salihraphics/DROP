# Feature parity with DROP 0.10.0

The DROP source was rebuilt from the 0.10.0 release build. This file tracks every 0.10.0
feature against the rebuilt code. DROP stays in beta until every row is **Done** and the
release gates at the end are met.

**Done** means rebuilt and covered by automated tests. **Partial** lists what is still missing.
Nothing here has been tested on a real phone yet.

## Foundations

| Area | Status | Evidence |
|---|---|---|
| Database schema 7, all tables and indexes | Done | Room identity hash equals 0.10.0's (`a7697d07…`) |
| All 155 database queries | Done | Generated SQL compared with 0.10.0: no differences |
| Migrations 1→7 | Done | `MigrationTest` opens libraries from versions 1, 4 and 6 |
| Backup format 3, reading formats 1–3 | Done | `BackupTest` (13 tests), including a backup written by 0.10.0's own code that restores completely |
| Rich text model and Markdown storage | Done | `RichTextGoldenTest`: 6,500 cases recorded from 0.10.0's own code |
| Search folding (Turkish ı/İ, accents) | Done | `SearchTest`, `LibraryStateTest` |
| Settings and personalisation storage (same keys) | Done | `AppSettingsTest` |
| Theme, palette, typography, note fonts | Done | Exact colours read from the 0.10.0 build |
| DROP's icons (47) | Done | Generated from 0.10.0's own path data |
| App icon | Done | The green D mark on black, with a monochrome layer for themed icons; also shown in the Home top bar |
| Strings, English and Turkish (964 / 962 + 47 plurals) | Done | Copied from the 0.10.0 build |

## Features

| Feature | Status | Missing |
|---|---|---|
| Home (Dashboard) | Partial | Top bar, search box, section order, ECHO and projects done (personalisation rules match 0.10.0 on 3,000 cases, `ExperienceGoldenTest`). Capture buttons follow the personalised order; Scan and Voice are back. Missing: link capture; tips; due-reminder banner; exact 0.10.0 layout |
| Library | Partial | Top bar, selection bar, command palette and the Tasks/Links/Pinned/search requests from Home and the palette restored as in 0.10.0, bulk Projects… and bulk export (Markdown .zip) done. Missing: bulk property, due-reminder banner, attachment indicators; the spaces menu offers only the spaces rebuilt so far |
| Note editor | Partial | Export… (Markdown, text or PDF; save or share) is back in the menu. Aliases & properties are back (menu and summary under the title), and so are Link to a note… and the links/backlinks section under the text. Missing: reminders, Focus Writer, outline and counts; the rest of the editor menu (resurface, Focus Writer) |
| Tasks by day, completed today, reopen | Done | `NoteEditorViewModelTest`, `CoreFlowUiTest` |
| Trash | Done | `CoreFlowUiTest` |
| Settings | Partial | ECHO, Vault, Voice Dump, note history and the Import & export entry done. Missing: personalisation, introduction, What's new and Resurface entries |
| Backup export and import (UI) | Done | Logic tested; UI reachable from Settings |
| Onboarding and What's New | Not yet | |
| Template Studio | Done | The six built-in templates as in 0.10.0, plus Monthly budget (new in 0.11, see below). `TemplatesTest` (412 cases match 0.10.0 exactly), `TemplatesUiTest`. Opened from the Library spaces menu; the command palette entry returns with the palette |
| ECHO | Done | Engine matches 0.10.0 on 150 recorded libraries (`EchoGoldenTest`); live index, memory and switch (`EchoRepositoryTest`); Home suggestions, related notes under a note and the Settings switch (`EchoUiTest`). ECHO in the Resurface screen returns with that screen |
| Projects | Done | Projects list, project page (rename, add and remove notes, delete keeps the notes), Home section, a note's Projects from its menu and bulk Projects… from a selection (`ProjectsUiTest`). Export as Markdown (.zip) from the project menu |
| Daily Log screen | Not yet | |
| Idea Canvas | Done | Canvas list and canvas: add notes, text blocks, drag, nudge (accessibility actions), connect, shape and colour, remove (the note stays), rename, delete (notes stay), pinch and buttons to zoom, show all, remembered view. Viewport maths match 0.10.0 on 2,000 recorded cases (`CanvasTest`), `CanvasUiTest`. Dragging and pinching were not exercised by a test; check them on a phone |
| Connected notes and backlinks | Done | Under the note's text, "Links in this note" shows each [[link]] as a chip: a linked note opens; a title several notes share asks which one; a missing note can be created (empty, with that title) and opened; a note in Trash can be restored and opened. "Linked from" lists the notes (outside Trash) that link here. Editor menu → Link to a note… picks a note and adds [[its title]] at the end of the text, linked to that exact note. Links are worked out again each time the note is saved. 0.10.0 had no suggestions while typing; neither does this. Tests: `LinkResolverTest`, `LinksUiTest` |
| Aliases and properties | Done | Editor menu → Aliases & properties opens the full-screen sheet; a one-line summary under the note ("Also: …" · Name: value) opens it too. Aliases: up to 20, never the title, never twice (case and accents ignored); an alias another note already has is accepted with the 0.10.0 warning. Properties: text, number, date (date picker) or yes/no, up to 30 per note, values stored in one form; a name in use elsewhere is suggested and starts with the type most notes give it. Difference: adding/editing a property happens in place in the sheet instead of a dialog over it (same fields, same rules). Tests: `PropertiesTest`, `MetadataTest`, `MetadataUiTest` |
| Smart Collections | Done | Spaces menu and palette → Smart Collections: a list with each collection's rules in words and its note count; a collection shows the notes matching its rules now (most recently edited first) with Edit rules / Rename / Delete; the editor has a name, All/Any, up to 20 rules (text or alias, title, kind, task state, pinned, project, created, last edited, attachments, reminder, linked, property with equals/more/less/contains/set/yes-no) and a live preview of up to 8 matches. Rules are stored in 0.10.0's JSON (version 1), so collections in old backups open unchanged; rules from a newer version are said to be unreadable rather than guessed; an unfinished rule is ignored, never treated as "nothing". Unsaved edits survive the app being closed and ask before being discarded. Tests: `SmartRulesTest`, `CollectionsUiTest` |
| Knowledge Health | Not yet | |
| Time Machine (note history) | Done | Before an edit is written, the previous text is kept at most every 10 minutes (empty or unchanged text never), up to 50 versions per note and 2,000 in all. History from the editor menu lists versions; each opens as the version or as the line changes since, and Restore keeps the current text as a version first. "Add to note" from a scan keeps a version too. Settings shows how much is stored and clears it. Line differences match 0.10.0 on 1,505 recorded cases (`HistoryTest`), `HistoryUiTest` |
| Command palette | Partial | Weekly review (new in 0.11) added after the original commands. Screen, keyboard keys, Ctrl+K on Home and the button on Home and the Library done (`PaletteGoldenTest`: 1,200 recorded queries match 0.10.0; `PaletteUiTest`). Offers only the commands rebuilt so far: Import & export and Smart Collections are back; Resurface, Daily Log and Knowledge Health join as they return |
| Import & Export (Markdown, ZIP, PDF) | Done, fixed | Portable archive (every note as Markdown with front matter, attachments, a full backup and a README), DROP backup, one note as Markdown, text or PDF (save or share), project and selection archives, and Markdown/text/ZIP import with a preview that marks notes already in DROP or looking the same; importing only adds. Markdown export, text export, file names and import parsing match 0.10.0 on 991 recorded cases (`PortabilityGoldenTest`); `PortabilityTest`, `PortabilityUiTest`. **1.0 brief P0.1, empty export files**: in 0.10.0 the note export dialog closed itself before the file picker answered, taking the code waiting for the answer with it, so the file the system had just created was never written. Now the pickers belong to the screen, every write runs to the end even if the screen closes, counts only once flushed and closed, treats an empty result as a failure, falls back for storage that refuses "wt", and deletes a file it couldn't fill. The Settings backup uses the same writer. `PortabilityUiTest` reproduces the 0.10.0 sequence. Not tested on a phone yet: real storage providers (Drive, SD card) |
| Vault | Done | Passphrase setup with the no-recovery acknowledgement, unlock with a 30-second cooldown after every 5 wrong tries, encrypted list with search, notes that save as you type, change passphrase, delete Vault, erase after a forgotten passphrase. Locks on leaving DROP, screen off, leaving the Vault and after 5 minutes idle; the editor drops its plaintext on lock. Vault screens and dialogs block screenshots. Opens from Settings and the command palette. `VaultTest`: a vault sealed by 0.10.0 opens and records encode byte-identically; `VaultUiTest`: create, write, lock, wrong and right passphrase, no plaintext in the file, lock on stop, erase |
| Paper Capture and OCR | Done, improved | Take a photo, choose an image or a PDF; preview, title, save as a note or attach to one (editor menu "Add scan or file", Home's Scan button, the command palette). Text is read on the phone in the background (English and Turkish, up to 30 PDF pages), survives restarts, and is searchable. **Improved over 0.10.0**: the sheet is found and straightened, clear columns are read one after the other, Sauvola thresholding handles shadows, sideways pages are turned, and wrapped lines are rejoined. On 33 phone-photo test pages character errors fell from 23.1% to 1.0% (word errors 50.8% to 4.8%); the benchmark harness `OcrBenchHarness` runs the real pipeline when given `-DocrBench`. A phone without the native OCR library marks files "couldn't read" instead of crashing. Tests: `PagePrepTest`, `OcrQueueTest`, `PaperCaptureTest`. Not tested on a phone yet: real camera photos |
| Voice Dump | Done, improved | Transcribe (on-device, or the phone's speech service only when allowed) or record audio (AAC, up to 30 minutes), keeps listening through pauses, keeps what was heard after an error, review and edit before saving, saves a text note or a voice note without duplicates on retry, stops and keeps on leaving the app, launcher shortcut starts at once, Home's Voice button and the palette. Settings has the speech-service switch. **1.0 brief P1.4**: transcription and recording are clearly separate; when transcription can't run, the screen says why and offers *Record audio instead*, *Use the phone's speech service* (with the privacy warning first) and, on Android 13+, *Download speech for this language*; a failing capability check no longer hides an available speech service; nothing is ever shown as transcribed that wasn't heard. The microphone permission and the speech-service query were missing from the rebuilt manifest and are back. Tests: `VoiceTest`, `VoiceUiTest`. Not tested on a phone yet: real speech recognition and recording |
| Resurface (reminders) | Partial | Scheduling, alarms and notifications done; Resurface screen and reminder dialog missing |
| Share to DROP | Done | Text and links shared from other apps are saved at once (subject as title, unless it is already in the text or is a link), very long shares keep the first 100,000 characters without breaking an emoji, a repeat within a minute keeps one note and says "Already saved", rotating never saves twice; the sheet offers Open and Done. Parsing matches 0.10.0 on 294 recorded shares (`ShareTest`), `ShareUiTest` |
| Quick capture | Done | The window the widgets open; see Widgets |
| Widgets (quick capture, recent, tasks) | Done | Quick capture (note, task), recent notes (date and link host, rows fit the widget's height and text size) and open tasks (count in the title, tick to complete without opening DROP). Follow DROP's light or dark theme, redraw shortly after notes change and when the theme changes. The quick capture window saves a note or a task (first line as the title), shows a link it found, and never saves twice on a retry. Tests: `WidgetsTest`, `QuickCaptureUiTest`. Not tested on a phone yet: placing widgets on a real launcher |
| Attachment screens (list, viewer, audio player) | Done | List in the editor, attachment screen with preview, PDF pages, open in another app, delete, and the text section (copy, add to note, correct and save, read again with a warning when corrected). Voice notes play in the audio player (pauses when DROP leaves the screen) |

## New in 0.11 (not in 0.10.0)

Added at the owner's request after the parity work above. None of these replace an original feature.

| Feature | Status | Notes |
|---|---|---|
| Automatic backup | Done | Settings → Backup → Automatic backup. Asks for a folder with the system folder chooser and keeps permission for it; every day or every week (a scheduled job checks every 6 hours, and DROP checks when opened) it writes the same JSON backup as Export backup, named `drop-auto-<date>-<time>.json`, then removes DROP's own automatic backups beyond the newest 3, 7 or 30. Files with any other name are never touched, and a failed run removes nothing. Back up now, change folder, and a plain message when the folder can't be reached or written. Attachments aren't included, as with Export backup. Tests: `AutoBackupTest` (schedule, restore, pruning, failures), `AutoBackupUiTest`. Not tested on a phone yet: real folders and the job after a reboot |
| Weekly review | Done | Open tasks oldest first and the last 7 days' notes that aren't in a project, each with Done, Add to project, Trash (with undo) or Keep, and a short summary of the week. Home offers it from the chosen weekday (Settings → Weekly review) until it is finished or skipped for the week; it also opens from the spaces menu and the command palette (the palette's 0.10.0 commands still match the recording; Weekly review is added after them). Tests: `WeeklyReviewTest`, `ReviewUiTest` |
| Budget helpers | Done | Light budgeting inside notes, not a separate budget app. **Note totals**: lines ending with an amount ("Rent 12.000 ₺", "- Market: 3.450,50") are added up under the note once any line names a currency (₺, TL, $, €, £ or a code), so ordinary notes with dates, versions or phone numbers never turn into sums; several currencies are totalled separately; lines called Total/Toplam/"=" aren't added; Turkish and English number styles both read; tapping the total lists the lines. **Project totals**: number properties (e.g. Amount) are summed over a project's notes outside Trash and shown at the top of the project. **Monthly budget** template (income as is, spending with a minus; the total is what's left). **Receipt amount**: when text read from a scan has a TOPLAM/TOTAL line (never ARA TOPLAM, KDV or tax lines), the attachment screen offers it as the note's Amount property; the amount is shown in a field to check against the receipt and nothing is saved until confirmed. Tests: `AmountsTest`, `ReceiptsTest`, `BudgetUiTest`; `TemplatesTest` now expects 0.10.0's six templates plus this one. Not tested on a phone yet: real receipts |

## Release gates for 1.0.0

- [ ] Every feature above is Done, with regression tests.
- [ ] The 1.0 brief's fixes are made (empty export files, OCR, Voice Dump availability, and so on). Empty export files (P0.1), OCR quality and Voice Dump availability (P1.4) are done; Template Studio crashes and rich-text selection formatting still to check.
- [ ] A real 0.10.0 backup restores completely into the rebuilt app. (A backup written by 0.10.0's own code restores completely in `BackupTest`; a file exported on a phone has not been tried yet.)
- [ ] Release signing decided and verified (the 0.10.0 key could not be recovered; see below).
- [ ] Release build, lint and the full test suite pass.
- [ ] Tested on real phones.

### Signing

0.10.0 was signed with an Android debug key (certificate SHA-256
`a6597e5a602846bef7de75d52a2855455665567e5f50a855aab923edaa4b8dc6`). That key existed only on
the build machine that was lost. Every reachable source was searched and it was not found. An
APK contains only the public certificate, never the private key, so it can't be recovered from
the APK. No new release key has been created yet.
