# Bewegungsdaten

Aufgezeichnete Trainingsrunden (Startbildschirm → „Aufzeichnung: An“, danach
„Teilen…“). Sie dienen dazu, Zählung und Spielsteuerung an echten Bewegungen
einzustellen. **Neue Aufnahmen hier ablegen und die Tabelle ergänzen.**

Prüfen, was die aktuelle Logik aus allen Aufnahmen macht:

```bash
python3 daten/werkzeuge/auswerten.py daten/bewegungen/*.csv
```

Das Skript enthält die Konstanten der App (Schwellen, Glättung, Sprungerkennung,
Lenkrad) und übernimmt die Rückenheber-Empfindlichkeit aus der Aufnahme. Es
muss bei Änderungen in `TrainingActivity.kt` / `RepCounter.kt` mitgezogen
werden.

## Dateiformat

CSV, Kopfzeilen mit `#` (Übung, Gerät, Zählachse, vorhandene Sensoren). Danach
`t_ms,typ,werte…`:

| typ | Werte |
|---|---|
| `acc` | Beschleunigung mit Schwerkraft x,y,z (m/s²), ~100 Hz |
| `lin` | ohne Schwerkraft x,y,z |
| `grav` | Schwerkraft x,y,z (= Neigung) |
| `gyro` | Drehrate x,y,z (rad/s) |
| `rot`, `grot` | Rotationsvektor x,y,z,w |
| `ori` | Azimut, Neigung vorn/hinten, seitlich (Grad) |
| `rep` | von der App gezählte Wiederholung |
| `foto` | Foto, Nummer der Liegestütze bzw. des Tors (Kurvenflug) |
| `zittern` | Kurvenflug: Zittern der ganzen Runde in Grad, am Ende (ab 2.3.0) |
| `arme` | Kurvenflug, Armhaltung (ab 2.4.0): Augenabstand in Bildpunkten (0 = kein Gesicht), Kopf seitlich gedreht und geneigt (Grad), Bildhelligkeit 0–255, angezeigter Abstand in % vom Start (0 = noch keiner) |
| `rh` | Rückenheber: geglättet, Ruhelage, Schwelle unten, oben |

## Aufnahmen (Google Pixel 10a, Android 17)

