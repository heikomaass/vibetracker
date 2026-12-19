# Architektur

Das Dokument richtet sich an alle, die am Code weiterarbeiten. Installation und Tests stehen in der [README](README.md).

## Überblick

Eine einzelne App. Netzwerk nutzt sie nur für die Notebook-Erfassung, und auch nur, wenn sie eingeschaltet ist (Abruf von ntfy). Die Schichten:

```
ui/          Jetpack Compose Screens + ViewModels (StateFlow)
  │
  ▼
data/        Repository, Room-Datenbank, DataStore, Datei-Import/-Export
  │
  ▼
domain/      Reine Kotlin-Logik: Saldo, Feiertage, Urlaub. Keine Android-Abhängigkeiten.
```

`notification/` sitzt neben `ui/` und hält Timer und Benachrichtigung synchron. `location/` kapselt Google Play Services (Geofence, GPS-Position). `notebook/` holt die Sperr-Meldungen des Arbeitsnotebooks ab.

**Grundregel:** Was gerechnet wird, steht in `domain/` und ist mit JVM-Unit-Tests abgedeckt. ViewModels setzen nur Daten und Rechenlogik zusammen und bereiten sie für die Anzeige auf.

## Tech-Stack

| Bereich | Wahl |
|---|---|
| Sprache / UI | Kotlin 2.4, Jetpack Compose, Material 3 (1.4) |
| Build | Gradle 9.6 (Kotlin DSL, Version Catalog `gradle/libs.versions.toml`), AGP 9.3 mit eingebautem Kotlin |
| SDK | `compileSdk`/`targetSdk` 36 (Android 16), `minSdk` 26 (wegen `java.time`) |
| DI | Hilt (KSP) |
| Persistenz | Room (Tracking-Daten), DataStore Preferences (nur Darstellung) |
| Navigation | Navigation Compose mit String-Routen |
| Serialisierung | kotlinx.serialization (JSON-Backup, Büro-Protokoll) |
| Standort | Google Play Services Location (Geofencing, Fused Location) |
| Tests | JUnit 4 (JVM), AndroidX Test (Room, instrumentiert) |

## Paketstruktur

```
de.maass.zeiterfassung
├── ZeiterfassungApp.kt        Hilt-Application; legt Standarddaten an, stellt die Benachrichtigung wieder her
├── MainActivity.kt            Edge-to-Edge, Theme aus UiPreferences, AppNavigation
├── di/AppModule.kt            Room-Datenbank, java.time.Clock
├── domain/
│   ├── Models.kt              WorkEntry, Absence, WorkSchedule, VacationAllowance, AppSettings
│   ├── HolidayCalendar.kt     Feiertage je Bundesland (Osterformel + Landesregeln)
│   ├── WorkCalendar.kt        Sollminuten pro Datum (versionierte Sollzeit + Feiertage)
│   ├── BalanceCalculator.kt   Ist/Soll/Gutschrift/Saldo pro Tag und gesamt
│   ├── VacationCalculator.kt  Urlaubskonto in Tagen
│   ├── AbsencePeriods.kt      Abwesenheitstage zu Zeiträumen gruppieren
│   ├── TrackingData.kt        Konsistenter Daten-Snapshot + Überschneidungsprüfung
│   ├── OfficeRules.kt         Büro-Automatik: Entfernung, Presence, decideAutoAction, isOfficeDay
│   └── NotebookRules.kt       Notebook-Automatik: normalizeNotebookEvents, decideNotebook
├── data/
│   ├── Entities.kt, Daos.kt, AppDatabase.kt, Converters.kt   Room
│   ├── TimeTrackingRepository.kt   einziger Zugriffspunkt auf die Tracking-Daten
│   ├── UiPreferences.kt       Theme-Einstellungen (DataStore)
│   ├── OfficePreferences.kt   Büro-Standort, Radius, Ein/Aus, Ereignis-Protokoll (DataStore)
│   ├── NotebookPreferences.kt Notebook: Server, Thema, Abruf-Zustand (DataStore)
│   └── backup/                BackupCodec (JSON), CsvExporter, DataTransfer (Storage Access Framework)
├── notification/              TimerController, TimerNotification, StopTimerReceiver, AutoUndoReceiver
├── location/                  OfficeGeofence, GeofenceReceiver, AutoTracker, LocationAccess, BootReceiver, DayChangeAlarm
├── notebook/                  NtfyClient (Abruf + Parser), NotebookTracker, NotebookSyncWorker
└── ui/
    ├── navigation/            Bottom-Navigation + NavHost
    ├── today/ overview/ day/ absence/ settings/   je Screen + ViewModel
    ├── entry/                 EntryEditor (Validierung/Speichern) + EntryEditorDialog
    ├── common/                Datumsauswahl
    ├── theme/                 Farben, Light/Dark, BalanceColors
    └── Format.kt              Formatierung und Parsing (Dauer, Saldo, Uhrzeit, Tage)
```

