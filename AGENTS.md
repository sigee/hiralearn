# AGENTS.md

Guidance for AI coding agents (and humans) working on **Moji**, the repository of the apps HiraLearn and KataLearn. See
`README.md` for what the apps do.

## Project

Native Android apps teaching Japanese kana (reading, writing, listening) with Memrise-style spaced repetition: **HiraLearn**
(hiragana, native words) and **KataLearn** (katakana, loanwords; ready, not released yet). They are one app built for two
scripts: same look, same behaviour, shared code, so a fix lands in both. Offline first; optional online sync is planned,
so keep the data model sync-friendly (see below).

- `core/` (package `hu.sigee.moji.core`): pure Kotlin/JVM library, **no Android dependencies**. Scheduler
  (`Scheduler.kt`), session engine (`StudySession.kt`), handwriting grader (`Handwriting.kt`), and the scripts:
  `KanaScript` (`Kana.kt`: catalogue, look-alikes, stroke data, bundled words, rōmaji conversion) with its two instances
  `Hiragana.kt` and `Katakana.kt`; stroke data in `src/main/resources/hiragana_strokes.txt` and `katakana_strokes.txt`. A script also has
  *marks* (`KanaScript.marks`, `KanaGroup.MARK`): the small tsu (っ, ッ) and, in katakana, the long-vowel mark ー.
  They appear only in words, have no card and no lesson, and are never the mixed-up kana of an answer.
- `shared/` (package `hu.sigee.moji`): Android library with everything the apps share. Jetpack Compose + Material 3 UI,
  Room persistence, ViewModels, manual DI (`AppContainer` in `MojiApplication.kt`), navigation-compose with string
  routes (`MojiActivity.kt`), all translations.
- `hiralearn/` (`hu.sigee.hiralearn`), `katalearn/` (`hu.sigee.katalearn`): the apps. Each only subclasses
  `MojiApplication` with its `AppFlavor` (script, word meanings, backup format, notification icon, version), and has its
  launcher icon, `app_name`, the texts that name it or its script, and its word meanings (`res/values*/words.xml`,
  `WordMeanings.kt`). It also declares empty subclasses of the shared classes the system knows by name, under names
  that **never change** once published: `<app package>.MainActivity` (`MojiActivity`; launchers and home-screen
  shortcuts point at it) and `<app package>.reminder.ReminderWorker` (`MojiReminderWorker`; WorkManager stores
  scheduled jobs by class name). `FlavorTest` pins both. Anything new of that kind (a receiver, a service, another
  worker) follows the same pattern. Common build setup for the apps (SDK levels, signing, versions, R8) is in the root
  `build.gradle.kts`.
- `tools/`: `kvg2txt.py` regenerates a script's stroke data from KanjiVG SVGs, `subset_fonts.py` the bundled font
  subsets (with `add_glyphs.py`), and `store/` renders each app's Play graphics and screenshots into
  `fastlane/<app>/metadata/android/` (`render.sh <app>`, `APP=<app> . screenshots.sh`).

## Commands

Requires JDK 17+ and the Android SDK (`ANDROID_HOME` or `local.properties` with `sdk.dir=...`).

```
./gradlew :core:test            # fast JVM tests for all learning logic; run after any core change
./gradlew :core:pitest          # mutation testing of core (~1 min); report in core/build/reports/pitest/
./gradlew :shared:testDebugUnitTest # JVM tests of app-side logic (shared/src/test): ViewModels and repositories run on
                                # Robolectric with an in-memory database and virtual time (`testing/TestApp.kt`;
                                # call `awaitSaves()` before reading what a ViewModel saved; they run as HiraLearn)
./gradlew :hiralearn:testDebugUnitTest :katalearn:testDebugUnitTest # each app's own pieces (FlavorTest)
./gradlew :hiralearn:connectedDebugAndroidTest # Compose UI tests on a device/emulator (hiralearn/src/androidTest);
                                # uninstalls the app afterwards, so to keep progress on the device use :hiralearn:installDebug
                                # :hiralearn:installDebugAndroidTest and `adb shell am instrument -w
                                # hu.sigee.hiralearn.test/androidx.test.runner.AndroidJUnitRunner`
