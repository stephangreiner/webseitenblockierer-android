# Bewegungsdaten

Aufgezeichnete Trainingsrunden (Startbildschirm → „Aufzeichnung: An“, danach
„Teilen…“). Sie dienen dazu, Zählung und Spielsteuerung an echten Bewegungen
einzustellen. **Neue Aufnahmen hier ablegen und die Tabelle ergänzen.**

Prüfen, was die aktuelle Logik aus allen Aufnahmen macht:

```bash
python3 daten/werkzeuge/auswerten.py daten/bewegungen/*.csv
```

Das Skript enthält die Konstanten der App (Schwellen, Glättung, Sprungerkennung)
und muss bei Änderungen in `TrainingActivity.kt` / `RepCounter.kt` mitgezogen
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
| `rh` | Rückenheber: geglättet, Ruhelage, Schwelle unten, oben |

## Aufnahmen (Google Pixel 10a, Android 17)

| Datei | Übung | Dauer | App zählte | Tatsächlich | Notiz |
|---|---|---|---|---|---|
| `2026-12-22_08-45-07_kniebeugen.csv` | Kniebeugen | 74 s | 65 | ~73 | Handy flach vor dem Körper, ~1 s pro Kniebeuge, gleichmäßig. Pause bei 58 s. |
| `2026-12-22_08-50-30_rueckenheber.csv` | Rückenheber | 84 s | 52 | ~97 | Querformat, ~0,75 s pro Wiederholung. 44–66 s heftige Bewegungen, alte Zählung erkannte dort nichts. |
| `2026-12-22_08-53-08_liegestuetze.csv` | Liegestütze | 68 s | 71 (Taps) | 71 | Handy liegt am Boden, Tap alle ~0,65 s. Sensoren zeigen die Taps nicht (Ausschlag 0,018 bei Rauschen 0,013). |
| `2026-12-22_15-12-14_rueckenheber.csv` | Rückenheber-Haltung, **nur Steuerbewegungen** | 70 s | 6 (Fehlzählungen durch Kippen) | – | Ruhig 0–6 s; seitlich kippen 6–10 s (Schwerkraft y −7, „rechte Hand hoch“) und 11–14 s (+6,5, links); vor/zurück 16–19 s (z +6) und 20–25 s (z −4,3); leichtes Drehen ~29–33 s; Wiederholung seitlich 39–45 s (y −5,5) und 49–55 s (y +6); 57–60 s z +4. Jede Bewegung ~1×, langsam (1–2 s), gehalten 2–4 s. |
| `2026-12-22_09-03-43_kniebeugen.csv` | Kniebeugen | 82 s | 56 | ~70 | 4–22 s und 34–47 s **Sprungkniebeugen** (16 Sprünge), sonst normal. 59–67 s Pause. |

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
- **Intensität normaler Kniebeugen:** Der Ausschlag schwankt wenig, als
  bewusste Steuerung kaum nutzbar.
- **Rückenheber-Neigung:** Schwerkraft z schwingt pro Wiederholung glatt um
  ~1–2 m/s² (~6–10°). Mit mitlaufendem Bereich (Hüllkurve, τ = 4 s) ergibt das
  eine gut steuerbare Höhe 0…1 → Flugspiel „Tore“. Welche Richtung „oben“ ist,
  ist noch nicht bestätigt (Schalter „Spiel: umgekehrt“).
- **Steuerbewegungen Rückenheber:** Seitliches Kippen (Schwerkraft y) ist sauber
  von der Übung getrennt: während echter Rückenheber bleibt y zwischen −1,0 und
  +0,5 (1.–99. Perzentil), bewusstes Kippen erreicht ±5,5…7 (~35–45°). Schwelle
  ±3 trennt eindeutig. „Rechte Hand hoch“ = y negativ (falls die Reihenfolge
  der Anleitung eingehalten wurde). Vor/zurück kippen (z) liegt auf derselben
  Achse wie die Übung (dort 0…3), ist nur durch die Größe (bis +6 / −4,3)
  unterscheidbar. Drehen (Azimut) ist schwach und durch den ±180°-Sprung
  unzuverlässig.
- **Steuerbewegungen Kniebeugen** sind noch nicht bewusst aufgenommen.
