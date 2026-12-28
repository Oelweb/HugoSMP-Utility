// Looks up prices in /ah and /order when a player with the mod asks for them. Runs with the permission of the
// HugoSMP team for this project only. It does not hide what it is: fixed pace, no fake movement, and it stays away when banned.
const mineflayer = require('mineflayer')
const { listing, order, nextPage } = require('./prices')

const env = process.env
const SERVER = env.SERVER || 'https://hugoutility.oel.best'
const COMMAND_PAUSE = 1000; const PAGE_PAUSE = 500 // Not faster than the mod allows its players.
const MAX_PAGES = 20; const ENOUGH = 30; const ENOUGH_GEAR = 90; const SAME_PAGES = 5; const SAME = 2000; const ANSWER = 8000; const LOADING = 4000

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
const log = (...text) => console.log(new Date().toISOString().slice(0, 19), ...text)

/** Resolves on the first of these events, or with null after the time is up. */
function event (emitters, ms) {
  return new Promise(resolve => {
    const off = []
    const done = v => { clearTimeout(timer); off.forEach(f => f()); resolve(v) }
    const timer = setTimeout(done, ms, null)
    for (const [emitter, name] of emitters) {
      const f = v => done(v ?? true)
      emitter.once(name, f)
      off.push(() => emitter.removeListener(name, f))
    }
  })
}

const UNKNOWN = ['player_head', 'spawner', 'potion', 'splash_potion', 'lingering_potion', 'tipped_arrow']

class Reader {
  constructor (bot) {
    this.bot = bot
    this.enchantments = []
    // The server decides the numbers of the enchantments when joining.
    bot._client.on('registry_data', p => {
      if (p.id === 'minecraft:enchantment') this.enchantments = p.entries.map(e => e.key.replace(/^minecraft:/, ''))
    })
  }

  text (nbt) {
    this.Chat ??= require('prismarine-chat')(this.bot.registry)
    return nbt ? this.Chat.fromNotch(nbt).toString() : ''
  }

  name (item) {
    return this.text(item.customName)
  }

  lore (item) {
    return (item.customLore ?? []).map(l => this.text(l))
  }

  /** Same form as ItemPrices.key in the mod; null for what is not shared. */
  key (item) {
    // Potions are only known by a number here, so they are left to the players.
    if (UNKNOWN.includes(item.name) || item.componentMap?.has('potion_contents') || item.componentMap?.get('container')?.data?.contents?.some(i => i?.itemCount > 0)) return null
    let key = 'minecraft:' + item.name
    const all = ['enchantments', 'stored_enchantments'].flatMap(c => item.componentMap?.get(c)?.data?.enchantments ?? [])
    const names = all.map(e => [this.enchantments[e.id], e.level])
    if (names.some(n => !n[0])) return null
    if (names.length) key += '|' + names.map(n => n.join(' ')).sort().map(n => n.replace(' ', '=')).join(',')
    return key
  }

  /** @param twins counts equal listings over all pages of one search */
  page (window, isOrder, twins) {
    const out = []
    for (const item of window.slots.slice(0, window.inventoryStart)) {
      if (!item) continue
      const lore = this.lore(item)
      const price = isOrder ? order(lore) : listing(lore, item.count)
      const key = price && this.key(item)
      if (!key) continue
      if (isOrder) {
        out.push([true, key, price.remaining, price.price, 0])
        continue
      }
      const id = [key, item.count, price].join()
      const twin = twins.get(id) ?? 0
      twins.set(id, twin + 1)
      if (twin < 10) out.push([false, key, item.count, price, twin])
    }
    return out
  }

  /** What the offers say, to notice when a page is complete; empty while there are none. */
  look (window, isOrder) {
    return window.slots.slice(0, window.inventoryStart).map(item => {
      const lore = item ? this.lore(item) : []
      return (isOrder ? order(lore) : listing(lore, 1)) ? [item.name, item.count, this.name(item), ...lore.filter(l => !/läuft ab/i.test(l))].join('\n') : ''
    }).join('')
  }

  /** The sort button and whether it already shows the best price first; null when there is no such choice. */
  sorting (window, isOrder) {
    const wanted = isOrder ? /geld pro item/i : /niedrigster preis/i
    for (const item of window.slots.slice(window.inventoryStart - 9, window.inventoryStart)) {
      const lore = item && this.name(item).trim() === 'Filter' ? this.lore(item) : []
      const line = lore.find(l => wanted.test(l))
      if (line) return { slot: item.slot, done: line.trim().startsWith('>') }
    }
    return null
  }

