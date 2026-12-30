# Privacy policy

Last updated: December 30, 2026

This policy covers the HugoUtility mod and its server at `hugoutility.oel.best`. HugoUtility is a free community project. It is not run by HugoSMP, Mojang or Microsoft.

## Who is responsible
[Oelweb](https://github.com/Oelweb), who maintains this project and runs the friends server.

Contact: [open an issue](https://github.com/Oelweb/HugoSMP-Utility/issues). Issues are public, so please do not post private information there. Just write that you have a privacy request.

## In short
- Only two things connect to our server: the **Friends** module (with building together from version 1.28.0 on) and **sharing prices** (from version 1.21.0 on). The mod asks separately before each of them connects for the first time. Turn both off and the mod no longer connects to that server.
- No ads, no analytics, no tracking, no selling of data.
- Your Minecraft access token is never sent to us.

## What the server processes for Friends

| Data | Why | How long |
| --- | --- | --- |
| Player name and UUID | To recognize you and show you to friends and other mod users | Until you delete it |
| Hash of your login token | To keep you signed in | Replaced at every new login, otherwise until deletion |
| Friends, open requests and when a friendship began | The friend list | Until one of you removes the other, or until deletion |
| When you were last online | Shown to your friends; not updated while you are invisible | Until deletion |
| Messages and waves, including coordinates you choose to send | To deliver them | Until delivered; undelivered ones about 7 days |
| Online state and status text | Shown to your friends | In memory only, gone shortly after you go offline |
| IP address | To answer your request and to limit abuse | In memory only in our program, for a short time |

The web server in front of our program keeps technical logs with IP address, time and requested address. They are used only for operation and security. Access logs are deleted after about 5 weeks, error logs after about 11 weeks.

Messages are encrypted on their way to the server, but not end-to-end. The operator could technically read messages that are still waiting for delivery.

**Who can see it:** other players using the Friends module can see your name and UUID and that you are online, unless you are invisible. Only accepted friends see your status text and when you were last online. People you send a request to see your name.

## What the server processes for building together
Only when you invite a friend to a build, or accept such an invitation. Building alone sends nothing.

| Data | Why | How long |
| --- | --- | --- |
| The schematic (blocks, animals, hopper contents and the texts on its signs), its name, the server address, the dimension and the coordinates of the build | So that your friends see the same build in the same place | Until you stop sharing or delete the build, or 60 days after somebody last had it open |
| Who is invited and who takes part | To let only these friends in | Until they leave, you remove them or the build ends |
| The layer you work on, how much of the needed materials you carry, and what you said you will get | Shown to the others in the build | In memory only, at most 24 hours |

**Who can see it:** only the friends you invite. Everyone in a build sees the names of the others in it, even if they are not friends with each other. When a friendship ends, both lose access to each other's builds. Files your friends have already received stay on their computers.

## What the server processes for shared prices
If you agree, the mod sends the prices on the pages of `/ah` and `/order` that you open on HugoSMP, and receives those other players saw.

| Data | Why | How long |
| --- | --- | --- |
| Item, enchantments or potion type, amount, price and time | To show current prices to everyone who shares | In memory only, at most 12 hours |
| Your UUID next to the prices you sent | To limit abuse and not to send you your own prices | In memory only, at most 12 hours |
| Player name, UUID and hash of your login token | To check that a real Minecraft account is behind it | Until you delete it |
| IP address | As above | As above |

From version 1.22.0 on, looking an item up live or clicking **Refresh** also sends the ID of that item (for example `minecraft:elytra`), with the enchantments you searched for. Our own bot account on HugoSMP then looks it up in `/ah` or `/order` and shares the prices with everyone who shares. The bot does not learn who asked. The request is kept in memory only until the bot has answered it, the count of your requests for one minute.

Names of sellers and buyers are not sent, and other players do not see who saw a price. To stop, turn off **Market window → Share prices with other players**.

## Delete your data
**Delete it yourself:** open **Friends → ⚙ → Delete my data** in the mod (from version 1.18.0 on). This removes your name, UUID, friends, requests, waiting messages and shared builds from our server right away, removes the link between you and shared prices, and turns the Friends module and sharing off.

## What stays on your computer
Settings, your price history, alerts, the shopping list, your builds and your notes about players are saved only in your Minecraft folder. We do not receive them, apart from the prices and builds described above if you share them. Delete the `hugoutility` files in the `config` folder to remove them.

## Other services
- **Mojang / Microsoft:** when you sign in to our server, your game confirms to Mojang that the account is yours, and our server asks Mojang for the result. [Privacy statement](https://privacy.microsoft.com/privacystatement)
- **GitHub:** the mod looks for updates on GitHub and downloads them there. GitHub receives your IP address. [Privacy statement](https://docs.github.com/site-policy/privacy-policies/github-privacy-statement)

These companies may process data outside the EU, including in the USA, under their own privacy policies. Links you open from the mod, such as hugosmp.net, are also covered by the policies of those sites.

## Legal basis
- Friend list, requests, messages and shared builds: providing the function you use (Art. 6(1)(b) GDPR)
- Sharing prices: your consent (Art. 6(1)(a) GDPR), which you can withdraw at any time by turning it off
- Showing who uses the mod, protection against abuse, access logs and updates: our legitimate interest in a working and secure mod (Art. 6(1)(f) GDPR)

You do not have to provide any of this data. Without Friends and shared prices, everything else in the mod still works.

## Your rights
You can ask for access to your data, a copy of it, correction, deletion or restriction, and you can **object to processing based on legitimate interest**. Contact us as described above. We may ask you to show that the Minecraft account is yours.

You can also complain to a data protection authority, for example the one where you live.

There is no automated decision-making or profiling.

## Changes
If the mod starts to process other data, this page is updated. Earlier versions are in the [history of this file](https://github.com/Oelweb/HugoSMP-Utility/commits/main/PRIVACY.md).
