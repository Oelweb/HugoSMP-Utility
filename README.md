<img src="branding/logo.png" width="120" align="right" alt="HugoUtility logo">

# HugoUtility

Client mod (Fabric) for HugoSMP. **Unofficial, not made by HugoSMP.**
Supports 26.4.1, 26.4, 26.3, 26.2, 26.1.2 and 1.21.11. Requires Fabric API.

## Install
Download the jar for your Minecraft version from [Releases](https://github.com/Oelweb/HugoSMP-Utility/releases/latest) and put it into your `mods` folder together with the [Fabric API](https://modrinth.com/mod/fabric-api).

## Updates
When the game starts, the mod asks GitHub for a new version and downloads it into the `mods` folder. It is active from the next start on, and the old jar is deleted then.
Under **General** you can switch this to "Notify only" or "Off" and search for updates yourself.

## Language
The mod follows the game language: German if the game is German, English otherwise. You can choose the language yourself under **General → Language**.

## Modules
At first only Copy name, Quick Search, Market window, Price tooltip, AH highlight, Player notes and Shulker preview are on.
Turn on the rest on their cards in the menu, or with a profile under **General**. Clicking a card opens its settings.

## Keys (can be changed on the page of each module)
| Key | Function |
| --- | --- |
| Right Shift | Menu, also available through the button in the pause menu (change it under General) |
| CTRL + C | Copy the name of a block or item; in inventories with Shift the whole description |
| CTRL + F / CTRL + G | Search the block or item in the AH / at the orders |
| K | Market window |
| N | Player list: tags and notes |
| H | Sell helper for the item in your hand (turn on first) |
| R | Command wheel (turn on first) |
| J | Player lookup (turn on first) |
| Hold X | Zoom (turn on first) |

## Price filter and alerts
In the market window choose **max**, **min** or **about** below the search and enter a unit price, e.g. `1.5k`.
Alerts work the same way: select an item and open **Alert** on the right. Leave the price empty to be pinged as soon as the item shows up at all.
Items nobody is selling right now can be found through the search in the **Alerts** and **List** tabs. How exact "about" is can be set in the market window settings.
Every alert also writes a chat line. Open the chat and click it to search for the item (can be turned off).
The mod only knows prices you have seen yourself in `/ah` or `/order`, and it only reports while you browse there.

## Shopping list
**List** tab in the market window: search for an item, enter an amount and a maximum price. Items in your inventory and in shulkers inside it count.

## Your own profiles
Save, rename, overwrite, delete and share them as a code under **General**.
Texts such as commands and trusted players are not shared, so a stranger's code cannot slip in commands.

## Build
`./gradlew build` builds and tests all versions; the jars end up in `build/libs`.
Version differences are Stonecutter comments in `compat/` and `mixin/`. Texts are English in the code, German is in `assets/hugoutility/translations/de.json`.

Settings: `config/hugoutility.json`, prices: `config/hugoutility-prices.json`.
