<img src="branding/logo.png" width="120" align="right" alt="HugoUtility logo">

# HugoUtility

Client mod (Fabric) for HugoSMP. **Unofficial, not made by HugoSMP.**
It only works on HugoSMP.net and HugoPvP.net. Everywhere else, also in your own worlds, everything is off and the menu is locked; your settings are kept.
Supports 26.4.1, 26.4, 26.3, 26.2, 26.1.2 and 1.21.11. Requires Fabric API.

## Install
Download the jar for your Minecraft version from [Releases](https://github.com/Oelweb/HugoSMP-Utility/releases/latest) and put it into your `mods` folder together with the [Fabric API](https://modrinth.com/mod/fabric-api).

## Updates
When the game starts, the mod asks GitHub for a new version and downloads it into `.hugoutility` in the game folder. When you close the game, it replaces the old jar in `mods`, so there is only ever one.
Under **General** you can switch this to "Notify only" or "Off" and search for updates yourself.

**Early access:** while playing, **General → Update** can also install the update right away in the running game. Updates that change mixins, textures or the `shell` package still need a restart; the mod tells you so.

The old jar is deleted after every update. OneClient keeps every replaced jar in its list as a switched off mod, so there the jar in the mods folder stays as it is and the update is loaded from `.hugoutility` in the game folder. Only updates that need a restart still replace the jar.

## Language
The mod follows the game language: German if the game is German, English otherwise. You can choose the language yourself under **General → Language**.

## Modules
At first only Copy name, Quick Search, Market window, Price tooltip, AH highlight, Friends, Player notes and Shulker preview are on.
Turn on the rest in the menu, or with a profile under **General**. Clicking a module shows its settings. If you prefer the old look, choose **General → Design → Classic**; it applies to all windows.

## Keys (can be changed on the page of each module)
| Key | Function |
| --- | --- |
| Right Shift | Menu, also available through the button in the pause menu (change it under General or in the controls of the game) |
| CTRL + C | Copy the name of a block or item; in inventories with Shift the whole description |
| CTRL + F / CTRL + G | Search the block or item in the AH / at the orders |
| K | Market window |
| H | Sell helper for the item in your hand (turn on first) |
| R | Command wheel (turn on first); its page lets you choose for each command whether it is sent right away or opens the chat. A click on the logo in the middle switches to the emotes: **Sit**, end it by sneaking, jumping or walking. If the server has a `/sit` command it is used, otherwise only you see it |
| J | Player lookup (turn on first): look at a player, `/stats <name>` is sent right away |
| Hold X | Zoom (turn on first) |
| B | Build helper (turn on first, or open **Build** in the menu once) |
| Page Up / Page Down | One layer up or down while building |
| V | Take the block of the ghost you look at into your hand, if it is in the hotbar |
| N | While building: accept the block you look at (press twice): a red one replaces the one from the file everywhere, a purple or orange one is right at this place although the file says otherwise |

## Friends
**Friends** in the menu: send requests, accept them and see who is online. Both of you need the mod.
In the tab list and above the head, ★ marks your friends and our logo marks everyone who is online with HugoUtility. Friends count as trusted for the Pay & TPA guard. Nobody is your friend until they have accepted; there is no local "friend" tag.

Click a friend to write messages, wave, pin them or fill in your coordinates. You can set a status text and be "Do not disturb" or "Invisible". **Friends online** in the HUD category shows who is there.

For this the mod connects to `hugoutility.oel.best` while you are in a world. That server stores your player name, your UUID, your friend list and when you were last online (not while you are invisible). Messages are stored there until they are delivered, at most 7 days, and are not end-to-end encrypted. Other players with the mod can see your name while you are online.
The mod asks before it connects for the first time. **Friends → ⚙ → Delete my data** removes everything about you from the server.
Mojang confirms that the account is yours; your access token goes only to Mojang. Turn the **Friends** module off and there is no connection and nobody sees you there. The server code is in [`server/`](server). Details: [privacy policy](PRIVACY.md).

You can still write private tags and notes about any player under **Chat → Player notes**.

## Live search
**Live** in the menu searches `/ah` or `/order` once when you press Enter and shows the page as a clear list: best price first, compared with the usual price. Click an offer to see its enchantments and what is still missing, then **Show in the AH** marks it in the original window, where you can buy it. **Best enchanted** hides everything without good enchantments and puts the most complete items first: a ★ means that everything possible is at the highest level. It sorts the page that is open. The line below the list remembers the best price of all pages you opened in this search and which page it was on. With the full name of an item (Bow) similar ones (Crossbow) are hidden. **Go to the offer** leads to an offer on another page: one click searches for exactly this variant, further clicks sort by price and turn the page, and the original window opens with the offer marked once it is there. If somebody bought it in the meantime, the mod says so. You can also search for enchantments: `windburst 3` finds the book, `mace wind burst 3` the item. **Search** and the page buttons each do exactly what one click or command of yours would do; nothing repeats by itself.
The item page of the market window also has a button that opens the official price page on hugosmp.net in your browser. The mod does not read that website.

## Price filter and alerts
**Shared prices:** on HugoSMP, whenever somebody with the mod looks through `/ah` or `/order`, everyone else who shares gets those prices too, and alerts ring for them. The mod asks before it connects; you can change it under **Market window → Share prices with other players**. It only passes on pages somebody opened; the mod never opens one by itself.
**Search bot:** when you look up an item live or click **Refresh** on its page in the market window, our own bot account goes through the pages for you, cheapest first, until nothing better can follow, the live search lists what it finds (» means: on another page), and everyone who shares gets the prices. The HugoSMP team allowed this bot for this project. The button only shows while the bot is online.
 Heads, spawners and filled shulkers are not shared.

The market window starts with a plain list. Click an item for its own page with the prices, the chart and the buttons for alerts, the shopping list and the search. **Back** or Escape leads one step back.

Click **Filter** next to the search, choose **max**, **min** or **about** and enter a unit price, e.g. `1.5k`.
For an alert, click an item, then **Set alert**, and choose when you want the ping: **in the AH** (at any price), **cheaper**, **pricier** or **around** a price. The buttons next to the price fill in the current price or 10 / 20 % better.
For tools, armor and enchanted books, the **Enchantments** step opens a list with all levels. **At least** also accepts higher levels and extra enchantments, **roughly** also one level lower (and one missing if you picked three or more), **exactly** only what you picked.
**Joke offers** decides for each alert whether offers far above the usual price (more than 5 times) ping too or are ignored. Items the mod has no price to compare with always ping.
The **Alerts** tab lists all of them: green ones fit right now and are at the top. Click one to change it, **x** deletes it.
Items nobody is selling right now can be found through the search in the **Alerts** and **List** tabs. How exact "about" is can be set in the market window settings.
All matches on a page become one ping with the best price. Every alert also writes a chat line. Open the chat and click it to search for the item (can be turned off).
The mod only knows prices you have seen yourself in `/ah` or `/order`, and it only reports while you browse there.

## Ender chest value
The title row of your ender chest shows what everything in it is worth, shulkers with contents included. A **+** means that some items have no known price yet. Click the value to check the current prices: every click on **Next** searches one item in the AH, and the total updates as you go. Single joke offers far above the other prices do not count. Filled shulkers in the AH are judged by what is inside, never by the price of other shulkers.
Which prices count is set in the **Inventory value** module: AH (median or lowest price), `/order` and `/sell`, each with its own switch. The best of them counts; the module itself can stay off. The `/sell` prices are those of `/worth`, without your multiplier.

## Build helper
**Build** in the menu shows schematics as ghosts in the world. You place every block yourself; the mod never places or breaks anything.

1. **Files:** drag `.litematic`, `.schem`, `.schematic` or `.nbt` files onto the window, or put them into the `schematics` folder (the same one Litematica uses). Folders are fine. You see a picture, the size and what it costs; click the list to see all of it.
2. **Build this:** the ghost follows your crosshair. Left click or Enter puts it down (or **Put it here** in the window), right click cancels, the mouse wheel moves it up and down, **R** turns, **M** mirrors.
3. **Build:** every missing block is a ghost with an outline. Look at everything at once, or at one layer that goes to the next one when it is done. Building together, you also see the layers your friends work on. Green outlines can be placed right now, dark ones need a neighbor first. With a block in your hand only its places stand out, arrows show which way a block has to face, and the HUD says whether it would fit before you click. Red blocks are wrong, orange ones have to be turned, purple ones are in the way. The HUD shows progress, the way to the nearest mistake, the block you look at and what is missing.
4. **Materials:** what you need for the layer or the whole build, as blocks or raw materials, minus what you carry and what lies in chests next to the build (once you have opened them). You also see what the rest costs in the AH. Click one to see how to craft or find it, what it costs, and search it in the AH or at the orders, or add it to the shopping list. **Use another block** swaps it for a similar or cheaper one in the whole build; nothing else than what you choose there counts as right.
   Animals, minecarts and the contents of hoppers are listed as well. Many files are saved without animals, so the mod also reads the signs ("foxes go on carpet") and knows what common farms need; those entries say where they come from.
5. **Take a break** whenever you like. The build stays in **My builds**, with place, progress and time, so you can go on exactly where you stopped, and comes back by itself after a restart. The file is read again every time, and also when you replace it while building.

**Save own build** under Files: mark two corners in the world and give it a name. You get a `.schem` file with blocks, animals and signs that you can build again or share.

**Together:** click a friend in the window or the ⛏ on their card to build together. They get the schematic and see where it stands. Everyone sees who works on which layer, what others carry, and who gets which material. Only the owner can move it.

Whether a server allows schematic mods is up to its rules, so ask the team if you are not sure.

## Shopping list
**List** tab in the market window: search for an item, enter an amount and a maximum price. Items in your inventory and in shulkers inside it count.

## Your own profiles
Save, rename, overwrite, delete and share them as a code under **General**.
Texts such as commands and trusted players are not shared, so a stranger's code cannot slip in commands.

## Build
`./gradlew build` builds and tests all versions; the jars end up in `build/libs`.
Version differences are Stonecutter comments in `compat/`, `mixin/` and `shell/`.
Only `compat`, `core`, `feature`, `gui`, `logic` and the translations can be replaced in the running game. The rest reaches them only through `Shell.hooks` (a test checks this), and global events are registered only in `HugoUtility`. Texts are English in the code, German is in `assets/hugoutility/translations/de.json`.

Settings: `config/hugoutility.json`, conversations: `config/hugoutility-friends.json`, prices: `config/hugoutility-prices.json`, builds: `config/hugoutility-builds.json`.