## Datenmodell

Room-Tabellen (Schema-Export unter `app/schemas/`):

| Tabelle | Inhalt | Hinweise |
|---|---|---|
| `work_entry` | `started_at`, `ended_at` (null = läuft), `break_minutes`, `note` | Zeiten als epoch millis, beim Speichern auf Minuten gekürzt |
| `absence` | `date` (unique), `type`, `fraction` (1.0 / 0.5) | ein Datensatz pro Tag; Zeiträume werden nur in der UI gruppiert |
| `work_schedule` | `valid_from` (PK), Sollminuten Mo–So | versioniert; die älteste Version gilt „von Anfang an“ (Default `2000-01-01`) |
| `vacation_allowance` | `year` (PK), `days`, `carry_over` | |
| `settings` | eine Zeile (`id = 0`): Bundesland, Saldo-Start, Anfangssaldo | |

Domain-Modelle und Entities sind bewusst getrennt (`Entity.toDomain()` / `Entity.from()`), damit `domain/` ohne Room-Annotationen auskommt.

**Schema-Änderungen:** `AppDatabase.version` erhöhen und eine Migration ergänzen. Ohne Migration würde Room die Datenbank bei Nutzern nicht öffnen können. Das exportierte Schema in `app/schemas/` mit einchecken.

## Rechenregeln

Alle Regeln stehen in `domain/` und sind in den Tests in `app/src/test/.../domain/` als Beispiele festgehalten.

- **Tagessoll** = Sollminuten des Wochentags aus der am Datum gültigen Sollzeit-Version, an Feiertagen 0. Vor der ersten Version ist es ebenfalls 0.
- **Ist** = Σ (Ende − Beginn − Pause), minutengenau (Sekunden werden abgeschnitten), nie negativ. Laufende Einträge zählen bis „jetzt“. Einträge über Mitternacht zählen zum **Starttag**.
- **Gutschrift** = Tagessoll × `fraction` bei Urlaub, Krank oder Sonstiges. An Tagen ohne Soll gibt es deshalb keine Gutschrift.
- **Tagessaldo** = Ist + Gutschrift − Soll.
- **Laufender Saldo** (`BalanceCalculator.current`, `DayBalance.countedBalance`): Tage vor „Saldo zählt ab“ und in der Zukunft zählen nicht. Am **heutigen** Tag zählen nur Überstunden, ein Minus erst ab morgen. Dazu kommt der Anfangssaldo.
- **Urlaubskonto** in Tagen: Ein Urlaubstag zählt als 1 (bzw. 0,5), egal ob 4 h oder 8 h. Tage ohne Soll (Wochenende, Feiertag) verbrauchen keinen Urlaub.
- **Feiertage:** nur landesweite. Regionale Feiertage wie Mariä Himmelfahrt in Teilen Bayerns oder Fronleichnam in Teilen Sachsens und Thüringens fehlen bewusst. Jahresabhängige Regeln (Reformationstag 2017 bundesweit, Frauentag in BE ab 2019 und MV ab 2023 usw.) stehen in `HolidayCalendar`.

## Datenfluss in der UI

