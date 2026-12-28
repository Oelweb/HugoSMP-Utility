const test = require('node:test')
const assert = require('node:assert')
const { clean, find, listing, order, nextPage } = require('./prices')

test('amounts', () => {
  for (const [s, v] of [['$1,5K', 1500], ['47.000 $', 47000], ['$1.79B', 1.79e9], ['$1.500K', 1500], ['$1.234.567', 1234567], ['$1.234,5', 1234.5], ['$12', 12]]) assert.equal(find(s), v, s)
  assert.equal(find('12 Items'), null)
  assert.equal(clean('§aᴘʀᴇɪꜱ'), 'preis')
})

test('listings and orders', () => {
  assert.equal(listing(['Insgesamt ausgegeben: $18,47M'], 1), null)
  assert.equal(listing(['Wert: $10', 'Preis: $6.400', 'Verkäufer: Steve', 'Noch 23h'], 64), 6400)
  assert.equal(listing(['Preis: $6.400', 'Stückpreis: $100'], 64), 6400)
  assert.equal(listing(['$100 pro Stück'], 64), 6400)
  assert.equal(listing(['Klicke zum Sortieren'], 1), null)
  assert.equal(listing(['Kontostand: $500'], 1), null)
  assert.deepEqual(order(['Preis pro Stück: $4,1K', 'Geliefert: 1.000/2.560', 'Gesamt: $8,78M']), { price: 4100, remaining: 1560 })
  assert.deepEqual(order(['Gesamt: $5.000', '$100 each', 'Menge: 50']), { price: 100, remaining: 50 })
  assert.equal(order(['Preis: $5']).remaining, -1)
})

test('page buttons', () => {
  for (const s of ['§aNächste Seite', 'Next Page »', 'Weiter']) assert.ok(nextPage(s), s)
  for (const s of ['Vorherige Seite', 'Zurück', 'Schließen', 'Diamant']) assert.ok(!nextPage(s), s)
})
