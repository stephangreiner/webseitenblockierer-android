#!/usr/bin/env python3
"""
Spielt die Zähl- und Spiel-Logik der App an aufgezeichneten Runden nach.

    python3 daten/werkzeuge/auswerten.py daten/bewegungen/*.csv

Pro Datei: Übung, Dauer, Wiederholungen laut App (rep-Zeilen) und laut aktueller
Logik (RepCounter als Schmitt-Trigger, wie in TrainingActivity/RepCounter.kt),
dazu bei Kniebeugen die erkannten echten Sprünge (Freier Fall) und bei
Rückenhebern die Spannweite der Neigung (Schwerkraft z). Nur Standardbibliothek.

Die Konstanten unten müssen zu denen in der App passen.
"""
import math
import sys

# --- wie in der App -----------------------------------------------------------
LOW, HIGH = 8.0, 12.0                 # RepCounter (Kniebeugen, Klimmzüge)
MIN_REP_S = 0.3                       # RepCounter.MIN_REP_MS
SMOOTH_TAU = 0.04                     # Kniebeugen/Klimmzüge
RH_SMOOTH_TAU, RH_BASELINE_TAU = 0.06, 5.0
RH_DELTA = 2.0                        # Empfindlichkeit "Normal"
JUMP_SMOOTH_TAU, JUMP_FREE_FALL, JUMP_LANDED, JUMP_MIN_FLIGHT = 0.04, 3.5, 6.0, 0.12
AXIS = {"Kniebeugen": 2, "Klimmzüge": 1, "Rückenheber": 0}
SQUAT_STYLE = {"Kniebeugen": True, "Klimmzüge": False, "Rückenheber": False}


def read(path):
    meta, rows = {}, {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.startswith("#"):
                if "=" in line:
                    k, v = line[1:].strip().split("=", 1)
                    meta[k.strip()] = v.strip()
                continue
            p = line.strip().split(",")
            rows.setdefault(p[1], []).append([float(p[0]) / 1000] + [float(x) for x in p[2:]])
    return meta, rows


class Counter:
    def __init__(self, squat):
        self.squat, self.state, self.last, self.reps = squat, 0, -1e9, []

    def value(self, t, v, lo, hi):
        if v > hi and self.state != 1:
            was_low, self.state = self.state == -1, 1
            if self.squat and was_low:
                self.rep(t)
        elif v < lo and self.state != -1:
            was_high, self.state = self.state == 1, -1
            if not self.squat and was_high:
                self.rep(t)

    def rep(self, t):
        if t - self.last >= MIN_REP_S:
            self.last = t
            self.reps.append(t)


def analyse(path):
    meta, rows = read(path)
    ex = meta.get("uebung", "?")
    acc = rows.get("acc", [])
    app_reps = len(rows.get("rep", []))
    dur = acc[-1][0] if acc else 0
    print(f"\n{path}\n  {ex}, {dur:.0f} s, Gerät: {meta.get('geraet', '?')}")
    print(f"  Wiederholungen laut App: {app_reps}")
    if ex not in AXIS or not acc:
        print("  (Zählung per Antippen – keine Sensorzählung)")
        return
    axis, c = AXIS[ex], Counter(SQUAT_STYLE[ex])
    s = b = jm = None
    prev, air, jumps = None, None, []
    for row in acc:
        t, v = row[0], row[1 + axis]
        dt = 0.02 if prev is None else min(0.2, max(0.001, t - prev))
        prev = t
        if s is None:
            s = b = v
        if ex == "Rückenheber":
            s += (v - s) * dt / (RH_SMOOTH_TAU + dt)
            b += (s - b) * dt / (RH_BASELINE_TAU + dt)
            c.value(t, s, b - RH_DELTA, b + RH_DELTA)
        else:
            s += (v - s) * dt / (SMOOTH_TAU + dt)
            c.value(t, s, LOW, HIGH)
        if ex == "Kniebeugen":
            mag = math.sqrt(sum(x * x for x in row[1:4]))
            jm = mag if jm is None else jm + (mag - jm) * dt / (JUMP_SMOOTH_TAU + dt)
            if jm < JUMP_FREE_FALL:
                air = t if air is None else air
            elif jm >= JUMP_LANDED and air is not None:
                if t - air >= JUMP_MIN_FLIGHT:
                    jumps.append((air, t - air))
                air = None
    gaps = [b2 - a for a, b2 in zip(c.reps, c.reps[1:])]
    med = sorted(gaps)[len(gaps) // 2] if gaps else 0
    print(f"  Wiederholungen laut aktueller Logik: {len(c.reps)} (Median-Abstand {med:.2f} s)")
    if ex == "Kniebeugen":
        print(f"  Echte Sprünge: {len(jumps)}" + (
            "  Flugzeiten (ms): " + ", ".join(str(int(d * 1000)) for _, d in jumps) if jumps else ""))
    if ex == "Rückenheber" and "grav" in rows:
        z = [r[3] for r in rows["grav"]]
        z.sort()
        print(f"  Neigung (Schwerkraft z) 5–95 %: {z[len(z) // 20]:.2f} … {z[len(z) * 19 // 20]:.2f} m/s²")


if __name__ == "__main__":
    for p in sys.argv[1:]:
        analyse(p)