```
Room ──Flow──▶ TimeTrackingRepository.data (TrackingData)
                     │
                     ▼  combine(… , ticker)
               XyzViewModel.state: StateFlow<XyzUiState>
                     │
                     ▼  collectAsStateWithLifecycle()
               XyzScreen → XyzContent(state, callbacks)
```

- `TrackingData` bündelt Einträge, Abwesenheiten, Sollzeiten und Einstellungen. Daraus entstehen bei Bedarf `WorkCalendar` und `BalanceCalculator`. Das ist billig genug, um es bei jedem Tick neu zu berechnen.
- **Ticker:** „Heute“ tickt jede Sekunde (laufende Zeit), Übersicht und Tag alle 30 s.
- **Screen/Content-Aufteilung:** `XyzScreen` holt das ViewModel und hält Dialog-Zustände. `XyzContent` ist zustandslos und hat `@PreviewLightDark`-Previews.
- **Einmalige Meldungen** (Snackbar) laufen über einen `Channel` im ViewModel (z. B. `SettingsViewModel.messages`) oder direkt im Screen (Löschen mit „Rückgängig“).
- **Rückgängig beim Löschen:** Das Repository nutzt `@Upsert`, ein gelöschter Eintrag wird mit seiner alten ID wieder eingefügt.

## Timer und Benachrichtigung

- Kein Foreground-Service: Ein laufender Eintrag ist nur eine Zeile mit `ended_at = null`. Die Benachrichtigung nutzt `setUsesChronometer`, das System zählt also selbst hoch.
- `TimerController` ist der einzige Ort, der starten, stoppen und die Benachrichtigung aktualisieren darf. Nach jeder Änderung an Einträgen ruft man `refreshNotification()` auf, damit Benachrichtigung und Datenbank synchron bleiben.
- `StopTimerReceiver` behandelt die „Stopp“-Aktion aus der Benachrichtigung (`goAsync`).
- `ZeiterfassungApp.onCreate` stellt die Benachrichtigung nach einem Neustart wieder her, sobald die App startet.
- `setRequestPromotedOngoing(true)` fordert unter Android 16 ein „Live Update“ an. Auf dem Emulator wurde die Benachrichtigung trotzdem nicht hervorgehoben, das ist noch offen.

## Automatische Erfassung im Büro

Ohne Büro-WLAN beruht die Erkennung auf GPS. „Gebäudescharf“ (Kantine im Nachbargebäude, 100 m entfernt) wird durch drei Maßnahmen erreicht:

1. **Kleiner Geofence** (`OfficeGeofence`, Standard 50 m, einstellbar 25–150 m) mit den Übergängen `DWELL` (Ankunft nach `ARRIVAL_DWELL` = 2 min) und `EXIT`. Es gibt keinen Initial-Trigger: Wer die Automatik im Büro einschaltet, startet dadurch nicht automatisch.
2. **Gegenprüfung:** `AutoTracker` holt bei jedem Ereignis eine frische Position mit hoher Genauigkeit (`LocationAccess.currentLocation`, maximal 6 s wegen des Broadcast-Zeitlimits). `classifyPresence` entscheidet zwischen INSIDE, OUTSIDE und UNCERTAIN. Ist die Genauigkeit schlechter als 75 m, gilt UNCERTAIN, und dann zählt das Ereignis selbst.
3. **Regeln** in `decideAutoAction` (rein, getestet):
   - Ankunft startet zurückdatiert um die Verweildauer, aber nie vor dem Ende des letzten Eintrags.
   - Verlassen stoppt zum Zeitpunkt des Ereignisses.
   - Widerspricht die Position einem **Verlassen**, wird es ignoriert und der Geofence neu registriert (entfernen + hinzufügen). Damit setzt Play Services seinen Innen/Außen-Zustand zurück und erkennt das echte Verlassen später.
   - Widerspricht die Position einer **Ankunft**, startet eine eigene **Nachprüfung** (`AutoTracker.recheck`, `decideArrivalRecheck`).
