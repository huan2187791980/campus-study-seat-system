import test from 'node:test'
import assert from 'node:assert/strict'
import { orderSeats, durationText } from '../src/utils/seatCompare.js'
const rows = [
  {seatId:1,roomType:'DISCUSSION',leftNeighbor:'NONE',rightNeighbor:'FREE',freeMinutes:205},
  {seatId:2,roomType:'QUIET',leftNeighbor:'FREE',rightNeighbor:'BUSY',freeMinutes:180},
  {seatId:3,roomType:'QUIET',leftNeighbor:'NONE',rightNeighbor:'FREE',freeMinutes:205}
]
const order = mode => orderSeats(rows,mode).map(c=>c.seatId)
test('安静优先比较座区和左右邻座状态',()=>assert.deepEqual(order('quiet'),[3,2,1]))
test('连续时间降序，时长相同保持原顺序，综合推荐未被修改',()=>{
  assert.deepEqual(order('long'),[1,3,2]); assert.deepEqual(order('default'),[1,2,3])
})
test('按分钟展示空闲时长，缺少信息不推算',()=>{
  assert.equal(durationText(205),'3 小时25 分钟'); assert.equal(durationText(180),'3 小时'); assert.equal(durationText(null),'待核实')
})