./gradlew :hiralearn:assembleDebug    # build an app (APK in hiralearn/build/outputs/apk/debug/); :katalearn:… likewise
./gradlew :hiralearn:installDebug     # install on a connected device/emulator
./gradlew :hiralearn:assembleRelease  # R8-minified build; run (for both apps) when touching dependencies or resources
./gradlew :hiralearn:bundleRelease    # signed .aab for Google Play (hiralearn/build/outputs/bundle/release/)
```

Release signing uses the Play *upload key*. Put a `keystore.properties` in the project root (gitignored, as are
`*.jks`/`*.keystore`) with `storeFile` (path relative to the root), `storePassword`, `keyAlias` and `keyPassword`, or
set `HIRALEARN_STORE_FILE`, `HIRALEARN_STORE_PASSWORD`, `HIRALEARN_KEY_ALIAS` and `HIRALEARN_KEY_PASSWORD`. Without
either, release builds come out unsigned. Don't set `versionCode` or `versionName` by hand: the release workflow sets
them from its run number and the tag. A release is a `v1.2.3` tag on `master`, which releases both
apps with the same version (see README → Releasing); local builds are `0.0.0-dev`.

Backup (`shared/src/main/res/xml/data_extraction_rules.xml`, `backup_rules.xml`) includes only `hiralearn.db` (with WAL files) and the
`settings` prefs. A new database file or prefs file that holds user data must be added to both.

Always run `:core:test`, `:shared:testDebugUnitTest`, `:hiralearn:testDebugUnitTest`, `:katalearn:testDebugUnitTest`,
`:hiralearn:assembleDebug` and `:katalearn:assembleDebug` before calling a change done.
After changing learning logic in `core`, also run `:core:pitest`: it fails below a 90% mutation kill rate. If a new
mutant survives, add a test that pins the behaviour (see `MutationGapTest.kt`) rather than lowering the threshold.

## Rules

- **Learning logic belongs in `core`**, with unit tests in `core/src/test`. The app only displays state and persists
  `SessionUpdate`s. Don't put scheduling or grading decisions in ViewModels or composables.
- **Nothing in `core` or `shared` assumes a script.** Learning logic takes the `KanaScript` it works on; shared code gets
  it from `AppContainer.script` / `AppFlavor`. Never reference `Hiragana` or `Katakana` there (only tests and the app
  modules may), and keep script-specific data (catalogue, look-alikes, words) in the script object.
- **Kana ids are permanent** (`ka`, `shi`, `di`, `du`, …). They are database keys and future sync keys. Add new
  kana with new ids; never rename or reuse existing ones. The same sound has the same id in every script (か and カ are
  both `ka`); the apps keep separate databases, and backup files name their app (`AppFlavor.backupFormat`), so they
  never mix.
- **Word ids are permanent** too, and unique across apps (the `wordSpecs` of `Hiragana.kt` / `Katakana.kt`). Hiragana
  words are native words, katakana words are loanwords, as in real Japanese: never the same word in both scripts. A new
  word needs only catalogue kana and the script's marks (each where it can be read: っ before a consonant, ー after a
  vowel; hiragana words have no ー), a `word_<id>` string in every language in its app's
  `res/values*/words.xml`, and an entry in that app's `WordMeanings.kt` (`FlavorTest` checks both).
- **The learner's own words** live in Room (`custom_words`, ids `my-<uuid>`, soft-deleted), and their meanings (also
  overrides of bundled meanings) in `word_meanings`, one row per word and language (empty text = cleared). Anything that
  lists or asks words must use `WordRepository.all` / `allSnapshot()`, not `script.words`, and show meanings via
  `wordMeaning` / `wordMeaningOf`, which fall back to another language's meaning with its code (`MeaningLanguages`).
- **Core behaviour the user asked for (keep it):**
  - a new kana is introduced first, then tested;
  - a right answer pushes the next review further out;
  - a wrong answer brings it back sooner and re-asks it later in the same session;
  - a mix-up with another kana also marks *that* kana as not known and asks it again soon;
  - reading, writing and listening are separate cards;
  - Practice (nothing due) never pushes a card further out, but its mistakes and mix-ups do reset cards;
  - readable words have cards of their own (one per word and skill) and are asked between kana in Review and Practice,
    by the same rules: known words come back later, missed ones sooner.
- **Marks** have no card: readability and word cards look at `Word.cardKana` (the kana without marks), options never
  swap a mark, and a wrong mark is a wrong answer but no mix-up. A word with a mark explains it when new and in its
  feedback (`MarkNotes`). Typed readings accept a long vowel twice, with a dash or a macron (koohii, ko-hi-, kōhī).
- **Word cards** (`WordCards` in `WordQuiz.kt`, table `word_cards`) live in a map of their own, never mixed with kana
  cards; their `CardId.kanaId` holds the word id.
- **Database changes**: bump the `@Database` version, add a Room migration (never destructive fallback, since user
  progress must survive), commit the exported schema in `shared/schemas/`, and add a test from every older version to
  the new one in `MigrationTest.kt` (Robolectric, runs in `:shared:testDebugUnitTest`) that fills real rows and reads
  them back.
- **Sync readiness**: `review_events` is append-only with UUID ids and `syncedAt`, and `cards.updatedAt` is set on
  every change. Keep it that way.
- Multiple-choice options must never share a reading with the answer (`Kana.soundsLike`).
- **Translations**: every user-visible string lives in `shared/src/main/res/values/strings.xml` (English, default) and
  must also be added to `values-hu` (Hungarian) and `values-de` (German). Shared texts are neutral ("kana", "this app");
  a text that names the app or its script (`app_name`, `all_inked`, `group_titles`, `word_check_unsupported`, …) is
  overridden, in every language, by each app's `res/values*/strings.xml`, which hold nothing else. Use `stringResource` /
  `pluralStringResource`; never hardcode text in Compose. Lesson and group names are translated by index via
  `R.array.lesson_titles` / `R.array.group_titles` (`ui/Strings.kt`), so keep those arrays in lesson order (the same
  for every script).
  German durations follow "in", so plural forms use the dative ("Tagen").
- The bundled fonts are subsets: if a translation needs a new character, add it to `RANGES` in
  `tools/subset_fonts.py` and re-run it (it keeps every glyph already there unchanged). Noto Serif JP lacks
  ő/ű, which `tools/add_glyphs.py` builds from its own o/u and acute accent (`subset_fonts.py` runs it on both weights).
- Stroke data is KanjiVG, CC BY-SA 3.0. Keep the attribution (file header, README, Settings → About → Licences).
- Everything bundled must be credited in the Licences screen (`ui/settings/LicensesScreen.kt`, texts in `res/raw`):
  a new library goes into `library_names` (and needs its licence text if it isn't Apache 2.0), a new font into
  `font_copyrights`.

## Design: "Ink & Seal"

The app looks like a calligraphy desk. Keep new UI in this style; the building blocks are in `shared/.../ui/ink/`
(`Ink.kt`, `Brush.kt`) and the palette in `ui/theme/Theme.kt` (`LocalInkColors`, `LocalFeedbackColors`).

- **Paper**: every screen draws `Modifier.washiPaper()` and uses transparent Scaffold/TopAppBar containers. The theme
  provides `onSurface` as the default text colour, so text stays readable in night-ink (dark) mode.
- **Colour meaning**: sumi ink for content, indigo (`seal`) for the app colour and "strong/done" seals, matcha green
  for right / all caught up, vermilion **only** for wrong / not known. Never use red for decoration.
- **Progress = ink**: a kana goes faint outline (new) → pencil (learning) → ink (familiar) → full ink + OK seal
  (strong), via `inkLevel()` / `InkedKana`. Don't reintroduce coloured tiles.
- **Shapes**: no plain Material cards. Use `inkWash()` blobs for panels, `InkButton` (elliptic ink blot) for
  buttons, `ManuscriptSquare` for kana cells, `PaperOption` for answer choices, `Seal` for stamps.
- **Seals and marks contain no kanji** (the apps teach kana only): seals say "OK"; right/wrong are a brushed
  ○ / × (`BrushMark`).
- **Ink strokes** go through `brushPath()` (HAND = speed-based width for the learner, REFERENCE = calligraphic
  profile for model strokes).
- **Fonts**: `KanaFont` (Klee One, textbook handwriting) for every displayed kana, `SerifFont` (Noto Serif JP) for
  text. Both are subset to Latin and both kana scripts; re-run `tools/subset_fonts.py` if new characters are needed.

## Build setup gotchas

- **AGP 9 has built-in Kotlin**: don't apply `org.jetbrains.kotlin.android` in `app`. The root build declares
  `kotlin.jvm` (used by `core`) so all modules share one Kotlin Gradle plugin version.
- **compileSdk is 37.2**, set via `compileSdk { version = release(37) { minorApiLevel = 2 } }`, because
  Compose 1.13 requires API 37.1+. The SDK package is `platforms/android-37.2`
  (install with `cmdline-tools/latest/bin/android sdk install "platforms/android-37.2"`).
- Versions live in `gradle/libs.versions.toml`. Check the newest stable versions on Google Maven / Maven Central
  before bumping. AndroidX AARs declare a `minCompileSdk` that may force a compileSdk bump.

## Commits

Use [Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `perf:`, `refactor:`, `docs:`,
`build:`, `chore:`, `ci:`, `style:`, `test:`, with an optional scope (`fix(writing): ...`) and `!` for a breaking change.
Release notes are generated from them (`cliff.toml`), so write the subject for a reader of the notes: what changed for
the user, in the imperative ("add listening cards"). `feat`, `fix`, `perf`, `refactor` and `docs` appear in the notes;
the rest don't.

## Code style

Kotlin official style (`kotlin.code.style=official`, see `.editorconfig`), 4-space indent, max line ~140.
Keep comments for the *why*.