4. **Nachprüfung nach abgelehnter Ankunft:** Der Geofence von Play Services ist unschärfer als der eingestellte Radius. Im Emulator meldete er bei 50 m Radius schon in 60 m Entfernung „angekommen“ (Kantine mit GPS-Abweichung). Danach hält Play einen für „drinnen“ und meldet die echte Rückkehr ins Büro **nicht**. Auch ein Neu-Registrieren mit `INITIAL_TRIGGER_DWELL` löste im Test kein neues Ereignis aus. Deshalb prüft die App selbst:
   - Sie prüft per `AlarmManager.setAndAllowWhileIdle` (`ArrivalRecheckAlarm`, inexakt) alle `ARRIVAL_RECHECK_INTERVAL` = 2 min, höchstens `ARRIVAL_RECHECK_WINDOW` = 90 min lang.
   - Gestartet wird erst bei **zwei aufeinanderfolgenden** Messungen im Büro (`RecheckAction.ConfirmInside`), analog zur Verweildauer von Play. Wer nur am Büro vorbeigeht (z. B. Spaziergang nach dem Essen), löst nichts aus. Die Startzeit ist die Mitte zwischen der letzten Messung „draußen“ und der ersten Messung „drin“.
   - Die Nachprüfung endet bei jedem echten Geofence-Ereignis, einem manuellen Start oder nach Ablauf des Fensters. Der Zustand liegt in `OfficePreferences` (`arrival_watch_until`, `last_outside_check`).
   - Wiederholte Protokollzeilen werden zusammengefasst (`log(..., replaceIfNewestStartsWith)`).

5. **Nur an Bürotagen:** `isOfficeDay` = Soll > 0 (kein Wochenende, kein Feiertag) und keine ganztägige Abwesenheit. Halbe Tage zählen als Bürotag. An anderen Tagen entfernt `OfficeGeofence.sync()` den Fence (Status `PAUSED`), und `AutoTracker.handle` ignoriert verspätete Ereignisse. Der Tageswechsel kommt über `DayChangeAlarm` (inexakt, `setWindow` 00:05 + 3 h, keine Exact-Alarm-Berechtigung nötig). Der Tag der letzten Registrierung steht in `fence_day`.

Weitere Details:

- **Rückgängig:** Die Timer-Benachrichtigung bekommt nach einem Auto-Start „Rückgängig“ (löscht den Eintrag). Nach einem Auto-Stopp erscheint eine eigene Benachrichtigung mit „Rückgängig“ (setzt den Eintrag fort). Beides läuft über `AutoUndoReceiver`, Logik in `TimerController.undoAutoStart/undoAutoStop`.
- **Neu registrieren:** Geofences überleben weder Neustart noch App-Update. `BootReceiver` (BOOT_COMPLETED, MY_PACKAGE_REPLACED) ruft deshalb `OfficeGeofence.sync()` auf und plant den `DayChangeAlarm`. `ZeiterfassungApp.onCreate` ruft nur `syncIfNewDay()` auf: Es läuft auch bei jedem Geofence- und Alarm-Broadcast, und jedes Neu-Registrieren würde die Verweildauer von Play zurücksetzen.
- **Berechtigungen:** FINE + COARSE für „Hier ist mein Büro“ und BACKGROUND („Immer zulassen“) für Geofences bei geschlossener App. Die UI prüft das bei jedem `onResume` (`LifecycleResumeEffect`).
- **Protokoll:** `OfficePreferences.log` speichert die letzten 50 Ereignisse mit Entfernung und Genauigkeit, zum Kalibrieren des Radius.
- **Daten:** Büro-Einstellungen liegen in DataStore, nicht in Room. Sie gehören nicht ins Backup, weil Positionen gerätebezogen sind. Außerdem ist so keine Schema-Migration nötig.

## Automatische Erfassung im Homeoffice (Notebook)

Regel: Ist das Arbeitsnotebook (Mac) entsperrt, wird gearbeitet. Es gibt zwei Teile:

```
tools/notebook-watch (Mac, Swift, LaunchAgent)
  screenIsLocked/Unlocked (DistributedNotificationCenter), willSleep → Warteschlange → POST ntfy/<thema>
     {"v":1,"state":"unlocked"|"locked","time":"2026-12-16T08:03:12+01:00"}
App: NotebookSyncWorker (WorkManager, 15 min, nur mit Netz, nur wenn shouldPollNotebook) + MainActivity.onStart + „Jetzt abrufen“
  NtfyClient.poll(since) → parseNotebookBody → normalizeNotebookEvents → decideNotebook → TimerController
```

- **Warum ntfy und nicht direkt im WLAN:** Android beendet Apps im Hintergrund, das Telefon kann also nicht auf Verbindungen vom Mac warten. Außerdem ist der Mac im Firmen-VPN. Bluetooth erkennt einen Mac wegen zufälliger BLE-Adressen nicht zuverlässig. ntfy (Server einstellbar) dient als Briefkasten, die App fragt nur periodisch nach. Dadurch braucht sie weder Push-Dienst noch Vordergrunddienst.
- **Zeiten vom Mac:** Der Eintrag bekommt die Ereigniszeit aus der Nachricht, nicht die Zeit des Abrufs. Eine Verzögerung bis 15 min ändert daher nichts an den Einträgen.
- **Mac-Seite:** Ereignisse kommen zuerst in `~/Library/Application Support/notebook-watch/queue.jsonl` und werden erst nach HTTP 200 entfernt. Ein Timer versucht es jede Minute erneut, ebenso `didWake`. Gleiche Zustände hintereinander (Sperre, dann Ruhezustand) werden nur einmal gemeldet (`last-state`).
- **Abruf:** `since` ist ein Unix-Zeitstempel 60 s vor der neuesten Nachricht (`nextSince`). Mit `since=<ID>` lieferte ntfy.sh im Test Nachrichten aus derselben Sekunde doppelt oder ließ welche aus. Deshalb wird überlappend abgerufen, und es zählen nur Ereignisse, die neuer sind als `lastEventTime`.
- **Akku** (`shouldPollNotebook`): Der Worker wacht weiter alle 15 min auf, ruft aber nur an Arbeitstagen (`isOfficeDay`) von 6 bis 20 Uhr ab, oder wenn der vom Notebook gestartete Eintrag noch läuft. Nachts liegen höchstens 10 h zwischen den Abrufen, das ist weniger als die 12 h, die ntfy.sh aufhebt. Nach längeren Pausen (Wochenende) können Sperr-Meldungen verfallen sein. Deshalb gilt `lastUnlocked` nach mehr als 12 h ohne Abruf nicht mehr (`trustedLastUnlocked`), sonst würde das erste Entsperren am Montag als Wiederholung verworfen.
- **Regeln** (`NotebookRules.kt`, getestet):
  - Entsperren startet, aber nur wenn nichts läuft, und nie vor `lastEnd`.
  - Sperren stoppt nur den Eintrag, den das Notebook selbst gestartet hat (`notebookEntryId`).
  - Sperren unter `MIN_LOCK_GAP` = 2 min werden verworfen. Fällt eine kurze Sperre auf zwei Abrufe, setzt `Resume` den gestoppten Eintrag fort (`TimerController.undoAutoStop`).
- **Sicherheit:** Das Thema (`zeit-` + 24 zufällige Zeichen aus `SecureRandom`) ist das einzige Geheimnis. Übertragen werden nur Zustand und Uhrzeit. Ein neues Thema setzt den Abruf-Zustand zurück.
- **Protokoll:** Meldungen landen mit dem Präfix „Notebook:“ im gemeinsamen Protokoll (`OfficePreferences.log`, angezeigt von `AutomationLog`).

## Manuelle Einträge

`ui/entry/EntryEditor` wird von „Heute“ und „Tag“ gemeinsam genutzt:

- `newDraft(date)`: Vorschlag über `suggestDraft`, nämlich die Lücke vor dem ersten Eintrag (vergessener Morgen), sonst die Zeit nach dem letzten Eintrag.
- `save(date, draft)`: liegt das Ende vor dem Beginn, gilt es für den Folgetag. Geprüft werden Pause < Dauer, keine Überschneidung (`findOverlap`) und dass eine laufende Erfassung nicht in der Zukunft beginnt.
- Zeiteingabe als Ziffern (`1325` → 13:25) über eine eigene `VisualTransformation`. Material `TimeInput` wurde ersetzt, weil es nach dem automatischen Fokuswechsel die erste Minutenziffer verschluckt.