| Datei | Übung | Dauer | App zählte | Tatsächlich | Notiz |
|---|---|---|---|---|---|
| `2026-12-22_08-45-07_kniebeugen.csv` | Kniebeugen | 74 s | 65 | ~73 | Handy flach vor dem Körper, ~1 s pro Kniebeuge, gleichmäßig. Pause bei 58 s. |
| `2026-12-22_08-50-30_rueckenheber.csv` | Rückenheber | 84 s | 52 | ~97 | Querformat, ~0,75 s pro Wiederholung. 44–66 s heftige Bewegungen, alte Zählung erkannte dort nichts. |
| `2026-12-22_08-53-08_liegestuetze.csv` | Liegestütze | 68 s | 71 (Taps) | 71 | Handy liegt am Boden, Tap alle ~0,65 s. Sensoren zeigen die Taps nicht (Ausschlag 0,018 bei Rauschen 0,013). |
| `2026-12-22_15-12-14_rueckenheber.csv` | Rückenheber-Haltung, **nur Steuerbewegungen** | 70 s | 6 (Fehlzählungen durch Kippen) | – | Ruhig 0–6 s; seitlich kippen 6–10 s (Schwerkraft y −7, „rechte Hand hoch“) und 11–14 s (+6,5, links); vor/zurück 16–19 s (z +6) und 20–25 s (z −4,3); leichtes Drehen ~29–33 s; Wiederholung seitlich 39–45 s (y −5,5) und 49–55 s (y +6); 57–60 s z +4. Jede Bewegung ~1×, langsam (1–2 s), gehalten 2–4 s. |
| `2026-12-22_15-16-39_kniebeugen.csv` | Kniebeugen **mit Kippen** | 35 s | 12 | ~25–30 (flach) | Handy flach, Kniebeugen laufen weiter, dabei 4,5–8 s seitlich (Schwerkraft x +7,5, rechte Hand hoch), 9–12 s vor/zurück (y +6,5), 13–15 s (y −4), 16–21 s seitlich andere Seite (x −8,5), 30–34 s seitlich (x +7). Die feste z-Achse zählt im gekippten Zustand kaum (9), entlang der Senkrechten 20. |
| `2026-12-22_15-17-20_rueckenheber.csv` | Rückenheber **mit Kippen**, Empfindlichkeit „Klein“ | 47 s | 21 | ~23 | Handy anders herum im Querformat (Schwerkraft x −9,8). 0–4 s Aufnehmen, 4–10 s Kippen in Ruhe, ab 14 s Übung, dabei seitlich 17–21 s (y −4,3), 22–25 s (+3,8), 34–37 s (−5,5); Wiederholungen werden währenddessen weiter gezählt. |
| `2026-12-22_09-03-43_kniebeugen.csv` | Kniebeugen | 82 s | 56 | ~70 | 4–22 s und 34–47 s **Sprungkniebeugen** (16 Sprünge), sonst normal. 59–67 s Pause. |
| `2026-12-25_12-19-46_kniebeugen.csv` | Kniebeugen (v1.9, Spiel) | 70 s | 72 | – | Noch nicht ausgewertet. Nutzer: Timing im Hürdenlauf nicht intuitiv; Handy teils federnd gehalten. |
| `2026-12-25_12-21-13_liegestuetze.csv` | Liegestütze (Schlange) | 118 s | 51 | – | Noch nicht ausgewertet. Nutzer: Spiel verleitet zu schnellen, unsauberen Liegestützen. |
| `2026-12-25_12-34-42_klimmzuege.csv` | Klimmzüge, Handy in der Hosentasche | 65 s | 3 | – | Noch nicht ausgewertet. Lage in der Tasche nur ungefähr senkrecht, Bildschirm meist zum Bein. |
| `2026-12-25_12-36-25_rueckenheber.csv` | Rückenheber, Steuerversuche | 57 s | 4 | – | Noch nicht ausgewertet. Nutzer: Lenkrad-Drehung (Bildschirm-Ebene) probiert, dazu verschiedene Schrägstellungen. |
| `2026-12-25_12-42-46_rueckenheber.csv` | Rückenheber, Steuerversuche | 66 s | 1 | – | Noch nicht ausgewertet (siehe oben). |
| `2026-12-25_12-44-21_klimmzuege.csv` | Klimmzüge, Hosentasche | 60 s | 0 | – | Noch nicht ausgewertet. Sehr klein (nur wenige Sensoren?). |
| `2026-12-25_12-46-42_kniebeugen.csv` | Kniebeugen, letzter Satz teils Handy senkrecht | 65 s | 72 | – | Noch nicht ausgewertet. Test: senkrecht wie bei Klimmzügen statt flach. |
| `2026-12-25_12-49-01_klimmzuege.csv` | Klimmzüge, Hosentasche (3. Versuch) | 57 s | 23 | – | Noch nicht ausgewertet. Laut Nutzer der einzige Versuch, der funktionierte. |
| `2026-12-25_12-58-06_klimmzuege.csv` | Klimmzüge, Hosentasche, Bildschirm an | 54 s | 13 | ~3–7 (Nutzer, ermüdet) | Noch nicht ausgewertet. Bildschirm bewusst angeschaltet gelassen. App zählt deutlich zu viel. |
| `2026-12-25_13-00-22_klimmzuege.csv` | Klimmzüge, Hosentasche, Bildschirm an | 59 s | 13 | ~3–7 (Nutzer, ermüdet) | Noch nicht ausgewertet (wie oben). App zählt deutlich zu viel. |
| `2026-12-25_14-23-56_klimmzuege.csv` | Klimmzüge, rechte Hosentasche, jeweils kurze Pause zwischen den Klimmzügen | 74 s | 32 | 10–11 (Nutzer) | Noch nicht ausgewertet. App zählt etwa dreifach. |
| `2026-12-25_13-40-07_kniebeugen.csv` | Teil 1: Kniebeugen mit Sprüngen, bei jedem Sprung 90° gegen den Uhrzeigersinn gedreht (Handy flach). Teil 2: keine Kniebeugen, Handy ausgestreckt vor sich, leichtes Wippen aus den Waden (Seilspringen, Wadentraining) | 97 s | 127 | – | Noch nicht ausgewertet. Ideen: Drehung beim Sprung als Spielsteuerung; Wadenwippen als mögliche neue Übung. Die 127 umfassen beide Teile. Wippen nacheinander mit Handy: Arm ausgestreckt vorn → ausgestreckt rechts → ausgestreckt links → an der Brust. Nutzer: Zählen beim Wippen wenig sinnvoll (kein klares „sauberes Wippen“, der Arm gleicht die Schwingung aus); ausgestreckt ist anstrengender. |
| `2026-12-25_14-33-55_kniebeugen.csv` | Kniebeugen mit Sprüngen und **180°-Drehungen**: zuerst im Uhrzeigersinn, dann 1–2 gegen den Uhrzeigersinn (Handy flach) | 56 s | 49 | – | Noch nicht ausgewertet. Ergänzt die 90°-Aufnahme 13-40 (Drehung als Spielsteuerung). |
| `2026-12-25_14-37-21_kniebeugen.csv` | Kniebeugen, drei Teile: (1) tiefes Wippen ganz unten (gute Ausgangslage vor Sprüngen; sonst geht der Nutzer meist nicht so tief), (2) etwa ein 180°-Sprung, (3) Sprünge mit jeweils einem Wipper dazwischen (guter Rhythmus) | 52 s | 52 | – | Noch nicht ausgewertet. |
| `2026-12-26_11-05-37_kniebeugen.csv` | Kniebeugen (Spiel) | 87 s | 102 | – | 11 Sprünge. Nutzer: hat super funktioniert, besonders das Schwungholen vor der Hürde. |
| `2026-12-26_17-06-53_kniebeugen.csv` | Kniebeugen (Spiel), zwischendurch tiefes Wippen unten | 71 s | 74 | – | 6 Sprünge. Nutzer: gutes Training, Wippen hilft für hohe Sprünge. |
| `2026-12-26_10-48-54_rueckenheber.csv` | Rückenheber (Spiel 2.0, Lenkrad) | 101 s | 1 | keine, nur gehalten | Handy aufrecht. Haltung erst ab ~8 s ruhig, vorher stärker gekippt. |
| `2026-12-26_11-08-46_rueckenheber.csv` | Rückenheber (Spiel 2.0, Lenkrad) | 76 s | 6 | keine, nur gehalten | Ab ~14 s Handy absichtlich flach nach vorn gestreckt (zum Ausprobieren, kommt nicht mehr vor). |
| `2026-12-28_11-10-44_rueckenheber.csv` | Rückenheber (Kurvenflug 2.1.0) | 93 s | 0 | keine, nur gehalten | Nutzer: Lenken sehr intuitiv, anstrengend, steilere Kurven gingen noch länger. Wirksam nur mit steifem Oberkörper und steifen Armen. |
| `2026-12-28_18-25-23_rueckenheber.csv` | Rückenheber (Kurvenflug), Querstellen getestet | 59 s | 0 | keine, nur gehalten | Normal begonnen, in der Mitte (24–44 s) das Handy zwischen den Handflächen abwechselnd nach rechts und links quergestellt. |
| `2026-12-28_20-03-22_rueckenheber.csv` | Rückenheber (Kurvenflug), Vergleich Armhaltung | 95 s | 0 | keine, nur gehalten | Nutzer: 0–51 s Arme ganz gestreckt, 52–70 s Pause, 70–95 s leicht angewinkelt. Aus den Sensoren nicht sicher zu unterscheiden. |
| `2026-12-28_20-06-08_rueckenheber.csv` | Rückenheber (Kurvenflug), Vergleich Armhaltung mit Fotos | 63 s | 0 | keine, nur gehalten | Nutzer: erst gestreckt, dann angewinkelt, Zeitpunkt unbekannt. Augenabstand auf den Fotos: Tor 20 (27,8 s) ~235, Tor 30 (40,4 s) ~375, Tor 40 (55,6 s) ~330 Bildpunkte. |

