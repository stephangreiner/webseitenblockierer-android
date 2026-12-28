#!/usr/bin/env python3
"""
Spielt die Zähl- und Spiel-Logik der App an aufgezeichneten Runden nach.

    python3 daten/werkzeuge/auswerten.py daten/bewegungen/*.csv

Pro Datei: Übung, Dauer, Wiederholungen laut App (rep-Zeilen) und laut aktueller
Logik (RepCounter als Schmitt-Trigger, wie in TrainingActivity/RepCounter.kt),
dazu bei Kniebeugen die erkannten echten Sprünge (Freier Fall) und Drehungen,
bei Klimmzügen die Zählung mit Taschen-Logik (erst zählen, wenn das Handy ruhig
liegt; beim Herausnehmen aufhören und die letzten 1,5 s streichen) und bei
Rückenhebern die Spannweite der Neigung (Schwerkraft z) und was das Flugspiel
daraus macht (Haltezeit, Lenkeinschlag, Tempo, Lenkwinkel, Randbereich, Zittern),
dazu die Armhaltung aus der Kamera, falls aufgezeichnet. Nur Standardbibliothek.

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
STEER = {"Kniebeugen": (3.5, 7.0)}    # seitlich kippen = Tempo: tot, voll
# Rückenheber-Spiel (FlyControl.kt): Lenkrad, Tempo durch Kippen, Haltezeit
WHEEL_FULL, SIDE_MIN = 5.5, 4.0
LEAN_DEAD, LEAN_FULL = 6.0, 18.0
CALIB_S, CALIB_RANGE, CALIB_MAX_S = 1.0, 4.0, 8.0
FOLLOW_TAU, NEUTRAL_MAX, FLAT, UPRIGHT = 15.0, 35.0, 60.0, 50.0
LEAN_POOR = 35.0                      # Randbereich der Wasserwaage
AIM_MIN = 15.0                        # Querstellen: ab hier trifft man den ersten Ballon (FlyGame)
ARMS_CLOSE, ARMS_STRETCHED = 82, 88    # ArmPosture: Abstand in % vom Start
TREMOR_TAU, TREMOR_MIN_S = 0.08, 10   # Tremor: Zittern in Grad
JUMP_SMOOTH_TAU, JUMP_FREE_FALL, JUMP_LANDED, JUMP_MIN_FLIGHT = 0.04, 1.0, 6.0, 0.12
JUMP_PAUSE = 0.5                      # Nachfedern nach der Landung ist kein Sprung
COMPARE_MIN, COMPARE_MAX, COMPARE_STEP = 0.28, 0.8, 5   # Sprungvergleich (JumpGame)
TURN_TAU, TURN_START, TURN_END, TURN_MIN_DEG = 0.05, 1.5, 0.3, 60.0
POCKET_STILL, POCKET_STILL_S, POCKET_HANDLING, POCKET_RETRACT_S = 0.5, 1.5, 4.5, 1.5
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
    in_flight, last_flight = False, None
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
            jm = v if jm is None else jm + (v - jm) * dt / (JUMP_SMOOTH_TAU + dt)
            if jm < JUMP_FREE_FALL:
                air = t if air is None else air
                if t - air >= JUMP_MIN_FLIGHT and (
                        in_flight or last_flight is None or t - last_flight >= JUMP_PAUSE):
                    in_flight, last_flight = True, t
            elif jm >= JUMP_LANDED:
                if in_flight:
                    jumps.append((air, t - air))
                air, in_flight = None, False
    gaps = [b2 - a for a, b2 in zip(c.reps, c.reps[1:])]
    med = sorted(gaps)[len(gaps) // 2] if gaps else 0
    print(f"  Wiederholungen laut aktueller Logik: {len(c.reps)} (Median-Abstand {med:.2f} s)")
    if ex == "Kniebeugen":
        print(f"  Echte Sprünge: {len(jumps)}" + (
            "  Flugzeiten (ms): " + ", ".join(str(int(d * 1000)) for _, d in jumps) if jumps else ""))
        if jumps:
            print("  Vergleich zum letzten Sprung: " + ", ".join(compare([d for _, d in jumps])))
        tr = turns(rows)
        if tr:
            print("  Drehungen: " + ", ".join(f"{t:.1f} s {d:+.0f}°" for t, d in tr))
    if ex == "Klimmzüge":
        kept = pocket(rows, c.reps)
        print(f"  mit Taschen-Logik: {len(kept)}")
    if ex == "Rückenheber" and "grav" in rows:
        z = sorted(r[3] for r in rows["grav"])
        print(f"  Neigung (Schwerkraft z) 5–95 %: {z[len(z) // 20]:.2f} … {z[len(z) * 19 // 20]:.2f} m/s²")
    if ex == "Rückenheber" and grav:
        fly(grav, rows.get("gyro", []), rows.get("grot", []))
        arms(rows)
    if ex in STEER and grav:
        dead, full = STEER[ex]
        side = [-g[1] for g in grav]
        dur_g = grav[-1][0] - grav[0][0] or 1
        turbo = sum(1 for x in side if x > dead) / len(side) * dur_g
        brake = sum(1 for x in side if x < -dead) / len(side) * dur_g
        print(f"  Lenkrad: Turbo {turbo:.1f} s, Bremse {brake:.1f} s "
              f"(seitlich min {min(side):.1f}, max {max(side):.1f} m/s²)")


def compare(flights):
    """Anzeige im Spiel wie JumpGame.onLanded: Höhe ~ Flugzeit², auf 5 % gerundet."""
    out, before = [], None
    for f in flights:
        if not COMPARE_MIN <= f <= COMPARE_MAX:
            out.append("ungültig")
            continue
        if before is None:
            out.append("erster")
        else:
            p = math.floor(((f / before) ** 2 - 1) * 100 / COMPARE_STEP + 0.5) * COMPARE_STEP
            out.append(f"{p:+d} %" if p else "gleich")
        before = f
    return out


def fly(grav, gyro, grot):
    """Steuerung des Flugspiels wie FlyControl.onGravity."""
    side, flat, neutral, start, first = 0, True, None, None, None
    steady = waiting = lo = hi = 0.0
    held = fast = slow = left = right = poor = steepest = 0.0
    holding = []                          # (Zeit, Handy gehalten?)
    prev = grav[0][0]
    for t, x, y, z in grav:
        dt = min(0.2, max(0.0, t - prev))
        prev = t
        lean = math.degrees(math.asin(max(-1, min(1, z / math.sqrt(x * x + y * y + z * z)))))
        flat = abs(lean) > (UPRIGHT if flat else FLAT)
        if side == 0 or abs(x) > SIDE_MIN:
            side = -1 if x < 0 else 1
        wheel = 0 if flat else max(-1, min(1, y * side / WHEEL_FULL))
        if neutral is None:
            if flat:
                steady = waiting = 0.0
            else:
                waiting += dt
                if steady == 0:
                    lo = hi = lean
                lo, hi = min(lo, lean), max(hi, lean)
                steady += dt
                if hi - lo > 2 * CALIB_RANGE:
                    steady = 0.0
                if steady >= CALIB_S:
                    neutral = (lo + hi) / 2
                elif waiting >= CALIB_MAX_S:
                    neutral = lean
                if neutral is not None:
                    neutral = max(-NEUTRAL_MAX, min(NEUTRAL_MAX, neutral))
                    start, first = t, neutral
        holding.append((t, neutral is not None and not flat))
        if neutral is None or flat:
            continue
        held += dt
        neutral += (lean - neutral) * dt / (FOLLOW_TAU + dt)
        neutral = max(-NEUTRAL_MAX, min(NEUTRAL_MAX, neutral))
        d = lean - neutral
        fast += dt * (d > LEAN_DEAD)
        slow += dt * (d < -LEAN_DEAD)
        left += dt * (wheel < -0.9)
        right += dt * (wheel > 0.9)
        poor += dt * (d > max(LEAN_FULL, LEAN_POOR - neutral) or d < min(-LEAN_FULL, -LEAN_POOR - neutral))
        steepest = max(steepest, abs(math.degrees(math.atan2(y * side, x * side))))
    if start is None:
        print("  Flugspiel: Haltung nie erkannt")
        return
    print(f"  Flugspiel: Haltung {first:.0f}° nach {start:.1f} s, gehalten {held:.0f} s, "
          f"voll links {left:.1f} s, voll rechts {right:.1f} s, "
          f"schneller {fast:.1f} s, langsamer {slow:.1f} s")
    shake = tremor(gyro, holding)
    print(f"  Anzeigen: größter Lenkwinkel {steepest:.0f}°, zu weit gekippt {poor:.1f} s, Zittern "
          + (f"±{shake:.1f}°" if shake is not None else "zu kurz gehalten"))

    side = aim(grot, holding)
    if side:
        print(f"  Querstellen: Nase links bis {-min(a for _, _, a in side):.0f}°, rechts bis "
              f"{max(a for _, _, a in side):.0f}°, über {AIM_MIN:.0f}°: links "
              f"{sum(d for _, d, a in side if a < -AIM_MIN):.1f} s, rechts "
              f"{sum(d for _, d, a in side if a > AIM_MIN):.1f} s")


def aim(grot, holding):
    """Querstellen (Richtung wie FlyControl.onRotation) in Grad, - = Nase links, + = rechts.

    Die App misst ab der Richtung kurz vor dem Ballon. Ballons stehen nicht in der
    Aufnahme, darum zählt hier die Abweichung vom gleitenden Median über 30 s.
    """
    def turn(d):
        return (d + 180) % 360 - 180

    out, prev, i, on, base = [], None, 0, False, None
    for t, x, y, z, w in grot:
        dt = 0.0 if prev is None else min(0.2, max(0.0, t - prev))
        prev = t
        while i < len(holding) and holding[i][0] <= t:
            on = holding[i][1]
            i += 1
        if on:
            d = -math.degrees(math.atan2(2 * (y * z - w * x), 2 * (x * z + w * y)))
            base = d if base is None else base
            out.append((t, dt, turn(d - base)))
    result, median, at = [], 0.0, None
    for t, dt, a in out:
        if at is None or t - at > 1:          # einmal pro Sekunde reicht
            near = sorted(b for u, _, b in out[::10] if abs(u - t) < 15)
            median, at = (near[len(near) // 2] if near else a), t
        result.append((t, dt, a - median))
    return result


def tremor(gyro, holding):
    """Zittern in Grad wie Tremor.onGyro/degrees: Median der Sekundenwerte."""
    slow, wob, secs = [0.0] * 3, [0.0] * 3, []
    total = elapsed = 0.0
    prev, i, on = None, 0, False
    for t, *v in gyro:
        dt = 0.01 if prev is None else min(0.2, max(0.001, t - prev))
        prev = t
        while i < len(holding) and holding[i][0] <= t:
            on = holding[i][1]
            i += 1
        for k in range(3):
            slow[k] += (v[k] - slow[k]) * dt / (TREMOR_TAU + dt)
            wob[k] = (wob[k] + (v[k] - slow[k]) * dt) * TREMOR_TAU / (TREMOR_TAU + dt)
        if not on:
            total = elapsed = 0.0
            continue
        total += sum(x * x for x in wob) * dt
        elapsed += dt
        if elapsed >= 1:
            secs.append(math.degrees(math.sqrt(total / elapsed)))
            total = elapsed = 0.0
    return sorted(secs)[len(secs) // 2] if len(secs) >= TREMOR_MIN_S else None


def arms(rows):
    """Armhaltung aus den arme-Zeilen: gefundene Gesichter je Lenkwinkel, Abstand, Anteil je Haltung."""
    data = [r for r in rows.get("arme", []) if len(r) >= 6]
    if not data:
        return
    grav, i, seen = rows.get("grav", []), 0, {False: [0, 0], True: [0, 0]}
    for r in data:
        i = grav_at(grav, r[0], i)
        steep = bool(grav) and abs(grav[i][2]) > WHEEL_FULL / 2
        seen[steep][0] += r[1] > 0
        seen[steep][1] += 1
    share = " / ".join(f"{100 * a / b:.0f} %" if b else "–" for a, b in seen.values())
    print(f"  Armhaltung: Gesicht gefunden (gerade / stark gelenkt) {share}")
    d = sorted(r[5] for r in data if r[1] > 0 and r[5] > 0)
    if d:
        n = len(d)
        print(f"    Abstand vom Start: 10 % {d[n // 10]:.0f}, Mitte {d[n // 2]:.0f}, 90 % {d[n * 9 // 10]:.0f}; "
              f"zu nah {100 * sum(x < ARMS_CLOSE for x in d) / n:.0f} %, "
              f"gestreckt {100 * sum(x > ARMS_STRETCHED for x in d) / n:.0f} % der Messungen")


def grav_at(grav, t, i):
    while i + 1 < len(grav) and grav[i + 1][0] <= t:
        i += 1
    return i


def turns(rows):
    """Drehungen um die Senkrechte wie TrainingActivity.detectTurn (Grad, + = gegen den Uhrzeigersinn)."""
    grav, gyro = rows.get("grav", []), rows.get("gyro", [])
    out, gi, ys, ang, peak, prev = [], 0, 0.0, 0.0, 0.0, None
    for row in gyro:
        t = row[0]
        gi = grav_at(grav, t, gi)
        if not grav or grav[gi][0] > t:
            continue
        g = grav[gi][1:4]
        n = math.sqrt(sum(x * x for x in g))
        yaw = sum(a * b for a, b in zip(row[1:4], g)) / n
        dt = 0.01 if prev is None else min(0.2, max(0.001, t - prev))
        prev = t
        ys += (yaw - ys) * dt / (TURN_TAU + dt)
        if abs(ys) > TURN_END:
            ang += yaw * dt
            peak = max(peak, abs(ys))
        elif ang:
            deg = math.degrees(ang)
            if peak > TURN_START and abs(deg) > TURN_MIN_DEG:
                out.append((t, deg))
            ang = peak = 0.0
    return out


def pocket(rows, reps):
    """Klimmzüge in der Tasche wie TrainingActivity.pocketGate: gültige Wiederholungen."""
    gyro = rows.get("gyro", [])
    if not gyro:
        return reps
    events, armed, still = [], False, None
    for row in gyro:
        t = row[0]
        n = math.sqrt(sum(x * x for x in row[1:4]))
        if armed:
            if n > POCKET_HANDLING:
                armed, still = False, None
                events.append(("aus", t))
        elif n < POCKET_STILL:
            still = t if still is None else still
            if t - still > POCKET_STILL_S:
                armed = True
                events.append(("an", t))
        else:
            still = None
    kept, on, k = [], False, 0
    for r in reps:
        while k < len(events) and events[k][1] <= r:
            on = events[k][0] == "an"
            k += 1
        if on:
            # Zurückgenommen, wenn kurz danach der Ruck beim Herausnehmen kommt.
            nxt = events[k] if k < len(events) else None
            if not (nxt and nxt[0] == "aus" and nxt[1] - r <= POCKET_RETRACT_S):
                kept.append(r)
    return kept


if __name__ == "__main__":
    for p in sys.argv[1:]:
        analyse(p)
