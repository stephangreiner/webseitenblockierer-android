# Signaturschlüssel einrichten (einmalig, Windows)

Danach lassen sich neue Versionen einfach über die alte App installieren.
Du brauchst einen Windows-PC und bist im Browser bei GitHub angemeldet.

**Wichtig:** Schlüssel und Passwort niemandem schicken, auch nicht in den Chat.

## 1. Schlüssel erzeugen

1. Windows-Taste drücken, `PowerShell` eintippen, **Windows PowerShell** öffnen.
2. Den ganzen Block kopieren (Symbol rechts oben im Kasten), ins blaue Fenster
   mit **Rechtsklick** einfügen und **Enter** drücken. Warnt Windows vor
   mehreren Zeilen, auf **Trotzdem einfügen** klicken.

```powershell
& {
    $ErrorActionPreference = 'Stop'
    $ordner = Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'Webseitenblockierer-Schluessel'
    $datei = Join-Path $ordner 'signatur.p12'
    if (Test-Path $datei) { Write-Host "Es gibt schon einen Schluessel: $datei - nichts geaendert."; return }

    # Zufaelliges Passwort
    $bytes = New-Object byte[] 30
    $zufall = [Security.Cryptography.RandomNumberGenerator]::Create()
    $zufall.GetBytes($bytes)
    $passwort = [Convert]::ToBase64String($bytes) -replace '[+/=]', ''

    # Schluessel und selbst signiertes Zertifikat, 30 Jahre gueltig
    $rsa = [Security.Cryptography.RSA]::Create(4096)
    $antrag = New-Object Security.Cryptography.X509Certificates.CertificateRequest -ArgumentList 'CN=Webseitenblockierer', $rsa, ([Security.Cryptography.HashAlgorithmName]::SHA256), ([Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $zertifikat = $antrag.CreateSelfSigned([DateTimeOffset]::Now.AddDays(-1), [DateTimeOffset]::Now.AddYears(30))
    $inhalt = $zertifikat.Export([Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $passwort)
    New-Item -ItemType Directory -Force $ordner | Out-Null
    [IO.File]::WriteAllBytes($datei, $inhalt)

    Write-Host "Schluessel gespeichert: $datei"
    Set-Clipboard -Value ([Convert]::ToBase64String($inhalt))
    Read-Host '1) Der SCHLUESSEL ist in der Zwischenablage. In GitHub als SIGNING_KEYSTORE_BASE64 einfuegen und speichern, dann hier Enter' | Out-Null
    Set-Clipboard -Value $passwort
    Read-Host '2) Das PASSWORT ist in der Zwischenablage. In GitHub als SIGNING_PASSWORD einfuegen UND im Passwortmanager speichern, dann hier Enter' | Out-Null
    Set-Clipboard -Value ' '
    Write-Host 'Fertig. Die Zwischenablage ist geleert.'
}
```

Das Fenster jetzt offen lassen, noch nicht Enter drücken.

## 2. In GitHub eintragen

1. Diese Seite öffnen:
   [Neues Secret anlegen](https://github.com/stephangreiner/webseitenblockierer-android/settings/secrets/actions/new)
2. **Name:** `SIGNING_KEYSTORE_BASE64`, **Secret:** Feld anklicken, `Strg+V`,
   dann **Add secret**.
3. Im blauen Fenster **Enter** drücken. Jetzt ist das Passwort kopiert.
4. Die Seite aus Punkt 1 noch einmal öffnen. **Name:** `SIGNING_PASSWORD`,
   **Secret:** `Strg+V`, dann **Add secret**.
5. Das Passwort mit `Strg+V` auch im Passwortmanager speichern.
6. Im blauen Fenster **Enter** drücken.

Falls du den Zwischenablage-Verlauf nutzt (`Windows+V`), dort **Alle löschen**.

## 3. Schlüssel sichern

Die Datei `signatur.p12` liegt unter *Dokumente → Webseitenblockierer-Schluessel*.
Eine Kopie an einem zweiten Ort ablegen, zum Beispiel im Passwortmanager oder auf
einem USB-Stick. GitHub zeigt Secrets nie wieder an: Gehen Datei oder Passwort
verloren und auch die Secrets, ist wieder eine Neuinstallation nötig.

## 4. App ein letztes Mal neu installieren

Erst **nach** dem Merge des Pull Requests und dem fertigen Build:

1. Die alte App auf dem Handy deinstallieren. Guthaben, Sperrliste, Statistik,
   Bilder und Songs gehen dabei voraussichtlich verloren. Was du behalten willst,
   vorher notieren oder in der App teilen (Aufzeichnungen, Fotos).
2. Die [neue APK](https://github.com/stephangreiner/webseitenblockierer-android/releases/download/android-latest/app-debug.apk)
   laden und installieren.
3. Bedienungshilfe und „Über anderen Apps anzeigen“ wieder erlauben und die
   gesperrten Seiten neu eintragen.

Ab dann reicht bei jedem Update: neue APK laden und installieren.
