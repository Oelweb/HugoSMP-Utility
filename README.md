<img src="branding/logo.png" width="120" align="right" alt="HugoUtility-Logo">

# HugoUtility

Client-Mod (Fabric) für HugoSMP. **Inoffiziell, nicht von HugoSMP.**
Unterstützt: 26.4.1, 26.4, 26.3, 26.2, 26.1.2, 1.21.11. Braucht Fabric API.

## Installieren
Das Jar mit deiner Minecraft-Version aus `build/libs` zusammen mit der [Fabric API](https://modrinth.com/mod/fabric-api) in den `mods`-Ordner legen.

Fertige Jars gibt es unter [Releases](https://github.com/Oelweb/HugoSMP-Utility/releases/latest).

## Updates
Beim Spielstart fragt die Mod bei GitHub nach einer neuen Version und lädt sie in den `mods`-Ordner. Ab dem nächsten Start läuft sie, das alte Jar wird dann gelöscht.
Unter **Allgemein** lässt sich das auf „Nur melden“ oder „Aus“ stellen, und du kannst selbst suchen.

## Module
Am Anfang sind nur Name kopieren, Quick Search, Marktfenster, Preis-Tooltip, AH-Markierung, Spieler-Notizen und Shulker-Vorschau an.
Den Rest schaltest du im Menü auf den Karten ein, oder über ein Profil unter **Allgemein**.
Klick auf eine Karte öffnet ihre Einstellungen.

## Tasten (auf der Seite des Moduls änderbar)
| Taste | Funktion |
| --- | --- |
| Rechts-Shift | Menü, auch über den Button im Escape-Menü (änderbar unter Allgemein) |
| STRG + C | Block- oder Itemnamen kopieren, im Inventar mit Umschalt die ganze Beschreibung |
| STRG + F / STRG + G | Block oder Item im AH / bei den Orders suchen |
| K | Marktfenster |
| R | Command-Rad (erst einschalten) |
| N | Spielerliste: markieren und Notizen |
| H | Verkaufshilfe fürs Item in der Hand (erst einschalten) |
| J | Spieler-Lookup (erst einschalten) |
| X halten | Zoom (erst einschalten) |

## Nach Preis suchen und Alarme
Im Marktfenster unter der Suche **unter**, **über** oder **ca.** wählen und einen Stückpreis eintragen, z. B. `1,5k`.
Rechts beim Item unter **Alarm** genauso einen Alarm setzen. Bleibt der Preis leer, pingt es, sobald das Item überhaupt auftaucht.
Items, die gerade keiner verkauft, findest du über die Suche in den Tabs **Alarme** und **Liste**.
Wie genau „ca.“ ist, steht in den Einstellungen vom Marktfenster.
Zu jedem Alarm kommt eine Chat-Zeile. Chat öffnen und anklicken sucht das Item im AH oder bei den Orders (abschaltbar beim Marktfenster).
Die Mod kennt nur Preise, die du selbst in `/ah` oder `/order` gesehen hast, und meldet sich auch nur dabei.

## Einkaufsliste
Tab **Liste** im Marktfenster: Item suchen, Menge und Höchstpreis eintragen. Was im Inventar und in Shulkern liegt, zählt mit.

## Eigene Profile
Unter **Allgemein** speichern, umbenennen, überschreiben, löschen und als Code teilen.
Beim Teilen bleiben Texte wie Befehle und vertraute Spieler draußen, damit ein fremder Code keine Befehle unterschieben kann.

## Bauen
`./gradlew build` baut und testet alle Versionen, die Jars liegen danach in `build/libs`.
Versionsunterschiede stehen in `compat/` und `mixin/` als Stonecutter-Kommentare.

Einstellungen: `config/hugoutility.json`, Preise: `config/hugoutility-prices.json`.
