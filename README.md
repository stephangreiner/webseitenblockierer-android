# Webseitenblockierer – Android App

Eine native Android-App, die dieselbe Idee wie die Chrome-Erweiterung umsetzt:
gesperrte Webseiten werden im Browser mit einer Sperr-Überlagerung überdeckt.
Statt eines Content-Scripts nutzt die App eine **Bedienungshilfe**
(Accessibility Service), um die aktuell geöffnete Webseite im Browser zu
erkennen, und ein **Overlay-Fenster** ("Über anderen Apps anzeigen"), um die
Sperre einzublenden. Dadurch funktioniert die Sperre in *jedem* Browser auf
dem Gerät, nicht nur in Chrome.

## Funktionsweise

- **Bedienungshilfe** liest die Adresszeile unterstützter Browser aus und
  ermittelt den Hostnamen der aktuellen Seite.
- Die Sperre wird erst bei einem **tatsächlichen Seitenaufruf** ausgelöst, nicht
  schon, wenn eine gesperrte Adresse nur als Autocomplete-Vorschlag in der
  Adresszeile erscheint (solange die Adresszeile bearbeitet wird, greift die
  Sperre nicht).
- Ist der Host gesperrt und kein aktives Freigabefenster offen, wird die
  Überlagerung angezeigt. Der Sperrbildschirm hält den Browser **nicht dauerhaft
  fest**: Er wird pro Aufruf nur einmal gezeigt. Nach dem Schließen (auch per
  **Zurück-Taste** als Notfalllösung) kann man zu einer anderen Seite navigieren;
  der Sperrbildschirm erscheint erst wieder, wenn die gesperrte Seite erneut
  aufgerufen wird.
- Freigaben werden mit **Guthaben** bezahlt (Punktekonto): Im Sperrbildschirm
  gibt man ein, wie viele Sekunden man einlösen möchte (höchstens den
  Kontostand). Die Sekunden werden abgebucht und die Seite so lange freigegeben.
  Es gibt keine feste Sperrfrist mehr.
- Während einer zeitlich begrenzten Freigabe zeigt ein kleiner **Countdown**
  („Noch 08:42 Minuten") oben am Bildschirm laufend an, wie viel Zeit bis zur
  erneuten Sperre verbleibt.

Unterstützte Browser u. a.: Chrome, Brave, Edge, Samsung Internet, Opera,
Firefox, Kiwi, DuckDuckGo, Vivaldi, Yandex.

**Apps:** Steht `youtube.com` bzw. `instagram.com` auf der Sperrliste, wird
auch die **YouTube- bzw. Instagram-App** gesperrt – mit demselben Guthaben und
derselben Freigabe. Ein Video hinter der Sperre wird pausiert.

## Training (nur10) und Guthaben

Die Übungs-App **nur10** ist als Kotlin-Version integriert und ist der
**Startbildschirm** der App. Die Verwaltung der gesperrten Seiten erreicht man
dort über „Gesperrte Seiten ›" (oder „Training öffnen" im Sperrbildschirm).

- **Übung wählen** mit dem Schieberegler unter dem großen Startknopf (wie in
  nur10). **Kniebeugen, Klimmzüge, Rückenheber** werden über den
  Beschleunigungssensor gezählt, **Liegestütze** durch Antippen.
- **Jede Wiederholung bringt 1 Sekunde Guthaben** für gesperrte Seiten. Das
  Guthaben **verfällt nicht**.
- **Seite aus der Sperrliste löschen kostet 100 Sekunden** Guthaben.
- **Erinnerung um 9 Uhr**: Wurde bis dahin noch keine Übung gemacht, kommt eine
  Benachrichtigung – auch wenn die App geschlossen ist (Wecker über den
  AlarmManager, wird nach Neustart und Update neu gestellt). Android 13+ fragt
  beim ersten Start nach der Erlaubnis für Benachrichtigungen.
