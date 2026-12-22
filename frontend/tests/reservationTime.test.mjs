import test from 'node:test'
import assert from 'node:assert/strict'
import { allTicks, toMinutes, immediateRange, boundedRange, ensureValidEnd, closingPhase } from '../src/utils/reservationTime.js'

const at = (hour, minute) => new Date(2026, 11, 19, hour, minute)

test('每天 08:00 至 21:00 包含 53 个等距时间点', () => {
  assert.equal(allTicks.length, 53)
  allTicks.forEach((time, index) => assert.equal(toMinutes(time), 480 + index * 15))
})

test('换开始时间时保留合法结束时间，最晚 21:00 结束', () => {
  for (const [startTime, endTime, expected] of [['14:00', '17:30', '17:30'], ['14:00', '13:00', '16:00'], ['20:30', '20:45', '21:00']]) {
    const form = { startTime, endTime }
    ensureValidEnd(form)
    assert.equal(form.endTime, expected)
  }
})

test('即刻覆盖全天 1440 个分钟边界', () => {
  for (let m = 0; m < 1440; m++) {
    const slot = immediateRange(at(Math.floor(m / 60), m % 60))
    if (m > 1230) {
      assert.deepEqual(slot, { offset: 1, start: '08:30', end: '11:30' })
    } else {
      assert.equal(slot.offset, 0)
      assert.equal(toMinutes(slot.start), Math.max(480, Math.ceil(m / 5) * 5))
      assert.ok(toMinutes(slot.end) - toMinutes(slot.start) >= 30)
      assert.ok(toMinutes(slot.end) <= 1260)
    }
  }
})

test('闭馆提醒只在对应时段启用', () => {
  for (const [h, m, phase] of [[20, 29, 0], [20, 30, 30], [20, 49, 30], [20, 50, 10], [20, 59, 10], [21, 0, 0], [0, 0, 0]]) {
    assert.equal(closingPhase(at(h, m)), phase)
  }
})

test('路由和推荐时段统一遵守开闭馆时间，保留有效分钟', () => {
  assert.deepEqual(boundedRange('07:30', '22:30'), { start: '08:00', end: '21:00' })
  assert.deepEqual(boundedRange('17:15', '19:20'), { start: '17:15', end: '19:20' })
  assert.deepEqual(boundedRange('21:00', '21:00'), { start: '20:30', end: '21:00' })
})
