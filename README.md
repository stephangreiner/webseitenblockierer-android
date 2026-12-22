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
  erscheint ein zufälliges eigenes Bild („Bilder verwalten…" zum Hinzufügen und
  Löschen) – oder **„Spiel"**: Eine Kugel läuft nach rechts und sammelt Sterne.
  Bei Kniebeugen (und Liegestützen per Antippen) ist jede Wiederholung ein
  Sprung, eine kräftigere Bewegung springt höher; die Sterne kommen im eigenen
  Wiederholungstempo. Bei Rückenhebern steuert die Neigung des Handys (vor/zurück)
  direkt die Flughöhe, der Bereich passt sich der Bewegung an; „Spiel:
  umgekehrt" tauscht oben und unten. Rekord pro Übung.
- **Audio** (Dropdown):
  - *Kein Ton*
  - *Eigenes Klavierstück* – jede Wiederholung spielt die nächste Note einer
    selbst erstellten Melodie. Eigene Melodien entstehen unter „Melodien
    bearbeiten…" per Mini-Klaviatur oder als Text (z. B. `E4 F#4/8 G4/2`).
  - *Songs* – fest gespeicherte Musikdateien. Sie laufen, solange
    Wiederholungen kommen, pausieren nach 5 Sekunden, am Songende kommt
    zufällig der nächste. „Songs verwalten…"
    zum Hochladen, Auswählen und Löschen.
- **Rückenheber**: Die Übung läuft im Querformat. Zum Testen gibt es zwei
  Schalter: *Empfindlichkeit Normal/Klein* (zählt um die automatisch
  gemessene Ruhelage, „Klein" für kleine Ausschläge) und *Ansicht Zahl/Kurve*
  (Live-Kurve des Sensors mit den Zählschwellen und Markierung jeder
  Wiederholung).
- **Zählung**: Schmitt-Trigger (Zustand wechselt erst jenseits der oberen bzw.
  unteren Schwelle, Zittern dazwischen zählt nicht), mindestens 0,3 s zwischen
  zwei Wiederholungen, bei Kniebeugen/Klimmzügen leicht geglättet. An
  aufgezeichneten Runden geprüft: Kniebeugen 72 statt 65, schnelle Rückenheber
  95 statt 52 erkannt.
- Statistik pro Tag und Monat.
- **Bewegungen aufzeichnen** (Schalter auf dem Startbildschirm): speichert pro
  Trainingsrunde alle Sensordaten (Beschleunigung mit/ohne Schwerkraft,
  Schwerkraft, Gyroskop, Lage im Raum) etwa 50-mal pro Sekunde als CSV, dazu
  die gezählten Wiederholungen. „Aufzeichnungen teilen" schickt alle als ZIP
  über das Teilen-Menü – zum Nachjustieren von Zählung und Spiel.

## APK herunterladen und installieren

1. Öffne auf dem Handy die Release-Seite des Repositories und lade
   `app-debug.apk` aus dem Release **"android-latest"** herunter.
2. Erlaube ggf. "Installation aus unbekannten Quellen" für den Browser.
3. Installiere die APK.
4. Öffne die App und aktiviere die beiden Berechtigungen:
   - **Bedienungshilfe aktivieren** → Webseitenblockierer einschalten.
   - **Über anderen Apps anzeigen erlauben** → für die App aktivieren.
5. Füge gesperrte Seiten hinzu (z. B. `youtube.com`).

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
