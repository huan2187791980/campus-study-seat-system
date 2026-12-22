import test from 'node:test'
import assert from 'node:assert/strict'
import {diagnose, dispatchAdvice, percent, timeRange} from '../src/utils/roomUsage.js'
function example(id,counts,activeDays=7,openSeconds=3600){
 const used=Array(24).fill(0),open=Array(24).fill(0)
 open[9]=openSeconds;used[9]=counts.reduce((s,a)=>s+a,0)
 return {id,code:100+id,used,open,activeDays,seats:counts.map((seconds,i)=>({id:i,no:'A'+i,seconds}))}
}
const calc=(...rooms)=>diagnose({days:7,rooms})
test('按开放座时加权，半小时开放按半小时计',()=>{
 const d=calc(example(1,[12600],7,1800),example(2,[0,12600]))
 assert.equal(d.rate,.4);assert.deepEqual(d.hours,[9]);assert.equal(d.rooms[0].peak.rate,1);assert.equal(d.rooms[1].rate,.25)
 assert.equal(d.idle,1);assert.equal(d.used,25200);assert.equal(d.busiest.id,1)
})
test('无样本和空库存不误报闲置',()=>{
 const d=calc(example(1,[0,0],0),example(2,[10,0],3));assert.equal(d.sparse,2);assert.equal(d.idle,0);assert.equal(d.low,0);assert.equal(d.busiest,undefined)
 assert.match(dispatchAdvice(d.rooms,d.rooms[0],9),/暂不判断/);assert.equal(calc().rate,null);assert.equal(percent(null),'—')
})
test('5%边界、空座与低使用分开，按占用时长升序',()=>{
 const d=calc(example(1,[1260,1259,0,7200],4));assert.equal(d.idle,1);assert.equal(d.low,1);assert.equal(d.rooms[0].seats[0].seconds,0);assert.equal(d.rooms[0].low[0].seconds,1259)
})
test('拥堵时排除样本不足或同小时未完整开放的分流房间',()=>{
 const d=calc(example(1,[20160]),example(2,[7000]),example(3,[100],2),example(4,[1000],7,1800))
 assert.match(dispatchAdvice(d.rooms,d.rooms[0],9),/102 室/);assert.match(dispatchAdvice(d.rooms,d.rooms[1],9),/尚未达到拥堵线/)
 assert.match(dispatchAdvice(d.rooms,d.rooms[0],10),/未开放/);assert.equal(timeRange(9),'09:00–10:00')
})
test('无明显分流优势时提示错峰',()=>{
 const d=calc(example(1,[20160]),example(2,[18144]));assert.match(dispatchAdvice(d.rooms,d.rooms[0],9),/错峰/)
})
