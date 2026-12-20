# EG Austria inoffiziell

Android-App, die die Daten deiner Energiegemeinschaft aus dem Mitgliederportal von EG Austria anzeigt und auswertet – **nur lesend**.

> Privates Projekt, **nicht von EG Austria oder einer Energiegemeinschaft**. Ändert sich das Portal, kann die App vorübergehend nicht funktionieren.

## Funktionen

- **Energie:** Verbrauch und Erzeugung pro Tag, Woche, Monat und Jahr, aufgeteilt in „aus/an die Gemeinschaft“ und „Lieferant/Netz“, mit Kosten und Erlös
- **Auswertung:**
  - *Typischer Tag:* zu welcher Uhrzeit Strom aus der Gemeinschaft kommt (Schnitt der letzten 4 Wochen) und das beste 3-Stunden-Fenster für große Verbraucher
  - *Ersparnis:* mit eigenem Strompreis und Einspeisetarif, für 12 Monate und den laufenden Monat
  - *Nachteinspeisung:* Einspeisung zwischen Sonnenunter- und -aufgang (z. B. aus dem Speicher), auf die Viertelstunde genau und für dein Bundesland berechnet; Anteil an die Gemeinschaft nachts vs. tagsüber, beste Stunde
  - *12-Monats-Trend* mit Vorjahresvergleich
  - *Datenqualität:* Verzögerung, fehlende Tage, vorläufige Werte des Netzbetreibers
  - *Teilnahmefaktor:* aktuelle Aufteilung des Zählpunkts auf die Gemeinschaften und Verlauf der letzten 30 Tage
  - *Anschlussleistung ab 2027:* die zwei höchsten Viertelstunden-Spitzen 2026 und die daraus gesicherte Leistung, berechnet wie im Portal
- **Geld:** kommende Abrechnung (offene Monate, vorläufig oder fertig) und Buchungen aus der Abrechnung
- **Widget:** laufender Monat bis zum letzten Tag mit Daten, Vergleich zum Vormonat, Bezug/Einspeisung per Tippen umschaltbar, beste Uhrzeit
- **Benachrichtigungen** (optional): neue Abrechnung, mehrere Tage ohne Daten, neue App-Version
- **Updates** aus den GitHub-Releases, mit Bestätigung installieren
- **CSV-Export** (Excel-tauglich: `;`, Dezimalkomma, UTF-8)
- **Demo-Modus** zum Ausprobieren ohne Konto

## Screenshots

Aufgenommen im Demo-Modus, keine echten Daten.

<p>
  <img src="docs/screenshots/energie.png" width="240" alt="Energie: Monatsübersicht mit Anteil aus der Gemeinschaft">
  <img src="docs/screenshots/typischer-tag.png" width="240" alt="Auswertung: typischer Tag und beste Uhrzeit">
  <img src="docs/screenshots/ersparnis.png" width="240" alt="Auswertung: Ersparnis mit eigenen Tarifen">
</p>
<p>
  <img src="docs/screenshots/nachteinspeisung.png" width="240" alt="Auswertung: Nachteinspeisung aus dem Speicher">
  <img src="docs/screenshots/trend.png" width="240" alt="Auswertung: 12-Monats-Trend und Datenqualität">
  <img src="docs/screenshots/geld.png" width="240" alt="Geld: Abrechnungsbuchungen">
</p>
<p>
  <img src="docs/screenshots/widget.png" width="320" alt="Widget für den Startbildschirm">
</p>

## Installation

APK aus den [Releases](../../releases) laden und öffnen; Android fragt einmal nach „Unbekannte Apps installieren“.
Updates: Ab 1.0.1 zeigt die App neue Versionen selbst an und installiert sie nach Bestätigung (abschaltbar unter Einstellungen → „Nach Updates suchen“; vorher wird geprüft, dass die APK mit demselben Schlüssel signiert ist). Alternativ [Obtainium](https://github.com/ImranR98/Obtainium) mit der Adresse dieses Repos.

Voraussetzung: Android 8.0 oder neuer.

## Anmeldung und Datenschutz

- E-Mail-Adresse eingeben, den Link aus der Portal-Mail antippen oder per „Teilen“ an die App schicken. Die App legt sich damit einen eigenen API-Zugang (`EG Austria inoffiziell (Gerät)`, 1 Jahr gültig) an; im Portal jederzeit widerrufbar.
- Alternativ einen im Portal erstellten API-Token einfügen.
- Der Zugang wird mit einem Schlüssel aus dem Android Keystore verschlüsselt gespeichert und ist vom Backup ausgenommen.
- Die App spricht mit `portal.eg-austria.at` und, für die Update-Prüfung, mit GitHub (`api.github.com`, Download über `github.com`). Kein eigener Server, kein Tracking, keine Werbung, keine Analyse-Bibliotheken.
- Höchstens eine Anfrage pro Sekunde; das Widget aktualisiert etwa alle 6 Stunden.

## Verwendete Endpunkte (`https://portal.eg-austria.at/api`)

| Zweck | Endpunkt |
|---|---|
| Login-Link anfordern / Sitzung / API-Token | `POST /v1/portal/portal-session/send-link`, `…/start`, `…/token`, `…/end` |
| Mitglieder | `GET /v1/portal/portal-session` |
| Zählpunkte & Gemeinschaften | `GET /v1/portal/member/{id}/metering-point` |
| Verbrauch/Erzeugung | `GET /v1/portal/member/{id}/analysis-data?aggregation=FifteenMinutes\|Hour\|Day\|Month&startDate&endDate&energyCommunityIds&mpIds` |
| Abrechnung | `GET /v1/portal/member/{id}/billing/transactions` |
| Kommende Abrechnung | `GET /v1/portal/member/{id}/billing/pending-invoices` |
| Leistungsspitzen 2026 | `GET /v1/portal/member/{id}/analysis-data/power-peaks-2026` |
| Teilnahmefaktor-Verlauf | `GET /v1/portal/member/{id}/metering-point/{mpId}/part-factor-changes?energyCommunityId` |

Die API ist von EG Austria nicht als stabil zugesagt. Ideen für weitere Auswertungen: [docs/IDEEN.md](docs/IDEEN.md). Feldnamen nach der Home-Assistant-Integration [magicdude4eva/ha-eg-austria](https://github.com/magicdude4eva/ha-eg-austria).

## Bauen

Kotlin, Jetpack Compose, Glance (Widget), WorkManager; Gradle 9.6, Android Gradle Plugin 9.5. JDK 17–21.

```bash
./gradlew testDebugUnitTest assembleDebug     # Entwicklungsversion „EG Austria Debug“
./gradlew assembleRelease                     # signiert, wenn keystore.properties vorhanden
```

Für signierte Releases `keystore.properties.example` nach `keystore.properties` kopieren und ausfüllen (wird nicht eingecheckt). Bei jedem Release `versionCode` in `app/build.gradle.kts` erhöhen.

## Lizenz

MIT, siehe [LICENSE](LICENSE). Schrift Montserrat: SIL Open Font License 1.1 ([licenses/Montserrat-OFL.txt](licenses/Montserrat-OFL.txt)).
