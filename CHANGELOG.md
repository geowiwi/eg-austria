# Änderungen

## Unveröffentlicht

- Neu laden während eines laufenden Abrufs zeigt keinen Fehler „Job was cancelled“ mehr; Abmelden bricht laufende Abrufe ab, damit keine alten Daten in der neuen Anmeldung landen
- Alle Abrufe der App teilen sich die Drosselung auf höchstens eine Anfrage pro Sekunde (bisher galt sie je Bildschirm)
- Anschlussleistung: gesicherte Leistung immer aus den zwei höchsten Spitzen; Anzeige ohne „,0“ (z. B. „15 kW“)
- Demo-Modus: keine Benachrichtigungen zu erfundenen Abrechnungen; Demo-Spitzen fest im Jahr 2026

## 1.1.0

- Auswertung: **Anschlussleistung ab 2027** – die zwei höchsten Viertelstunden-Spitzen beim Bezug 2026 und die daraus gesicherte Leistung, mit dem Dezember-Tipp aus dem Portal (bis 31.12.2026)
- Auswertung: **Teilnahmefaktor** – aktuelle Aufteilung jedes Zählpunkts auf die Gemeinschaften, bereits geplante Änderungen und Verlauf der letzten 30 Tage
- Geld: **Kommende Abrechnung** – offene Monate mit Betrag, Hinweis bei noch unvollständigen Daten und Summe
- Fehlen diese Daten im Portal, blendet die App die jeweilige Karte einfach aus

## 1.0.3

- Anmeldelinks im neuen Format des Portals (`/login#t=…`) werden erkannt. Das war die Ursache für „Kein Anmeldelink erkannt (erhalten: https://portal.eg-austria.at/login)“. Ältere Links mit `?token=` funktionieren weiter.

## 1.0.2

- Anmeldelink: Das Token wird in jedem Format erkannt, nicht nur als JWT (wie im Portal selbst). Wahrscheinliche Ursache für „App beginnt nach dem Teilen wieder von vorne“
- Fehlermeldungen bei der Anmeldung stehen jetzt ganz oben und sind auch auf kleinen Bildschirmen ohne Scrollen sichtbar
- Teilen in die App öffnet die laufende App, die Anmeldung geht dort weiter, statt neu zu beginnen
- Weiterleitungen über http und Weiterleitungsseiten (Meta-Refresh) werden ebenfalls aufgelöst
- Beim Öffnen über „Zuletzt verwendet“ wird ein früher geteilter Anmeldelink nicht nochmal verarbeitet

## 1.0.1

- Updates in der App: neue Versionen auf GitHub werden angezeigt (auf Wunsch auch als Benachrichtigung) und nach Bestätigung installiert; die APK wird vorher auf denselben Signaturschlüssel geprüft. Abschaltbar unter Einstellungen.
- Anmeldelink teilen: Weitergeleitete Links (z. B. Klick-Tracking im Mailprogramm) werden jetzt aufgelöst
- Klare Meldung, wenn statt des Links aus der Mail eine andere Seite geteilt wurde, mit der erhaltenen Adresse
- Ein geteilter Anmeldelink beendet den Demo-Modus und meldet an, statt ignoriert zu werden
- Demo-Modus mit Viertelstundenwerten und abwechslungsreicheren Tagen

## 1.0.0 – erste Veröffentlichung

- Anmeldung per E-Mail-Link aus dem Portal oder mit API-Token
- Energie: Tag, Woche, Monat, Jahr; Gemeinschaft vs. Lieferant/Netz; Kosten und Erlös
- Auswertung: typischer Tag mit bester Uhrzeit, Ersparnis mit eigenen Tarifen, Nachteinspeisung (Speicher), 12-Monats-Trend, Datenqualität
- Abrechnungsbuchungen
- Widget für den laufenden Monat, Bezug/Einspeisung umschaltbar
- Optionale Benachrichtigungen bei neuer Abrechnung und fehlenden Daten
- CSV-Export, Demo-Modus