## Erkenntnisse

- **Zählung:** Die alte Logik (Zonen + 250 ms Entprellung) verlor Wiederholungen,
  weil Zittern an der Schwelle die Entprellung neu startete und die
  Gegenbewegung verschluckte – bei schnellen Rückenhebern fast die Hälfte.
  Seit 1.6: Schmitt-Trigger, ≥ 0,3 s zwischen Wiederholungen, Kniebeugen mit
  Glättung τ = 0,04 s. Ergebnis: 72 / 95 / 71 statt 65 / 52 / 56.
- **Sprünge (Kniebeugen):** In der Luft fällt der Betrag der Beschleunigung
  (geglättet τ = 0,04 s) 230–430 ms lang unter 3,5 m/s². Normale Kniebeugen
  bleiben nie 0,12 s darunter (0 Fehlalarme). Die Flugzeit ist ein brauchbares
  Maß für die Sprunghöhe → Steuerung im Hürdenlauf.
- **Sprünge vergleichen (2.0.2):** Die während des Flugs gemeldete Zeit (letzter
  Wert unter 1,0 m/s²) schwankt bei ähnlichen Sprüngen zu stark (11-05: −59 %,
  dann +221 %), weil die Arme mitschwingen. Vom Beginn des freien Falls bis zur
  Landung (≥ 6 m/s²) ist sie stabiler. Höhe ~ Flugzeit², Anzeige auf 5 % gerundet.
  Unter 0,28 s sind es Messfehler; sie werden nicht verglichen. Zentimeter wären
  geraten, weil das Handy in der Hand misst und nicht der Körper.
