# Zeiterfassung

Android-App zur minutengenauen Erfassung der Arbeitszeit. Urlaub und Krankheit werden mit dem Stundensaldo verrechnet.

- Start/Stopp-Timer mit laufender Benachrichtigung (Stopp direkt aus der Benachrichtigung)
- Zeiten manuell nachtragen, bearbeiten und löschen (auf „Heute“: antippen zum Bearbeiten, nach links wischen zum Löschen)
- Sollzeit pro Wochentag, versioniert mit Gültig-ab-Datum
- Urlaub, Krankheit und Sonstiges, ganz- oder halbtags. Gutgeschrieben wird das Soll des jeweiligen Tages.
- Gesetzliche Feiertage aller Bundesländer (offline berechnet)
- Urlaubskonto mit Anspruch, Resturlaub, genommenen und geplanten Tagen
- Wochen- und Monatsübersicht mit Saldo
- CSV-Export, JSON-Backup und Wiederherstellen
- Dark Mode (System, Hell oder Dunkel) und Material You
- Automatische Erfassung im Büro per Geofence (Ankunft startet, Verlassen beendet, beides mit „Rückgängig“)
- Automatische Erfassung im Homeoffice über das Arbeitsnotebook (Mac entsperrt = Arbeit)

Zielplattform ist Android 16 (API 36), die App läuft ab Android 8 (API 26).

Hinweise zum Aufbau des Codes stehen in [ARCHITECTURE.md](ARCHITECTURE.md).

---

## Voraussetzungen

- **Android Studio** (bringt ein passendes Java/JDK mit)
- **Android SDK** mit Plattform 36, installiert über den SDK-Manager von Android Studio
- Zum Testen ein Emulator (z. B. „Medium Phone API 36“) oder ein Android-Telefon

## Java für das Terminal einrichten

Für Gradle im Terminal (`./gradlew …`) braucht man ein JDK. Auf dem Mac ist meist keins systemweit installiert, dann kommt diese Meldung:

```
The operation couldn’t be completed. Unable to locate a Java Runtime.
```

Die einfachste Lösung ist das JDK, das in **Android Studio** enthalten ist.

