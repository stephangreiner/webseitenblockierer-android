# Hinweise für Claude

- Android-App (Kotlin, ohne Compose), UI größtenteils in Code. Sprache der App und
  der Dokumentation: Deutsch.
- Bauen nur über GitHub Actions (Pull Request baut, Push auf `main` veröffentlicht
  die APK im Release `android-latest`). Lokal gibt es kein Android-SDK.
- **Bewegungsdaten:** `daten/` enthält aufgezeichnete Trainingsrunden des Nutzers
  und die Erkenntnisse daraus (`daten/README.md`). Bei Änderungen an Zählung
  (`RepCounter.kt`, `TrainingActivity.kt`) oder Spielsteuerung
  (`GameView.kt`, `JumpGame.kt`, `FlyGame.kt`, `FlyControl.kt`, `ArmPosture.kt`, `GlowGame.kt`, `ClimbGame.kt`) die Aufnahmen mit
  `python3 daten/werkzeuge/auswerten.py daten/bewegungen/*.csv` prüfen und das
  Skript mitziehen. Neue Uploads dort ablegen und die Tabelle ergänzen.
- **Signatur:** Der feste Schlüssel liegt nur in den GitHub-Secrets
  `SIGNING_KEYSTORE_BASE64` und `SIGNING_PASSWORD` (siehe `signatur/ANLEITUNG.md`).
  Schlüssel und Passwort nie ins Repository, in den Chat oder in Protokolle.