- **Ansicht** (Dropdown): „Zahl", „Bilder" – alle 10 Wiederholungen
  erscheint ein zufälliges eigenes Bild (Knopf „Bilder verwalten…" darunter zum Hinzufügen und
  Löschen) – oder **„Spiel"**, je Übung ein eigenes:
  - *Kniebeugen – Hürdenlauf:* jede Kniebeuge ein kleiner Hopser für die
    niedrigen Sterne. Hürden kommen nach einer Zahl Kniebeugen (8, mit den
    Stufen bis 4): die letzten drei zählen hörbar herunter („3, 2, 1"), jede
    rückt die Hürde näher, dann wartet sie, bis ein **echter Sprung** (erkannt
    am freien Fall des Handys) die Kugel darüber trägt – Sprung gleich bei „0"
    = „Perfekt". Jede dritte Hürde ist eine **Dreh-Hürde** (↻): ein
    Drehsprung (~90°) darüber gibt +5. Nach jedem echten Sprung steht kurz da,
    wie viel Prozent höher oder niedriger er als der letzte war.
  - *Rückenheber – Kurvenflug:* Blick von hinten auf einen Segler. Das Handy ist
    das **Lenkrad**: links drehen = nach links fliegen, rechts = nach rechts;
    der Horizont bleibt dabei waagerecht. Die Strecke aus Ringen besteht aus
    langen Kurven, in denen man das Lenkrad **halten** muss – immer paarweise
    links und rechts, gleich stark und gleich lang. Mit den Stufen werden sie
    länger (bis etwa 10 s) und gehen bis zum Vollausschlag. Ganze Kurve ohne
    Fehler: +5. Leicht nach vorn kippen = schneller, nach hinten = langsamer,
    gemessen ab der eigenen Haltung, die sich die App beim Start still merkt
    („Haltung neu einstellen" misst neu). In Kurven gleitet der Segler zur Seite;
    die Ränder zeigen Anzeigen, die nichts am Spiel ändern: **links** eine
    Wasserwaage fürs Kippen mit dem Tempo (grün = normales Tempo, orange = so
    weit gekippt, dass das Lenken ungenau wird), **rechts** den Lenkwinkel in
    Grad mit Bestmarke (1 s in einer Kurve gehalten, bleibt gespeichert) und
    die Haltezeit der Kurve. Nach der Runde stehen auf dem Startbildschirm
    Haltezeit, steilster Winkel und wie stark das Handy zitterte.
    **Zielen:** Nach jedem Kurvenpaar kommt eine Gerade mit zwei Ballons, einer
    links und einer rechts. Handy querstellen (eine Seite näher zum Gesicht)
    dreht die Nase des Seglers genauso mit; das Fadenkreuz kurz auf dem Ballon
    halten sammelt ihn ein (+5). Ein verpasster Ballon kostet nichts. Statt Wiederholungen zählt die
    **Haltezeit**; jede gehaltene Sekunde bringt eine Sekunde Guthaben und
    zählt in der Statistik wie eine Wiederholung. Flach hingelegt pausiert das
    Spiel. Ob der Oberkörper wirklich oben ist, kann das Handy nicht messen.
  - *Liegestütze – Glühwürmchen:* ruhige Nachtszene; ein Glühwürmchen leuchtet
    langsam auf. Mit der Nase antippen, während es leuchtet, fängt es – Timing
    statt Tempo: zu früh angetippt erschrickt es und beginnt von vorn. Jeder
    Fang in Folge spielt den nächsten Ton einer Pentatonik.
  - *Klimmzüge – Tonleiter-Gipfel* (vor allem zum Hören): jeder Klimmzug
    eine Stufe und der nächste Ton einer steigenden Tonleiter; im gewohnten
    Takt klingt eine Quinte mit (+1 Punkt); nach 8 Stufen Gipfel-Akkord, der
    nächste Berg einen Ganzton höher.
  - **Töne**: ein weiches Instrument zwischen Filz-Klavier und Marimba, in
    Stereo mit etwas Raumklang; Töne klingen aus, statt abzubrechen. Erfolge in
    Folge laufen eine Tonleiter hinauf und hinunter, Fehler sind ein kurzes
    leises Klopfen (`ToneEngine.kt`).
  - **Steigende Schwierigkeit**: alle 30 s eine neue Stufe (bis 5).
  - **Tempo** (Kniebeugen seitlich kippen, Rückenheber vor/zurück kippen):
    Turbo (Punkte ×2) oder Bremse.
  - Rekord pro Übung.
- **Zählung**: Schmitt-Trigger (Zustand wechselt erst jenseits der oberen bzw.
  unteren Schwelle, Zittern dazwischen zählt nicht), mindestens 0,3 s zwischen
  zwei Wiederholungen. Kniebeugen und Klimmzüge messen entlang der echten
  Senkrechten (Schwerkraftsensor), zählen also auch bei schräg gehaltenem Handy.
  An aufgezeichneten Runden geprüft (siehe `daten/`).
- **Klimmzüge mit dem Handy in der Hosentasche:** Die Zählung läuft bei
  ausgeschaltetem Bildschirm weiter (Benachrichtigung „Klimmzüge laufen").
  In der Tasche geht der Bildschirm von selbst aus (wie beim Telefonieren).
  Gezählt wird erst, wenn das Handy kurz ruhig liegt (zwei leise Töne =
  bereit); beim Herausnehmen hört die Zählung auf und nimmt die Wiederholungen
  der letzten 1,5 s zurück.
- **Liegestütz-Fotos** (Dropdown „Fotos", nur bei Liegestützen): bei jedem 10.
  Liegestütz ein Foto mit der Frontkamera in der oberen Position (der
  Annäherungssensor prüft, dass das Gesicht weit weg ist). Teilen und Löschen
  im selben Dropdown.
- **Foto-Tore beim Rückenheber** (Dropdown „Fotos", nur in der Ansicht „Spiel"):
  Jedes 10. Tor ist rosa und trägt ein Kamerazeichen, 3 Sekunden vorher erscheint
  ein Hinweis. Beim Tor macht die Frontkamera ein Foto im weitesten Winkel, den
  sie anbietet, auch wenn das Tor verfehlt wird. Die Fotos bleiben in der App,
  Teilen und Löschen gelten für alle Trainingsfotos gemeinsam.
- **Armhaltung beim Rückenheber** (Versuch, Dropdown „Armhaltung", nur in der
  Ansicht „Spiel"): Die Frontkamera misst laufend, wie groß das Gesicht ist
  (Augenabstand), und vergleicht mit dem Anfang der Runde, also mit
  **gestreckten Armen beginnen** („Haltung neu einstellen" misst neu). Oben
  rechts steht „Arme gestreckt" (grün), „Zu nah" (orange) oder „Kamera
  verdeckt?" (rot, 1,5 s lang kein Gesicht gefunden), links zeigt ein Balken den
  Abstand in Prozent vom Start. Am Spiel ändert das nichts. Ausgewertet wird
  nur auf dem Handy (ML Kit, Modell in der App), kein Bild wird dafür
  gespeichert; die App hat weiterhin keine Internet-Berechtigung.
- Statistik pro Tag und Monat.
- **Aufzeichnung** (Dropdown auf dem Startbildschirm: Aus / An / Teilen… /
  Löschen…): speichert pro Trainingsrunde alle Sensordaten als CSV und teilt sie
  als ZIP – zum Nachjustieren von Zählung und Spielen. Ausgewertete Aufnahmen
  liegen in `daten/` (siehe `daten/README.md`).

## APK herunterladen und installieren

1. Öffne auf dem Handy die Release-Seite des Repositories und lade
   `app-debug.apk` aus dem Release **"android-latest"** herunter.
2. Erlaube ggf. "Installation aus unbekannten Quellen" für den Browser.
3. Installiere die APK.
4. Öffne die App und aktiviere die beiden Berechtigungen:
   - **Bedienungshilfe aktivieren** → Webseitenblockierer einschalten.
   - **Über anderen Apps anzeigen erlauben** → für die App aktivieren.
5. Füge gesperrte Seiten hinzu (z. B. `youtube.com`).

### Updates

Ab Version 2.0.1 sind alle APKs mit demselben Schlüssel signiert: Eine neue
Version lässt sich einfach über die alte installieren, Guthaben und Einstellungen
bleiben erhalten. Nur beim Wechsel von einer älteren Version muss die App einmal
deinstalliert werden. Einrichtung des Schlüssels: `signatur/ANLEITUNG.md`.

## Selbst bauen

Voraussetzung: Android SDK (Platform 34, Build-Tools 34.0.0), JDK 17.

```bash
./gradlew assembleDebug
# Ergebnis: app/build/outputs/apk/debug/app-debug.apk
```

## Hinweis zur Bedienungshilfe

Die App verwendet einen Accessibility Service ausschließlich lokal, um die
Adresszeile des Browsers zu lesen und die Sperre einzublenden. Es werden keine
Daten übertragen. Google prüft Apps mit Accessibility Service im Play Store
streng – für die Verteilung als APK (Sideload) ist das unproblematisch.