**Nur für das aktuelle Terminal-Fenster:**

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
```

**Dauerhaft für jedes neue Terminal:**

```sh
echo 'export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"' >> ~/.zshrc
source ~/.zshrc
```

In Android Studio selbst ist nichts zu tun, die IDE nutzt ihr eigenes JDK automatisch.

Optional kannst du `adb` in den Pfad aufnehmen, damit es ohne vollen Pfad läuft:

```sh
echo 'export PATH="$HOME/Library/Android/sdk/platform-tools:$PATH"' >> ~/.zshrc
```

---

## Installieren

### Variante A: Android Studio

1. Den Ordner `zeiterfassung_app` in Android Studio öffnen und den Gradle-Sync abwarten.
2. Oben in der Werkzeugleiste das Gerät wählen (Telefon oder Emulator).
3. Auf ▶ **Run** klicken.

### Variante B: Terminal

Vorher muss `JAVA_HOME` gesetzt sein (siehe [Java für das Terminal einrichten](#java-für-das-terminal-einrichten)).

```sh
./gradlew installDebug
```

Die App wird dabei auf **allen** verbundenen Geräten installiert. Läuft nebenbei ein Emulator, landet sie also auch dort. Für ein bestimmtes Gerät:

```sh
adb devices                                   # Seriennummern anzeigen
ANDROID_SERIAL=<seriennummer> ./gradlew installDebug
```

Ist `adb` nicht im PATH, lautet der volle Pfad `~/Library/Android/sdk/platform-tools/adb`.

Bei einem Update bleiben die Daten erhalten.

### Telefon vorbereiten (einmalig)

1. **Einstellungen → Über das Telefon** öffnen und 7× auf **Build-Nummer** tippen, um die Entwickleroptionen freizuschalten.
2. **Einstellungen → System → Entwickleroptionen → USB-Debugging** einschalten.
3. Das Telefon per USB anschließen und die Frage „USB-Debugging zulassen?“ bestätigen.
4. `adb devices` zeigt das Telefon jetzt mit `device` an. Steht dort `unauthorized`, wurde die Frage auf dem Telefon noch nicht bestätigt.

Ohne Kabel geht es über **Entwickleroptionen → Kabelloses Debugging**. In Android Studio findest du das im Geräte-Menü unter „Pair Devices Using Wi-Fi“.

### Erster Start

- Beim ersten Start legt die App diese Werte an: Bundesland Hessen, Sollzeit Mo–Mi 8 h und Do/Fr 4 h, Saldo ab dem Installationstag.
- Unter **Einstellungen** kannst du alles anpassen. Für den Umstieg von einer anderen App setzt du „Saldo zählt ab“ auf den ersten Tag und trägst den bisherigen Stand als **Anfangssaldo** ein.
- Beim ersten Timer-Start fragt Android nach der Erlaubnis für Benachrichtigungen. Ohne sie läuft der Timer trotzdem, nur ohne Anzeige in der Benachrichtigungsleiste.

### Automatische Erfassung im Büro einrichten

1. Im Büro am Arbeitsplatz **Einstellungen → Automatische Erfassung (Büro) → „Hier ist mein Büro“** tippen. Die App misst einige Sekunden und speichert die genaueste Position. Liegt die Genauigkeit über 30 m, am besten in Fensternähe wiederholen.
2. **Radius** einstellen. Standard sind 50 m. Liegt ein anderes Gebäude, z. B. die Kantine, etwa 100 m entfernt, höchstens 50 m wählen.
3. Den Schalter **„Im Büro automatisch erfassen“** einschalten und beim Standortzugriff **„Immer zulassen“** wählen. Ohne diese Berechtigung erkennt die App das Büro nicht, solange sie geschlossen ist.
4. **Akku:** Auf Xiaomi- und anderen Geräten mit strengem Energiesparen über „App-Einstellungen öffnen“ den Akku-Sparmodus auf **„Keine Einschränkungen“** stellen. Sonst kommen Ereignisse verspätet oder gar nicht an.

So verhält sich die App:

- **Nur an Arbeitstagen:** An Wochenenden, Feiertagen und ganztägigen Abwesenheiten (Urlaub, Krankheit, Sonstiges) ist der Geofence abgemeldet und kostet keinen Akku. In den Einstellungen steht dann „Heute pausiert (kein Arbeitstag)“. Ein halber Urlaubstag zählt als Arbeitstag. Umgeschaltet wird nachts kurz nach Mitternacht.
- **Ankunft:** Nach 2 Minuten im Büro startet die Erfassung, zurückdatiert auf die Ankunft.
- **Verlassen:** Die Erfassung endet zum Zeitpunkt des Verlassens. Ein Kantinenbesuch ergibt also zwei Einträge, und die Pause dazwischen bleibt frei.
- **Gegenprüfung:** Bei jedem Ereignis holt die App eine frische GPS-Position. Widerspricht sie dem Ereignis, etwa weil GPS im Gebäude springt, wird das Ereignis ignoriert.
- **Nachprüfung:** Wird eine Ankunft ignoriert, z. B. weil Android dich in der Kantine schon für „im Büro“ hält, prüft die App bis zu 90 Minuten lang etwa alle 2 Minuten selbst nach. Gestartet wird erst, wenn zwei Messungen hintereinander im Büro liegen. Am Büro vorbeizugehen zählt also nicht.
- **Benachrichtigung:** Jede automatische Aktion erscheint in der Benachrichtigung mit **„Rückgängig“**.
- **Protokoll:** Unter Einstellungen steht jedes Ereignis mit Entfernung und Genauigkeit. Damit lässt sich der Radius anpassen.

**Tipp:** In den ersten Tagen ab und zu ins Protokoll schauen. Daran sieht man, ob der Radius im eigenen Gebäude passt, z. B. ob die Kantine sicher „draußen“ liegt.

Die Erkennung ist nicht sekundengenau. Android prüft die Position im Hintergrund stromsparend, Ankunft und Verlassen können deshalb einige Minuten verzögert erkannt werden. Gespeichert wird aber der Zeitpunkt, zu dem Android das Ereignis festgestellt hat.

### Automatische Erfassung im Homeoffice einrichten (Mac)

Faustregel: **Ist das Arbeitsnotebook entsperrt, wird gearbeitet.** Ein kleines Programm auf dem Mac (`tools/notebook-watch`) meldet Entsperren, Sperren und Ruhezustand an ein geheimes Thema beim kostenlosen Push-Dienst [ntfy.sh](https://ntfy.sh). Die App holt die Meldungen ab.

1. In der App **Einstellungen → Automatische Erfassung (Homeoffice) → „Über das Notebook erfassen“** einschalten. Die App erzeugt ein zufälliges Thema und zeigt den Installationsbefehl an. Mit **„Befehl kopieren“** lässt er sich kopieren.
2. Den Ordner `tools/notebook-watch` auf den Mac bringen, etwa über das Git-Repository. Dort im Terminal den Befehl aus der App ausführen:
   ```sh
   cd tools/notebook-watch
   ./install.sh zeit-…            # Thema aus der App
   ```
   Das Skript kompiliert das Programm (Command Line Tools nötig, sonst `xcode-select --install`) und richtet es als LaunchAgent ein. Ab dann startet es bei jeder Anmeldung von selbst.
3. **Testen:** Den Mac sperren (Ctrl+Cmd+Q) und wieder entsperren. In der App auf **„Jetzt abrufen“** tippen. Im Protokoll muss „Notebook: entsperrt um …“ stehen. Ohne Sperren geht es auch per `~/.local/bin/notebook-watch --test unlocked <thema>`.

So verhält sich die App:

- **Entsperren** startet die Erfassung zur Uhrzeit des Macs. **Sperren, Zuklappen und Ruhezustand** beenden sie.
- **Nur eigene Einträge:** Das Notebook beendet nur Einträge, die es selbst gestartet hat. Läuft schon eine Erfassung (manuell oder durchs Büro), wird das Entsperren ignoriert.
- **Kurze Sperren unter 2 Minuten**, etwa für einen Kaffee, teilen den Eintrag nicht.
- **Verzögerung:** Die App fragt etwa alle 15 Minuten und beim Öffnen nach. Die Einträge erscheinen also bis zu 15 Minuten später, die Uhrzeiten stimmen trotzdem. Wer es sofort sehen will, tippt auf „Jetzt abrufen“.
- **Akku:** Im Hintergrund fragt die App nur an Arbeitstagen zwischen 6 und 20 Uhr nach. Am Wochenende, an Feiertagen und an ganzen Urlaubs- oder Krankheitstagen fragt sie nicht nach. Läuft ein Eintrag, den das Notebook gestartet hat, fragt sie trotzdem weiter, damit das Sperren ihn beendet, auch spät abends. Was nachts passiert, holt sie morgens nach. Beim Öffnen der App und über „Jetzt abrufen“ wird immer abgerufen.
- **Ohne Netz:** Ist der Mac beim Einschlafen schon offline, merkt sich notebook-watch das Ereignis und schickt es nach dem Aufwachen.

Wichtig:

- **Datenschutz:** Übertragen wird nur „gesperrt/entsperrt“ mit Uhrzeit. Das Thema wirkt wie ein Passwort, wer es kennt, kann die Meldungen lesen. Mit **„Neues Thema“** wird es ausgetauscht, danach `install.sh` mit dem neuen Thema erneut ausführen. Ein eigener ntfy-Server lässt sich unter „Server“ eintragen.
- **Grenzen:** ntfy.sh hebt Meldungen 12 Stunden auf. War das Telefon länger offline, fehlen Einträge. Das Firmen-VPN muss Verbindungen zu ntfy.sh erlauben. Ob es das tut, zeigt das Protokoll des Macs.
- **Protokoll auf dem Mac:** `~/Library/Logs/notebook-watch.log`
- **Entfernen:** `./uninstall.sh` im selben Ordner.

---

## Testen

### Unit-Tests (ohne Gerät)

Die Unit-Tests decken die gesamte Rechenlogik ab: Saldo, Feiertage, Urlaub, Zeitraum-Gruppierung, Eingabe-Parser, CSV und Backup-Format.

```sh
./gradlew test
```

Die Ergebnisse stehen in `app/build/reports/tests/testDebugUnitTest/index.html`.

### Datenbank-Tests (auf Gerät oder Emulator)

```sh
ANDROID_SERIAL=emulator-5554 ./gradlew connectedDebugAndroidTest
```

> **Achtung:** Gradle **deinstalliert die App** nach diesen Tests, dabei gehen alle Daten auf dem Gerät verloren. Deshalb nur auf dem Emulator ausführen, nie auf dem Telefon mit echten Daten. Ein Backup davor schadet nicht.

### Emulator starten

Über den Geräte-Manager in Android Studio oder im Terminal:

```sh
~/Library/Android/sdk/emulator/emulator -list-avds
~/Library/Android/sdk/emulator/emulator -avd Medium_Phone_API_36.0 &
```

Wenn der Emulator hängt („Der Prozess system reagiert nicht“), hilft `adb -s emulator-5554 reboot`.

### Nützliche Befehle beim manuellen Testen

```sh
# Dark Mode im Emulator umschalten
adb -s emulator-5554 shell cmd uimode night yes   # bzw. no

