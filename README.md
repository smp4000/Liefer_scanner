# Wareneingang Scanner

System zur digitalen Erfassung von Wareneingängen mit einem Android-Handheld-Scanner (Netum Q700). Gescannte EAN-Barcodes werden gegen eine Artikeldatenbank geprüft, als PDF-Tableau aufbereitet und automatisch per E-Mail versendet.

---

## Übersicht

Das System besteht aus zwei Teilen:

| Teil | Technologie |
|------|-------------|
| Android-App (`WareneingangScanner/`) | Kotlin, MVVM, Retrofit2, Material Design |
| PHP-Backend (`api.php`, `PdfTableau.php`) | PHP 8, PDO/MySQL, TCPDF, PHPMailer |

---

## Funktionsweise

### Scanvorgang

1. Mitarbeiter gibt den Lieferantennamen ein und wählt das Lieferdatum
2. Scanner liest EAN-8 oder EAN-13 Barcodes
3. Die App fragt das Backend nach Artikelname und Verpackungsmenge (`quantity`)
4. **Bekannte EAN**: Artikel wird zur Liste hinzugefügt, bei erneutem Scan wird die Menge addiert
5. **Unbekannte EAN**: Dialog öffnet sich – Mitarbeiter kann Artikelname und Menge manuell eingeben; Scanner wird währenddessen gesperrt
6. Jede Position bleibt als eigene Zeile erhalten (keine stille Zusammenführung)

### Kisten-Gruppierung (optional)

- Zigarettenlieferungen bestehen oft aus mehreren Kisten
- Über „Kiste abschließen" wird die aktuelle Kiste eingefroren und eine neue begonnen
- Im PDF erscheinen Kisten-Trennheader: `📦 Kiste 1 (8 Scans · 7 Positionen)`
- Die Kistenfunktion ist vollständig optional – ohne Kisten läuft der Ablauf wie bisher

### Speichern & E-Mail

1. Klick auf „Senden & PDF" speichert alle Artikel in der Datenbank
2. Das Backend generiert automatisch ein PDF-Tableau mit EAN-Barcodes
3. Das PDF wird per SMTP (Strato) als Anhang an eine konfigurierte E-Mail-Adresse gesendet

---

## PDF-Tableau

- Format: DIN A4 Hochformat, 3 Spalten × 8 Zeilen pro Seite
- Jede Zelle enthält: laufende Nummer, EAN-Barcode (EAN-13/EAN-8), Artikelname, Menge
- Seitenheader: `EAN-Scanntableau | Lieferant: … | Datum: … | Seite X/Y`
- Bei Kisten: farbiger Trennbalken zwischen den Gruppen

---

## Badge-Zähler

Das rote Badge in der Toolbar zeigt die **Anzahl der Scan-Vorgänge** der aktuellen Sitzung – nicht die Anzahl der Positionen und nicht die Summe der Mengen.

---

## Projektstruktur

```
Lieferrung/
├── api.php                  # REST-API: lookup, save, email, history, setup
├── PdfTableau.php           # PDF-Generierung mit TCPDF
├── composer.json            # PHP-Abhängigkeiten
├── config.php               # Datenbankzugangsdaten (nicht im Repo – siehe config.example.php)
├── mail_config.php          # SMTP-Konfiguration (nicht im Repo – siehe mail_config.example.php)
└── WareneingangScanner/     # Android-Projekt (Kotlin)
    └── app/src/main/java/com/aralwelle/wareneingang/
        ├── MainActivity.kt              # Haupt-Activity: Scanner, Kisten-UI, Dialoge
        ├── HistoryActivity.kt           # Verlauf gespeicherter Sitzungen
        ├── ScanBeeper.kt                # AudioTrack-Töne (Fehlermelodie bei unbekannter EAN)
        ├── data/
        │   ├── ApiModels.kt             # Request/Response-Datenklassen (Gson)
        │   ├── ApiService.kt            # Retrofit-Interface
        │   ├── RetrofitClient.kt        # Retrofit-Instanz (Base-URL konfigurierbar)
        │   └── ScanItem.kt              # Artikel-Datenmodell (mit UUID, kisteNr)
        ├── ui/
        │   ├── ScanAdapter.kt           # RecyclerView-Adapter für gescannte Artikel
        │   └── HistoryAdapter.kt        # RecyclerView-Adapter für Verlauf
        └── viewmodel/
            ├── MainViewModel.kt         # Scan-Logik, Kisten-Verwaltung, Speichern
            └── HistoryViewModel.kt      # Verlauf laden
```