  /** The page button: in the last row, named "next page" and without a price. This and the sort button are all the bot clicks. */
  next (window) {
    for (let i = Math.max(0, window.inventoryStart - 9); i < window.inventoryStart; i++) {
      const item = window.slots[i]
      if (!item || !nextPage(this.name(item))) continue
      const lore = this.lore(item)
      if (!listing(lore, 1) && !order(lore)) return i
    }
    return -1
  }

  /** The button for the next page is always there. A page has 36 places for offers, below them an empty row and the buttons. */
  last (window) {
    return window.inventoryStart === 54 && !window.slots[35]
  }
}

/** The best price comes first, so at some point the other pages cannot hold anything better. */
function enough (found, item, isOrder, registry) {
  const name = item.split('|')[0]; const mine = found.filter(f => f[1].split('|')[0] === name)
  const { stackSize: stack, maxDurability } = registry.itemsByName[name.replace('minecraft:', '')]
  // Tools and armor differ by their enchantments, so there the cheapest ones do not say everything.
  if (mine.length < (!isOrder && maxDurability && !item.includes('|') ? ENOUGH_GEAR : ENOUGH)) return false
  if (isOrder) return true
  // Sorted by the price of the whole listing: a full stack further back may still be cheaper per item.
  return Math.max(...found.map(f => f[3])) / stack >= Math.min(...mine.map(f => f[3] / f[2]))
}

/** The offers fill in one by one after the window opens or the page turns. Returns null when nothing appears. */
async function settle (bot, reader, isOrder, before) {
  let last = ''; let since = 0; const start = Date.now()
  for (const end = Date.now() + LOADING; Date.now() < end && bot.currentWindow; await sleep(50)) {
    const now = reader.look(bot.currentWindow, isOrder)
    if (now !== last) { last = now; since = Date.now() }
    if (now && now !== before && Date.now() - since >= 250) return now
    if (now && now === before && Date.now() - start >= SAME && !reader.last(bot.currentWindow)) return now
  }
  return null
}

/** "minecraft:mace|wind_burst=3" → "Mace wind burst 3"; the search finds enchantments by the words of their ID. Null for anything unknown. */
function term (bot, wanted) {
  const [item, enchantments] = wanted.split('|')
  const name = bot.registry.itemsByName[item.replace('minecraft:', '')]?.displayName
  const parts = enchantments ? enchantments.split(',').map(e => e.split('=')) : []
  if (!name || parts.some(([id]) => !/^[a-z_]+$/.test(id))) return null
  return [name, ...parts.map(([id, level]) => id.replaceAll('_', ' ') + (level > 0 ? ' ' + level : ''))].join(' ')
}

async function search (bot, reader, { order: isOrder, item }, report) {
  const command = term(bot, item)
  if (!command || UNKNOWN.includes(item.replace('minecraft:', ''))) return 0
  const opened = event([[bot, 'windowOpen'], [bot, 'end']], ANSWER)
  bot.chat(`/${isOrder ? 'order' : 'ah'} ${command}`)
  await opened
  const twins = new Map(); let pages = 0; let sorted = false; let same = 0; const all = []
  let shown = bot.currentWindow && await settle(bot, reader, isOrder, '')
  // Best price first, so that it is not missed when there are more pages than the bot reads.
  for (let clicks = 0; shown && bot.currentWindow && clicks < 5; clicks++) {
    const sort = reader.sorting(bot.currentWindow, isOrder)
    sorted = !!sort?.done
    if (!sort || sorted) break
    await sleep(PAGE_PAUSE)
    if (!bot.currentWindow) break
    bot.clickWindow(sort.slot, 0, 0).catch(() => {})
    shown = await settle(bot, reader, isOrder, shown) ?? shown // A single offer looks the same in every order.
  }
  for (let before = shown; shown && bot.currentWindow && pages < MAX_PAGES; before = shown) {
    if (pages) shown = await settle(bot, reader, isOrder, before)
    if (!shown) break
    pages++
    // Somebody may sell so many equal things that two pages look the same. On a full last page the button does nothing.
    if (shown !== before || pages === 1) same = 0
    else if (++same > SAME_PAGES) break
    const found = same ? [] : reader.page(bot.currentWindow, isOrder, twins)
    all.push(...found)
    if (found.length) await report(found)
    if (sorted && enough(all, item, isOrder, bot.registry)) break
    if (bot.currentWindow && reader.last(bot.currentWindow)) {
      await sleep(PAGE_PAUSE) // Maybe the last offers are only late.
      if (!bot.currentWindow || reader.last(bot.currentWindow)) break
    }
    const next = bot.currentWindow ? reader.next(bot.currentWindow) : -1
    if (next < 0 || pages === MAX_PAGES) break
    await sleep(PAGE_PAUSE)
    if (!bot.currentWindow) break
    bot.clickWindow(next, 0, 0).catch(() => {}) // The new page is the answer, not the confirmation.
  }
  if (bot.currentWindow) bot.closeWindow(bot.currentWindow)
  return pages
}

