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
G = 9.81                              # Kniebeugen/Klimmzüge: Senkrechte (Schwerkraft)
DELTA = {"Kniebeugen": 1.6, "Klimmzüge": 2.0}   # Schwellen g ± delta
MIN_REP_S = 0.3                       # RepCounter.MIN_REP_MS
SMOOTH_TAU = 0.04                     # Kniebeugen/Klimmzüge
RH_SMOOTH_TAU, RH_BASELINE_TAU = 0.06, 5.0
RH_DELTA = 2.0                        # Empfindlichkeit "Normal"
STEER = {"Kniebeugen": (3.5, 7.0), "Rückenheber": (1.5, 4.5)}  # Lenkrad: tot, voll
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
    rh_delta = RH_DELTA
    if rows.get("rh"):
        # Empfindlichkeit aus der Aufnahme übernehmen (Normal 2,0 / Klein 0,7).
        d = sorted(r[4] - r[2] for r in rows["rh"])
        rh_delta = d[len(d) // 2]
        print(f"  Empfindlichkeit laut Aufnahme: ±{rh_delta:.1f}")
    s = b = jm = None
    prev, air, jumps = None, None, []
    grav = rows.get("grav", [])
    gi = 0
    for row in acc:
        t, v = row[0], row[1 + axis]
        # Kniebeugen/Klimmzüge: entlang der Senkrechten (letzter Schwerkraftwert).
        while gi + 1 < len(grav) and grav[gi + 1][0] <= t:
            gi += 1
        if ex != "Rückenheber" and grav and grav[gi][0] <= t:
            g = grav[gi][1:4]
            n = math.sqrt(sum(x * x for x in g))
            v = sum(a * b2 for a, b2 in zip(row[1:4], g)) / n
        dt = 0.02 if prev is None else min(0.2, max(0.001, t - prev))
        prev = t
        if s is None:
            s = b = v
        if ex == "Rückenheber":
            s += (v - s) * dt / (RH_SMOOTH_TAU + dt)
            b += (s - b) * dt / (RH_BASELINE_TAU + dt)
            c.value(t, s, b - rh_delta, b + rh_delta)
        else:
            s += (v - s) * dt / (SMOOTH_TAU + dt)
            c.value(t, s, G - DELTA[ex], G + DELTA[ex])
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
        z = sorted(r[3] for r in rows["grav"])
        print(f"  Neigung (Schwerkraft z) 5–95 %: {z[len(z) // 20]:.2f} … {z[len(z) * 19 // 20]:.2f} m/s²")
    if ex in STEER and grav:
        dead, full = STEER[ex]
        if ex == "Rückenheber":
            side = [g[2] * (1 if g[1] >= 0 else -1) for g in grav]
        else:
            side = [-g[1] for g in grav]
        dur_g = grav[-1][0] - grav[0][0] or 1
        turbo = sum(1 for x in side if x > dead) / len(side) * dur_g
        brake = sum(1 for x in side if x < -dead) / len(side) * dur_g
        print(f"  Lenkrad: Turbo {turbo:.1f} s, Bremse {brake:.1f} s "
              f"(seitlich min {min(side):.1f}, max {max(side):.1f} m/s²)")


if __name__ == "__main__":
    for p in sys.argv[1:]:
        analyse(p)