# Benachrichtigungs-Berechtigung direkt erteilen
adb -s emulator-5554 shell pm grant de.maass.zeiterfassung android.permission.POST_NOTIFICATIONS

# Exportierte Dateien aus dem Download-Ordner ansehen
adb -s emulator-5554 shell ls /sdcard/Download/
adb -s emulator-5554 shell cat /sdcard/Download/zeiterfassung_backup_2026-11-19.json

# Abstürze im Log suchen
adb -s emulator-5554 logcat -d | grep -E "AndroidRuntime|FATAL"
```

### Geofence im Emulator testen

Der Emulator übernimmt neue GPS-Positionen nur, solange eine App aktiv nach GPS fragt. Geofencing selbst tut das nicht. Deshalb **Google Maps** im Emulator öffnen, ihm Standortzugriff geben und im Vordergrund lassen. Dann die Position setzen (Längengrad zuerst):

```sh
adb -s emulator-5554 emu geo fix 8.68000 50.11000   # Büro
adb -s emulator-5554 emu geo fix 8.68000 50.11090   # ca. 100 m nördlich (Kantine)
```

Die Position am besten alle paar Sekunden erneut senden, damit Android Bewegung sieht. Das Protokoll unter Einstellungen zeigt, was erkannt wurde.

### Checkliste für einen manuellen Durchlauf

- [ ] Timer starten, App schließen, Benachrichtigung zählt mit, Stopp aus der Benachrichtigung
- [ ] „Zeit nachtragen“ schlägt die Lücke vor (z. B. 08:00 bis Timer-Start)
- [ ] Zeiteingabe `1325` ergibt 13:25
- [ ] Eintrag auf „Heute“ antippen, Zeiten ändern und speichern
- [ ] Eintrag auf „Heute“ per Wisch löschen, „Rückgängig“ holt ihn zurück
- [ ] Urlaub am Do schreibt 4 h gut, am Mo 8 h; Urlaubskonto zählt jeweils 1 Tag
- [ ] Abwesenheit als Zeitraum: Wochenenden und Feiertage werden übersprungen
- [ ] Neue Sollzeit ab Datum ändert das Soll erst ab diesem Tag
- [ ] Hell, Dunkel und System in den Einstellungen umschalten
- [ ] Backup erstellen, Eintrag löschen, Backup wiederherstellen: Daten sind wieder da
- [ ] CSV in Excel oder LibreOffice öffnen: Umlaute und Dezimalkommas stimmen
- [ ] Büro festlegen, Automatik ein: Ankunft startet nach ~2 min, Kantine (100 m) beendet, Rückkehr startet neu
- [ ] „Rückgängig“ in beiden Benachrichtigungen (Start und Stopp)
- [ ] Nach der Kantine am Büro vorbei spazieren: keine Arbeitszeit, erst die echte Rückkehr startet
- [ ] Urlaub für heute eintragen: Status unter Einstellungen zeigt „Heute pausiert (kein Arbeitstag)“
- [ ] Notebook: Mac entsperren → „Jetzt abrufen“ startet zur Mac-Uhrzeit; sperren → beendet; manuell gestarteter Timer wird vom Sperren nicht beendet

---

## Datensicherung

- **Einstellungen → Daten → Backup erstellen** speichert alle Daten als JSON-Datei, z. B. in Google Drive.
- Auf einem neuen Telefon: App installieren, dann **Backup wiederherstellen**.
- Darstellungs-Einstellungen (Hell/Dunkel), der Büro-Standort und das Notebook-Thema sind nicht Teil des Backups.