## Theming

- `ZeiterfassungTheme(themeMode, dynamicColor)`: helles und dunkles `ColorScheme`, optional Material You (ab API 31).
- Saldo-Farben kommen aus `LocalBalanceColors` (eigene Werte für hell und dunkel). Feste Farben in Screens vermeiden.
- `MainActivity` setzt `enableEdgeToEdge` passend zum App-Theme neu, damit die Symbole der Statusleiste auch beim erzwungenen Hell- oder Dunkel-Modus lesbar bleiben.
- Icons sind Vektor-Drawables in `res/drawable`, die Material-Icons-Bibliothek ist nicht eingebunden.

## Import und Export

- `BackupCodec`: JSON mit `format = "zeiterfassung-backup"` und `version = 1`. Datumswerte als ISO-Strings, ohne IDs. `decode` prüft und wirft `InvalidBackupException` mit einer Meldung für den Nutzer. **Bei Formatänderungen** `VERSION` erhöhen und ältere Versionen weiterhin lesen können.
- `CsvExporter`: eine Zeile pro Tag, Semikolon, Dezimalkomma, UTF-8 mit BOM, am Ende eine Summenzeile.
- `DataTransfer`: Datei-Ein- und -Ausgabe über das Storage Access Framework (`CreateDocument`/`OpenDocument`), ohne Speicher-Berechtigung. Beim Wiederherstellen ersetzt `TimeTrackingRepository.replaceAll` alles in einer Transaktion.

## Tests

| Ort | Was |
|---|---|
| `app/src/test/.../domain/` | Saldo, Feiertage (u. a. Hessen 2026), Urlaub, Zeiträume, Überschneidungen, Büro-Regeln und Bürotage (`OfficeRulesTest`), Notebook-Regeln (`NotebookRulesTest`) |
| `app/src/test/.../ui/` | Parser und Formatierung, `suggestDraft` |
| `app/src/test/.../notebook/` | ntfy-Antworten parsen, Themen, `nextSince` |
| `app/src/test/.../data/backup/` | Backup-Roundtrip, Validierung, CSV-Inhalt |
| `app/src/androidTest/.../data/` | Repository mit In-Memory-Room: Standarddaten, Timer, Abwesenheiten, `replaceAll` |

Gemeinsame Test-Helfer (`PART_TIME`, `entry()`, `at()`, `day()`, Zeitzone Europe/Berlin) liegen in `app/src/test/.../domain/TestData.kt`.

## Konventionen

- UI-Texte auf Deutsch direkt im Code. Es gibt nur eine Sprache, daher keine String-Ressourcen.
- Zeit kommt immer aus der injizierten `java.time.Clock`, nie direkt von `Instant.now()`. Ausnahme sind Default-Werte in Dialogen.
- Neue Rechenregeln zuerst in `domain/` mit Test, dann in der UI verwenden.
- `hiltViewModel()` aus `androidx.hilt.navigation.compose` ist deprecated (Warnung beim Build). Der Umzug auf `androidx.hilt.lifecycle.viewmodel.compose` steht noch aus.

## Ideen und offene Punkte

- Homescreen-Widget oder Quick-Settings-Kachel für Start/Stopp
- Live Update (hervorgehobene Benachrichtigung) auf echtem Android-16-Gerät prüfen
- Wischen zum Löschen auch in der Tagesansicht
- Regionale Feiertage optional zuschaltbar
- Büro-Automatik: Erkennung per Büro-WLAN (BSSID) ergänzen, falls verfügbar
- Notebook: sofortige Zustellung über die ntfy-App (Broadcast an die Zeiterfassung), falls 15 min stören
- Büro-Automatik auf echtem Gerät (Xiaomi) über mehrere Tage prüfen und Radius kalibrieren
