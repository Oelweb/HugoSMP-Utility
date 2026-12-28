// Reads prices from item descriptions. Same rules as LoreParser and Money in the mod; keep both in step.
const NUMBER = "\\d(?:[\\d.,' ]*\\d)?"
const SUFFIX = '(?:mio|mrd|tsd|[kmbt])(?!\\p{L})'
const AMOUNT = new RegExp(`\\$\\s*(${NUMBER})\\s*(${SUFFIX})?|(${NUMBER})\\s*(${SUFFIX})?\\s*\\$`, 'iu')
const PLAIN = new RegExp(`(${NUMBER})\\s*(${SUFFIX})?`, 'iu')
const UNIT = /stückpreis|einzelpreis|pro (stück|item|stk)|je (stück|item|stk)|\/ ?(stück|item|stk)|\beach\b|per (item|piece|unit)|unit price|\bp\/s\b/
const PRICE = /preis|price|kosten|\bcost|sofortkauf/
const IGNORE = /\bwert\b|worth|verkaufswert|gebühr|steuer|\btax\b|\bfee\b|kontostand|guthaben|balance|netto|durchschnitt|average|median|ausgegeben|verdient|\bspent\b|\bearned\b/
const TOTAL = /gesamt|total|insgesamt|auszahl|ausgezahlt|bezahlt|\bpaid|einzahlung|budget/
const PROGRESS = /(\d[\d.,]*\s*[kmb]?)\s*\/\s*(\d[\d.,]*\s*[kmb]?)(?!\p{L})/u
const AMOUNT_LABEL = /menge|anzahl|amount|quantity|gesucht|benötigt|verbleib|remaining|offen/
const NEXT = /\bn(ä|ae)chste|\bnext\b|\bweiter\b|seite vor\b/
const SMALL_CAPS = 'ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ'
const FACTORS = { k: 1e3, tsd: 1e3, m: 1e6, mio: 1e6, b: 1e9, mrd: 1e9, t: 1e12 }

function clean (raw) {
  return raw.replace(/§./gs, '').replace(/[\u00a0\u202f]/g, ' ')
    .replace(/./gu, c => SMALL_CAPS.includes(c) ? String.fromCharCode(97 + SMALL_CAPS.indexOf(c)) : c).trim()
}

function value (number, suffix) {
  let s = number.replace(/[ ']/g, '')
  const dot = s.lastIndexOf('.'); const comma = s.lastIndexOf(','); const last = Math.max(dot, comma)
  if (last >= 0) {
    const both = dot >= 0 && comma >= 0
    const thousands = s.indexOf(s[last]) !== last || (!both && !suffix && s.length - last - 1 === 3)
    s = s.slice(0, last).replace(/[.,]/g, '') + (thousands ? '' : '.') + s.slice(last + 1)
  }
  return Number(s) * (suffix ? FACTORS[suffix.toLowerCase()] : 1)
}

function find (line) {
  const m = AMOUNT.exec(line)
  return m ? value(m[1] ?? m[3], m[1] ? m[2] : m[4]) : null
}

function loose (text) {
  const m = PLAIN.exec(text)
  return find(text) ?? (m ? value(m[1], m[2]) : null)
}

function afterLabel (line) {
  const colon = Math.max(line.indexOf(':'), line.indexOf('»'))
  return find(line) ?? (colon >= 0 ? loose(line.slice(colon + 1)) : null)
}

/** Price of the whole listing, or null. */
function listing (lore, count) {
  let unit = 0; let labelled = 0; let any = 0
  for (const raw of lore) {
    const line = clean(raw).toLowerCase()
    if (IGNORE.test(line)) continue
    const isUnit = UNIT.test(line); const isPrice = PRICE.test(line)
    const v = isUnit || isPrice ? afterLabel(line) : find(line)
    if (!(v > 0)) continue
    if (isUnit) unit = v
    else if (isPrice) labelled ||= v
    else any ||= v
  }
  return labelled || any || unit * Math.max(1, count) || null
}

/** Unit price and open amount (-1 if unknown), or null. */
function order (lore) {
  let unit = 0; let labelled = 0; let any = 0; let remaining = -1
  for (const raw of lore) {
    const line = clean(raw).toLowerCase()
    const isUnit = UNIT.test(line)
    if (!line.includes('$')) {
      const p = PROGRESS.exec(line)
      if (p) remaining = Math.max(0, Math.round(loose(p[2]) - loose(p[1])))
      else if (remaining < 0 && !isUnit && AMOUNT_LABEL.test(line)) remaining = Math.round(afterLabel(line) ?? -1)
    }
    if (IGNORE.test(line) || (TOTAL.test(line) && !isUnit)) continue
    const isPrice = PRICE.test(line)
    const v = isUnit || isPrice ? afterLabel(line) : find(line)
    if (!(v > 0)) continue
    if (isUnit) unit ||= v
    else if (isPrice) labelled ||= v
    else any ||= v
  }
  const price = unit || labelled || any
  return price ? { price, remaining } : null
}

const nextPage = name => NEXT.test(clean(name).toLowerCase())

module.exports = { clean, find, listing, order, nextPage }
