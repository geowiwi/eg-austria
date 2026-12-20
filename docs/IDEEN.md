# Ideen für weitere Funktionen

Was die Portal-API außerdem liefert und warum es (noch) nicht in der App ist. Geprüft am 20.12.2026 mit echten Daten; die Liste wird regelmäßig neu bewertet.

| Idee | Endpunkt | Stand | Einbauen, wenn … |
|---|---|---|---|
| **Zero-Tarif:** wer an wen Strom verschenkt, seit wann, Status | `metering-point` (`sendingZeroPlans`, `receivingZeroPlans`) | Pläne vorhanden, aber **keine Mengen**: wie viel kWh verschenkt wurden, steht nur in den Rechnungen. Das Portal schreibt bei den Auswertungen selbst „Zero-Option nicht berücksichtigt“. | die API die verschenkten Mengen liefert, oder Mitglieder nach einer reinen Übersicht der Pläne fragen |
| **Vergleich mit der Gemeinschaft:** „Typischer Tag“ neben dem Durchschnitt aller Mitglieder | `analysis-data/community-average-day` | funktioniert, gleiche Struktur wie der eigene Tagesverlauf | Platz für eine zweite Linie im Diagramm gefunden ist, oder Nachfrage besteht |
| **Nachtbonus** zur Nachteinspeisung | `night-bonus` (`amount`, `points`, `asOf`, `communities`) | funktioniert, bisher nur Nullwerte gesehen; Bedingungen des Bonus unbekannt | echte Werte > 0 auftauchen und die Regeln bekannt sind |
| **Benachrichtigung bei Teilnahmefaktor-Änderung** | `part-factor-changes` | Faktoren ändern sich seit Herbst 2026 fast täglich; eine Meldung pro Änderung wäre lästig | sich die Änderungen beruhigen, oder als Meldung nur bei großen Sprüngen (z. B. > 20 Prozentpunkte) |
| Datenvollständigkeit pro Tag | `analysis-data/day-completeness` | funktioniert; die App berechnet das schon selbst | die eigene Berechnung danebenliegt |
| Wartungsarbeiten des Netzbetreibers | `network-operator-maintenance` | funktioniert, derzeit leer | Einträge auftauchen |
| Hinweise zu Zählpunkten | `metering-point/notifications` | funktioniert, derzeit leer | Einträge auftauchen |
| Bonusbuchungen | `bonus-transactions?transactionSystem=…` | Wert für `transactionSystem` unbekannt | der Parameter bekannt ist |
| iPhone | – | zurückgestellt: eine Web-App scheitert an fehlendem CORS im Portal, eine native App braucht ein Apple-Entwicklerkonto | EG Austria CORS freigibt oder genug Nachfrage besteht |

## Was die regelmäßige Prüfung ansieht

- neue oder geänderte Endpunkte und Felder im Portal-Code (z. B. Mengen beim Zero-Tarif, Regeln zum Nachtbonus)
- neue Funktionen im Portal, die in der App fehlen
- Wünsche im Forum-Thema zur App
