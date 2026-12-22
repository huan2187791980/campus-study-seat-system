import test from 'node:test'
import assert from 'node:assert/strict'
import { replayCurve } from '../src/utils/replayCurve.js'

const visit = (seat, enter, leave) => ({ room:'101', seat, enter, leave })

test('同一座位重叠只计一次，同分钟交接不产生虚假高峰', () => {
  const result = replayCurve([visit('A01',490,550), visit('A01',510,570), visit('A02',570,590), visit('A03',580,620)],1260)
  assert.deepEqual(result.peak,{at:580,count:2})
  assert.deepEqual(result.points,[[480,0],[490,1],[580,2],[590,1],[620,0],[1260,0]])
})
test('并列峰值取第一次，未离座只画到快照时刻', () => {
  const result = replayCurve([visit('A01',510,540),visit('A02',570,null)],605)
  assert.deepEqual(result.peak,{at:510,count:1})
  assert.deepEqual(result.points.at(-1),[605,1])
})
