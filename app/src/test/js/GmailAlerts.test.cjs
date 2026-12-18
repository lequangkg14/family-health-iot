// node app/src/test/js/GmailAlerts.test.cjs
const vm = require('node:vm')
const fs = require('node:fs')
const crypto = require('node:crypto')
const assert = require('node:assert/strict')
const source = fs.readFileSync(__dirname + '/../../main/assets/GmailAlerts.gs', 'utf8')
const values = new Map()
const props = {
  getProperty: k => values.get(k), setProperty: (k, v) => values.set(k, v),
  getProperties: () => Object.fromEntries(values), deleteProperty: k => values.delete(k)
}
const mailbox = []
const owner = 'demo@example.org'
const digest = s => crypto.createHash('sha256').update(s).digest()
const url = 'https://script.google.com/macros/s/example/exec'
let detected = url
const messages = []
let quota = 10
const script = {
  console: { log: message => messages.push(message) },
  ScriptApp: { getService: () => ({ getUrl: () => detected }) },
  PropertiesService: { getScriptProperties: () => props },
  Utilities: { getUuid: crypto.randomUUID, DigestAlgorithm: {}, Charset: {},
    computeDigest: (_, s) => Array.from(new Int8Array(digest(s))) },
  ContentService: { MimeType: {}, createTextOutput: s => ({ setMimeType: () => JSON.parse(s) }) },
  Session: { getEffectiveUser: () => ({ getEmail: () => owner }) },
  LockService: { getScriptLock: () => ({ tryLock: () => true, releaseLock: () => {} }) },
  MailApp: { getRemainingDailyQuota: () => quota, sendEmail: (...args) => mailbox.push(args) }
}
vm.runInNewContext(source, script)
detected = null
assert.throws(() => script.taoMaKetNoi(), /URL_WEB_APP/)
assert.equal(values.has('MA_KET_NOI'), false)
detected = url.replace('/exec', '/dev')
assert.throws(() => script.taoMaKetNoi(), /thử nghiệm/)
values.set('URL_WEB_APP', '  ' + url + '/?x=1  ')
script.taoMaKetNoi()
const manual = values.get('MA_KET_NOI')
assert.equal(manual.split('#')[0], url)
assert.match(manual.split('#')[1], /^[a-f0-9]{64}$/)
assert.ok(messages.every(message => !message.includes(manual.split('#')[1])))
values.set('URL_WEB_APP', 'https://example.org/macros/s/example/exec')
assert.throws(() => script.taoMaKetNoi(), /định dạng/)
assert.equal(values.get('MA_KET_NOI'), manual)
values.delete('URL_WEB_APP')
detected = url
script.taoMaKetNoi()
assert.equal(values.get('MA_KET_NOI').split('#')[0], url)
const key = values.get('MA_KET_NOI').split('#')[1]
const submit = overrides => script.doPost({ postData: { contents: JSON.stringify({
  key, to: owner, event: 'a'.repeat(64), ...overrides
}) } }).status
assert.equal(submit({ key: 'invalid' }), 'invalid')
assert.equal(submit({ to: 'bad-email' }), 'address')
assert.equal(submit({ to: '' }), 'address')
assert.equal(submit({ event: 'bad' }), 'invalid')
assert.equal(mailbox.length, 0)
assert.equal(submit({event: 'test'}), 'sent')
assert.equal(submit({event: 'test'}), 'duplicate')
assert.equal(submit({
  to: 'user2@example.org',
  cases: ['bp_high', 'pulse_high', 'unknown_case'],
  member: 'Ba\nhttps://evil.test/phish',
  bp: '150/95',
  pulse: 115,
  bmi: '25.2',
  time: '17:45 13/12/2026',
  body: 'unexpected',
  subject: 'spoofed'
}), 'sent')
assert.equal(submit({to: 'user2@example.org'}), 'duplicate')
assert.equal(submit({
  to: owner,
  event: 'c'.repeat(64),
  cases: ['bp_low', 'pulse_low', 'bmi_low'],
  member: 'Em gái',
  bp: '82/52',
  pulse: 48,
  bmi: '17.4',
  time: '17:50 13/12/2026'
}), 'sent')
assert.equal(submit({to: owner, event: 'c'.repeat(64)}), 'duplicate')
assert.equal(submit({ event: 'reset_otp', otp: '123' }), 'invalid')
assert.equal(submit({ event: 'reset_otp', otp: 'abcdef' }), 'invalid')
assert.equal(submit({ event: 'reset_otp', otp: '482915', to: 'user3@example.org' }), 'sent')
assert.equal(submit({ event: 'reset_otp', otp: '482915', to: 'user3@example.org' }), 'duplicate')
quota = 0
assert.equal(submit({event: 'b'.repeat(64)}), 'quota')
assert.equal(mailbox.length, 4)
assert.equal(mailbox[1][0], 'user2@example.org')
assert.match(mailbox[1][1], /Huyết áp cao, Nhịp tim nhanh/)
assert.match(mailbox[1][2], /Thành viên: Ba/)
assert.match(mailbox[1][2], /150\/95 mmHg/)
assert.match(mailbox[1][2], /115 bpm/)
assert.ok(!mailbox[1][2].includes('https://') && !mailbox[1][2].includes('unknown_case'))
assert.match(mailbox[2][1], /Huyết áp thấp, Nhịp tim chậm, BMI thấp/)
assert.match(mailbox[2][2], /82\/52 mmHg/)
assert.match(mailbox[2][2], /48 bpm/)
assert.match(mailbox[2][2], /BMI 17\.4/)
assert.equal(mailbox[3][0], 'user3@example.org')
assert.match(mailbox[3][1], /Mã xác nhận đặt lại mật khẩu/)
assert.match(mailbox[3][2], /482915/)
assert.match(mailbox[3][2], /10 phút/)
assert.ok(!mailbox[3][2].includes('tắt nhận thư'))
assert.ok(mailbox.every(([, subject, body]) => subject.startsWith('Sức khỏe Gia đình') && !body.includes('unexpected') && !body.includes('spoofed')))
script.taoMaKetNoi()
assert.equal(submit({}), 'invalid')
console.log('GmailAlerts.gs OK (mock MailApp, no email sent)')
