# Search bot

Looks up an item in `/ah` or `/order` when a player asks for it in the mod, sorts by the best price, goes through the pages until nothing better can follow (at most 20) and hands the prices to the server in `../server`.

**Only run this with permission of the server you connect to.** Bots are normally forbidden on HugoSMP; its team allowed this one for this project only. It does not hide what it is, keeps a fixed pace, only ever clicks the sort and "next page" buttons, and stays away once it is banned. It waits in the AFK area (`/afk`).

- `BOT_KEY`: the same secret as in the environment of the server
- `ACCOUNT`: any label for the saved login. On the first start the log shows a Microsoft link to sign in; the password never reaches the bot.
- `OWNER`: optional Minecraft name. The bot accepts teleport requests from this player and nobody else
- `CHAT=1` prints the chat, to find out why it does not get in

`npm ci --ignore-scripts && npm start`, tests with `npm test`.
