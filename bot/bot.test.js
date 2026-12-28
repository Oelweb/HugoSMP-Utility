const test = require('node:test')
const assert = require('node:assert')
const mc = require('minecraft-protocol')
const nbt = require('prismarine-nbt')
const registry = require('prismarine-registry')('1.21.11')
const { connect, enough, search, term, welcome } = require('./bot')

const text = s => nbt.comp({ text: nbt.string(s) })
const component = (type, data) => ({ type, data })
function stack (name, count, lore, title, enchantments) {
  const components = [component('lore', lore.map(text))]
  if (title) components.push(component('custom_name', text(title)))
  if (enchantments) components.push(component('enchantments', { enchantments }))
  return { itemCount: count, itemId: registry.itemsByName[name].id, addedComponentCount: components.length, removedComponentCount: 0, components, removeComponents: [] }
}
const NONE = { itemCount: 0 }

test('searches all pages and only clicks the sort and page buttons', { timeout: 30000 }, async t => {
  const pages = [
    [stack('elytra', 1, ['Preis: $790M'], null, [{ id: 1, level: 3 }, { id: 0, level: 1 }]), stack('elytra', 1, ['Preis: $1B']), stack('elytra', 1, ['Preis: $1B']), stack('player_head', 1, ['Preis: $5'])],
    // Two pages that look the same.
    ...Array(2).fill(Array(36).fill(stack('elytra', 1, ['Preis: $1.5B']))),
    // Somebody sells an item that is called like the button.
    [stack('elytra', 1, ['Preis: $2B']), stack('arrow', 1, ['Preis: $1'], 'Nächste Seite')],
    [stack('elytra', 1, ['Preis: $3B'])]
  ]
  const clicks = []; const commands = []
  const server = mc.createServer({ 'online-mode': false, version: '1.21.11', port: 0, host: '127.0.0.1' })
  t.after(() => server.close())
  server.on('playerJoin', client => {
    client.write('login', { ...registry.loginPacket, entityId: 1 })
    client.write('position', { teleportId: 1, x: 0, y: 64, z: 0, dx: 0, dy: 0, dz: 0, yaw: 0, pitch: 0, flags: {} })
    client.write('update_health', { health: 20, food: 20, foodSaturation: 5 })
    let page = 0; let sorted = false
    // Like HugoSMP: the window first shows only its buttons, the offers follow one by one, and the button stays on the last page.
    const fill = () => {
      const button = stack('paper', 1, [], '§aNächste Seite')
      const filter = stack('paper', 1, sorted ? ['Neueste Auktionen', '> Niedrigster Preis'] : ['> Neueste Auktionen', 'Niedrigster Preis'], 'Filter')
      client.write('window_items', { windowId: 1, stateId: 1, items: Array(90).fill(NONE).with(50, button).with(49, filter), carriedItem: NONE })
      const offers = sorted ? pages[page] : [stack('elytra', 1, ['Preis: $9B'])]
      offers.forEach((item, i) => setTimeout(() => client.write('set_slot', { windowId: 1, stateId: 1, slot: page === 3 ? [35, 48][i] : page === 0 && i === offers.length - 1 ? 35 : i, item }), 300 + 30 * i))
    }
    const show = () => {
      client.write('open_window', { windowId: 1, inventoryType: 5, windowTitle: text('ꐭ') })
      fill()
    }
    client.on('chat_command', p => { commands.push(p.command); show() })
    client.on('chat_command_signed', p => { commands.push(p.command); show() })
    client.on('window_click', p => { clicks.push(p.slot); if (p.slot === 49) { sorted = true; fill() } else if (page + 1 < pages.length) { page++; fill() } })
  })
  await new Promise(resolve => server.once('listening', resolve))
  const { bot, reader } = connect({ host: '127.0.0.1', port: server.socketServer.address().port, username: 'Bot', auth: 'offline' })
  t.after(() => bot.end())
  await new Promise((resolve, reject) => { bot.once('spawn', resolve); bot.once('error', reject); bot.once('kicked', reject) })
  reader.enchantments = ['mending', 'unbreaking']
  const found = []
  assert.equal(await search(bot, reader, { order: false, item: 'minecraft:elytra' }, async f => { found.push(...f) }), 5)
  assert.deepEqual(commands, ['ah Elytra'])
  assert.deepEqual(clicks, [49, 50, 50, 50, 50])
  assert.deepEqual(found, [
    [false, 'minecraft:elytra|mending=1,unbreaking=3', 1, 790e6, 0], [false, 'minecraft:elytra', 1, 1e9, 0], [false, 'minecraft:elytra', 1, 1e9, 1],
    ...Array.from({ length: 10 }, (_, twin) => [false, 'minecraft:elytra', 1, 1.5e9, twin]),
    [false, 'minecraft:elytra', 1, 2e9, 0], [false, 'minecraft:arrow', 1, 1, 0], [false, 'minecraft:elytra', 1, 3e9, 0]])
  assert.equal(bot.currentWindow, null)
})

test('accepts teleport requests of the owner only', { timeout: 5000 }, async () => {
  const bot = new (require('node:events'))(); const sent = []
  bot.chat = c => sent.push(c)
  welcome(bot, 'Owner_1')
  const request = who => `[HugoSMP] ${who} hat dir eine Teleportations-Anfrage gesendet!\nAnnehmen - /tpaccept ${who} tpa\nAblehnen - /tpdeny ${who} tpa`
  for (const m of [request('Other'), request('xOwner_1'), request('Owner_12'), '[ABC] Other: /tpaccept Owner_1 tpa', 'Owner_1 ist jetzt online']) bot.emit('messagestr', m)
  await new Promise(resolve => setTimeout(resolve, 1100))
  assert.deepEqual(sent, [])
  bot.emit('messagestr', request('Owner_1'))
  bot.emit('messagestr', request('Owner_1'))
  await new Promise(resolve => setTimeout(resolve, 1100))
  assert.deepEqual(sent, ['/tpaccept Owner_1 tpa'])
})

test('stops when nothing better can follow', () => {
  const offers = (n, count, price) => Array(n).fill([false, 'minecraft:chest', count, price, 0])
  assert.equal(enough(offers(29, 64, 75000), 'minecraft:chest', false, registry), false)
  assert.equal(enough(offers(36, 1, 7449), 'minecraft:chest', false, registry), false, 'whole stacks follow later')
  assert.equal(enough([...offers(36, 1, 7449), ...offers(20, 64, 75000)], 'minecraft:chest', false, registry), true)
  assert.equal(enough(offers(36, 1, 7449), 'minecraft:ender_chest', false, registry), false, 'only other items')
  assert.equal(enough(Array(36).fill([false, 'minecraft:elytra', 1, 1e6, 0]), 'minecraft:elytra', false, registry), false, 'better enchanted ones follow later')
  assert.equal(enough(Array(36).fill([true, 'minecraft:elytra', 5, 1e6, 0]), 'minecraft:elytra', true, registry), true)
})

test('search words', () => {
  const bot = { registry }
  assert.equal(term(bot, 'minecraft:mace|density=5,wind_burst=3'), 'Mace density 5 wind burst 3')
  assert.equal(term(bot, 'minecraft:enchanted_book|vanishing_curse=0'), 'Enchanted Book vanishing curse')
  assert.equal(term(bot, 'minecraft:nothing'), null)
  assert.equal(term(bot, 'minecraft:mace|a b=1'), null)
})