/** Lets only the owner teleport to the bot. The name in the command keeps faked chat lines from letting in anybody else. */
function welcome (bot, owner) {
  let last = 0
  const accept = new RegExp(`/tpaccept ${owner} tpa\\w*`, 'i') // The request itself says how to accept it.
  bot.on('messagestr', m => {
    const command = accept.exec(m)?.[0]
    if (!command) {
      if (Date.now() - last < 5000 && m.trim() && !/\w: /.test(m)) log('after the request:', m.trim().slice(0, 200))
      return
    }
    if (/\w: /.test(m) || Date.now() - last < 5000) return
    last = Date.now()
    log(command)
    setTimeout(() => { if (!bot.ended) bot.chat(command) }, COMMAND_PAUSE)
  })
}

async function ask (seen, busy = false) {
  const r = await fetch(SERVER + '/bot', {
    method: 'POST', headers: { Authorization: 'Bearer ' + env.BOT_KEY, 'User-Agent': 'HugoUtility-Bot' }, body: JSON.stringify({ seen, busy }), signal: AbortSignal.timeout(10000)
  })
  if (!r.ok) throw new Error('server answered ' + r.status)
  return (await r.json()).wanted
}

async function work (bot, reader) {
  while (!bot.ended) {
    try {
      const wanted = await ask([])
      for (const w of wanted) {
        const pages = await search(bot, reader, w, async found => {
          for (let i = 0; i < found.length; i += 100) await ask(found.slice(i, i + 100), true)
        })
        log(w.order ? '/order' : '/ah', w.item, pages + ' pages')
        await sleep(COMMAND_PAUSE)
      }
      if (!wanted.length) await sleep(1000)
    } catch (e) {
      log(e.message)
      await sleep(10000)
    }
  }
}

function connect (options) {
  const bot = mineflayer.createBot({ version: '1.21.11', viewDistance: 'tiny', hideErrors: true, ...options })
  const reader = new Reader(bot)
  bot.on('end', () => { bot.ended = true })
  bot.on('error', e => log('error', e.message))
  bot.on('resourcePack', () => bot.acceptResourcePack())
  return { bot, reader }
}

async function main () {
  if (!env.BOT_KEY) throw new Error('BOT_KEY is missing')
  for (let wait = 60; ; wait = Math.min(wait * 2, 1800)) {
    const { bot, reader } = connect({
      host: env.HOST || 'hugosmp.net', username: env.ACCOUNT || 'bot', auth: 'microsoft', profilesFolder: env.LOGIN || './login',
      onMsaCode: c => log(`Sign in: ${c.verification_uri}?otc=${c.user_code}`)
    })
    let reason = ''
    bot.on('kicked', r => { reason = typeof r === 'string' ? r : JSON.stringify(r) })
    bot.on('messagestr', m => env.CHAT && log('chat', m))
    if (/^\w{3,16}$/.test(env.OWNER || '')) welcome(bot, env.OWNER)
    bot.once('spawn', async () => {
      log('joined as', bot.username)
      wait = 60
      await sleep(5000)
      if (bot.ended) return
      bot.chat('/afk') // The area where the server wants players who only stand around.
      await sleep(5000)
      work(bot, reader)
    })
    await new Promise(resolve => {
      bot.once('end', resolve)
      bot.on('error', () => { if (!bot.entity) resolve() }) // A failed sign-in never gets as far as an end.
    })
    bot.ended = true
    log('disconnected', reason)
    if (/\bban|gebannt|gesperrt/i.test(reason)) {
      log('Banned: staying away until somebody looks at it.')
      return setInterval(() => {}, 1e9) // Exiting would make Docker start it again.
    }
    await sleep(wait * 1000)
  }
}

module.exports = { Reader, connect, enough, search, term, welcome }
if (require.main === module) main().catch(e => { console.error(e.message); process.exit(1) })