- **Intensität normaler Kniebeugen:** Der Ausschlag schwankt wenig, als
  bewusste Steuerung kaum nutzbar.
- **Rückenheber-Neigung:** Schwerkraft z schwingt pro Wiederholung glatt um
  ~1–2 m/s² (~6–10°). Mit mitlaufendem Bereich (Hüllkurve, τ = 4 s) ergibt das
  eine gut steuerbare Höhe 0…1 → Flugspiel „Tore“. Welche Richtung „oben“ ist,
  ist noch nicht bestätigt (Schalter „Spiel: umgekehrt“).
- **Umgesetzt in 2.0:** Taschen-Logik und Vordergrunddienst für Klimmzüge,
  Drehsprung-Erkennung (Prüfskript zeigt in den normalen Kniebeugen-Runden
  keine Fehlerkennung), Hürden nach Wiederholungen, Lenkrad beim Rückenheber,
  Glühwürmchen-Spiel und Fotos bei Liegestützen, Annäherungssensor (`prox`)
  in der Aufzeichnung.
- **Sprünge entlang der Senkrechten (2.0):** Bei Drehsprüngen verfälscht die
  Drehung die Gesamtbeschleunigung, deshalb gingen Sprünge verloren oder
  wurden erst beim Nachfedern gemeldet. Jetzt zählt die Beschleunigung entlang
  der Schwerkraft: unter 1,0 m/s² für mindestens 0,12 s, danach 0,5 s Pause.
- **Entscheidungen des Nutzers nach der Sichtung (25.12.):**
  - Rückenheber: Die Abschnitte mit kleinen Neigungen waren reines Spielen.
    Im Spielmodus hat das Spiel Vorrang vor dem Zählen. Steuerung künftig über
    **Lenkrad** (Drehen in der Bildschirmebene) für die Höhe, Neigung als
    Auswahl. Tempo zusätzlich probieren. Tore: erst leicht, dann schwerer, mehr
    Abwechslung statt strenges Hoch/Tief (der richtige Rhythmus reicht bisher).
    Erfolgston angenehmer (bisher klingt das Reißen fast schöner).
  - Klimmzüge: Bei ausgeschaltetem Bildschirm weiterzählen. Die Zählung beim
    Selbstmachen ist ungefähr richtig. Der Ton beim vollendeten Klimmzug und
    allgemein der Wiederholungston aller Übungen soll schöner werden.
  - Kniebeugen: ~90°-Drehsprünge ins Spiel; wie genau gedreht werden muss,
    klärt eine weitere Aufnahme. Hürden-Timing nach Wiederholungen statt nach
    Zeit. Senkrecht halten bleibt außen vor.
  - Liegestütze: kein Quiz. Stattdessen ein ruhiges Spiel mit schöner Grafik,
    bei dem Timing statt Geschwindigkeit zählt. Kamera bzw. Annäherungssensor
    sind Idee (Meinung von Claude gefragt).
  - Wadenwippen vorerst weglassen.