---

## Datenbankschema

```sql
-- Wird automatisch angelegt über api.php?action=setup
CREATE TABLE scan_sessions (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    session_id   VARCHAR(36) NOT NULL,
    ean          VARCHAR(20) NOT NULL,
    article_name VARCHAR(255),
    menge        INT DEFAULT 1,
    lieferant    VARCHAR(255),
    lieferdatum  DATE,
    rolli_nr     VARCHAR(100),
    kiste_nr     INT DEFAULT 0,       -- 0 = keine Kistenzuordnung
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE scan_session_meta (
    session_id   VARCHAR(36) PRIMARY KEY,
    scan_count   INT DEFAULT 0,       -- Anzahl Scan-Vorgänge gesamt
    kiste_scans  TEXT,                -- JSON: [{kiste_nr, scans}, ...]
    created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

Vorausgesetzte Tabellen (bestehende Artikeldatenbank):

```sql
tms_artikels      (tmsNo, article_name, deleted_at)
tms_artikel_eans  (tmsNo, ean, quantity, deleted_at)
```

---

## API-Endpunkte

| Action | Methode | Beschreibung |
|--------|---------|--------------|
| `lookup` | GET | EAN nachschlagen → `{found, ean, article_name, quantity}` |
| `save` | POST | Sitzung speichern (JSON-Body mit items, scan_count, kiste_scan_counts) |
| `email` | GET | PDF generieren und per E-Mail versenden |
| `history` | GET | Letzte 20 Sitzungen abrufen |
| `setup` | GET | Tabellen anlegen / migrieren |

---

## Einrichtung Backend

### Voraussetzungen

- PHP 8.0+, MySQL, Composer

### Installation

```bash
cd Lieferrung/
composer install

# Konfigurationsdateien anlegen
cp config.example.php config.php
cp mail_config.example.php mail_config.php
# Zugangsdaten in beiden Dateien eintragen

# Tabellen anlegen (einmalig)
curl "https://dein-server.de/Lieferrung/api.php?action=setup"
```

---

## Einrichtung Android-App

### Voraussetzungen

- Android Studio, Android SDK 26+
- Gerät: Netum Q700 (oder anderer HID-Barcode-Scanner mit Android 11+)

### Build

```bash
cd WareneingangScanner/
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

### Base-URL anpassen

In [`RetrofitClient.kt`](WareneingangScanner/app/src/main/java/com/aralwelle/wareneingang/data/RetrofitClient.kt) die Server-URL eintragen:

```kotlin
private const val BASE_URL = "https://dein-server.de/Lieferrung/"
```

---

## Scanner-Integration (Netum Q700)

Der Scanner gibt Barcodes auf zwei Wegen aus:

- **HID-Tastatureingabe** → `EditText` mit `TextWatcher` und 300 ms Debounce
- **Intent-Broadcast** → `BroadcastReceiver` für `com.netum.scanner.ACTION_SCAN`

Während ein Dialog geöffnet ist (unbekannte EAN), wird der Scanner vollständig gesperrt. Ein `TextWatcher`-Burst-Filter (`≥ 4 Zeichen in < 300 ms`) verhindert, dass Scanner-Eingaben in Textfelder des Dialogs gelangen.

---

## Fehlertonkonzept

| Situation | Ton |
|-----------|-----|
| Bekannte EAN gescannt | Kein Extra-Ton (Standardton des Geräts) |
| Unbekannte EAN / Fehler | Zweistufige Melodie: 1000 Hz → 350 Hz (AudioTrack, PCM) |

---

## PHP-Abhängigkeiten

```json
{
  "require": {
    "phpmailer/phpmailer": "^6.9",
    "tecnickcom/tcpdf": "^6.7"
  }
}
```

---

## Hinweise

- `config.php` und `mail_config.php` enthalten Zugangsdaten und sind nicht im Repository enthalten
- Der `vendor/`-Ordner ist ebenfalls ausgeschlossen – nach dem Klonen `composer install` ausführen
- `kiste_nr = 0` bedeutet keine Kistenzuordnung (rückwärtskompatibel)
- Duplikate werden **innerhalb einer Kiste** zusammengeführt (Menge addiert); nach „Kiste abschließen" beginnt die Prüfung neu