- **Sichtung 25.12. (alle Aufnahmen ab 12-19):**
  - *Klimmzüge in der Tasche:* Bei ausgeschaltetem Bildschirm kommen nur ~5
    statt ~50 Messwerte/s an (12-34, 12-44) → keine Zählung möglich ohne
    Vordergrunddienst. Mit Bildschirm an sind die Klimmzüge selbst gut sichtbar
    (Senkrechte und Schwerkraft z, der Oberschenkel kippt bei jedem Zug um
    ~±5 m/s²) und werden fast richtig gezählt. Die Überzählung kommt vom
    Einstecken (erste 5–10 s) und Herausnehmen (letzte 5–10 s): Gyroskop dann
    3–8 rad/s, beim Klimmzug selbst < 3. Simulation „erst zählen, wenn das
    Handy 1,5 s ruhig ist (Gyro < 0,5); beim ersten Ruck > 4,5 rad/s aufhören
    und die Zählungen der letzten 1,5 s streichen“: 14-23 32 → 12 (Nutzer
    10–11), 12-58 13 → 5 und 13-00 13 → 5 (Nutzer 3–7), 12-49 23 → 8.
  - *Drehsprünge:* Drehrate um die Senkrechte (Gyro projiziert auf die
    Schwerkraft) zeigt jede Drehung klar: 90° gemessen 71–104°, 180° gemessen
    156–194°, Dauer ~0,9–1,3 s. Vorzeichen trennt die Richtung (+ = gegen den
    Uhrzeigersinn laut Aufnahme 13-40; in 14-33 sind die ersten 5 ebenfalls +,
    die letzten 2 −). Drehsprünge werden von der Freifall-Erkennung oft nicht
    erfasst (14-33: 7 Drehungen, 3 Sprünge) → Drehung als eigenes Ereignis
    erkennen. Armwechsel beim Wadenwippen erzeugen ebenfalls ±60–130°.
  - *Kniebeugen senkrecht gehalten* (12-46 ab 35 s): Zählung entlang der
    Senkrechten funktioniert genauso wie flach.
  - *Wadenwippen* (13-40 ab 60 s): gleichmäßig ~2,5 Hz; Ausschlag der
    Senkrechten ±3–5 m/s² mit ausgestrecktem Arm, ±12 an der Brust → nach Zeit
    statt Wiederholungen messen (Dauer mit periodischem Wippen).
  - *Liegestütze* (12-21): Abstände 1,3 s (1. Satz) → 1,1 s → 1,0 s; das Spiel
    treibt das Tempo hoch (Nutzer: unsauber).
  - *Rückenheber:* Lenkrad-Drehung in der Bildschirmebene = Schwerkraft y,
    gehaltene Stellungen ±5,5…8,5 gut haltbar (12-42, 3–26 s). In 12-36 (3–26 s)
    und 12-42 (26–62 s) sind regelmäßige kleine Neigungsschwankungen zu sehen,
    die kaum gezählt wurden (4 bzw. 1); offen, ob das echte Rückenheber waren.
    Zählen über die Neigung (Schwerkraft z, mitlaufende Schwellen) brachte in
    08-50 nur 61–73 statt 95 → bisherige Zählung bleibt.
- **Ziel für Klimmzüge (Nutzerwunsch):** Handy in der **rechten Hosentasche**,
  zwischen den Klimmzügen jeweils eine kurze Pause. Darauf soll die Zählung
  der nächsten Version ausgelegt werden.
  Außerdem: **bei Klimmzügen (nur dort) bei ausgeschaltetem Bildschirm
  weiterzählen.** Bisher kommen dann kaum Sensordaten an (Aufnahmen 12-34 und
  12-44). Technisch: Zählung in einen Vordergrunddienst mit Benachrichtigung
  und Partial-Wake-Lock verlegen.
- **Klimmzüge in der Hosentasche (25.12., noch nicht ausgewertet):** Ablauf
  jeweils: Start in der App → Handy einstecken (die App zählt dabei schon
  hörbar mit) → kurze Pause → Klimmzüge. Ein Teil der Überzählung stammt also
  vom Einstecken. Bei ausgeschaltetem Bildschirm kamen kaum Sensordaten an.
- **Steuerbewegungen Rückenheber:** Seitliches Kippen (Schwerkraft y) ist sauber
  von der Übung getrennt: während echter Rückenheber bleibt y zwischen −1,0 und
  +0,5 (1.–99. Perzentil), bewusstes Kippen erreicht ±5,5…7 (~35–45°). Schwelle
  ±3 trennt eindeutig. „Rechte Hand hoch“ = y negativ (falls die Reihenfolge
  der Anleitung eingehalten wurde). Vor/zurück kippen (z) liegt auf derselben
  Achse wie die Übung (dort 0…3), ist nur durch die Größe (bis +6 / −4,3)
  unterscheidbar. Drehen (Azimut) ist schwach und durch den ±180°-Sprung
  unzuverlässig.
- **Steuerbewegungen Kniebeugen:** Seitlich (Schwerkraft x) bei bewusstem Kippen
  ±7,5…8,5 (45–60°), normale Kniebeugen −2,2…+3,8 (auch mit Sprüngen) →
  Totzone 3,5, voll bei 7. Vor/zurück (y) liegt schon normal bei 0…4,6 und ist
  ungeeignet.
- **Zählen bei gekipptem Handy:** Die feste Achse (z) versagt, sobald das Handy
  schräg ist. Seit 1.8 zählen Kniebeugen und Klimmzüge die Beschleunigung
  entlang der echten Senkrechten (Projektion auf die Schwerkraftrichtung),
  Schwellen g ± 1,6 (Kniebeugen) bzw. ± 2,0 (Klimmzüge). Normale Runden: 75 / 73,
  gekippte Runde 20 statt 9.
- **Lenkrad im Spiel (1.8):** seitliches Kippen = Tempo. Rechte Seite tiefer =
  Turbo (Punkte ×2), rechte Seite höher („rechte Hand hoch“) = Bremse.
  Rückenheber: Schwerkraft y × Vorzeichen von x, Totzone 1,5, voll bei 4,5.
  Bei normalen Übungen löst es in den Aufnahmen höchstens 0,1 s aus.
- **Kurvenflug (2.1.0):** Lenkrad links/rechts statt Höhe. Vollausschlag bleibt
  absichtlich bei ±5,5 m/s² (~34°): Ganz links oder rechts lange zu halten ist
  selbst die Übung (Nutzer, 26.12.), der Weg soll nicht kleiner werden. Tempo
  relativ zur Ausgangshaltung (Totzone 6°, voll bei 18°). Eine einmalige Messung
  beim Start reicht nicht: In 10-48 lag die erste Haltung weit neben der
  späteren, das hätte 68 s Bremsen bedeutet. Darum folgt die Mitte langsam nach
  (τ = 15 s). Im Spiel zählt die Haltezeit statt der Wiederholungen.
- **Anzeigen im Kurvenflug (2.3.0):** Die Lenkung selbst ist unverändert. Orange
  wird die Wasserwaage ab 35° Kippen gegen die Senkrechte: Dort kommen nur noch
  82 % der Lenkbewegung an. In 11-10 (28.12.) war das etwa 12 % der Zeit der
  Fall, der größte Lenkwinkel war 38°. Zittern = schneller Anteil (über ~2 Hz)
  der Gyroskop-Drehung in Grad, Median der Sekundenwerte; gehaltene Runden
  liegen bei 0,3–0,7°, Runden mit echten Wiederholungen bei 1°.
- **Zielen durch Querstellen (2.3.0):** Drehung um die Senkrechte aus `grot`
  (ohne Kompass; `rot` lief anfangs weg), gegen den Uhrzeigersinn = Nase links
  (mit dem Gyroskop abgeglichen). In 18-25 (28.12.) je Seite 26–40° gehalten,
  danach wieder 0 ± 3°, Lenkwinkel dabei höchstens 3°. Beim reinen Lenken dreht
  sich das Handy bis etwa 14° mit, darum treffen Ballons erst ab 15° (Mitte
  24–30°, ±9°) und kommen nur auf Geraden. „Geradeaus" wandert mit (τ = 2 s),
  solange kein Ballon da ist, denn die erste Richtung kann weit daneben liegen
  (10-48: rund 100°).
- **Armhaltung per Kamera (2.4.0, Versuch):** Die Sensoren trennen gestreckte und
  angewinkelte Arme nicht, die Gesichtsgröße auf drei Fotos aus 20-06 schon
  (235 gegen 330–375 Bildpunkte, also 63–71 % des Abstands). Darum gilt unter
  82 % vom Start „zu nah" und ab 88 % wieder „gestreckt" (`ArmPosture.kt`). Diese
  Grenzen sind geraten und mit `arme`-Zeilen aus echten Runden zu prüfen, ebenso
  ob das Gesicht auch bei stark gedrehtem Lenkrad gefunden wird.
