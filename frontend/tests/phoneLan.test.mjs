import test from 'node:test'
import assert from 'node:assert/strict'
import { adapters, sameSubnet } from '../phone/lan.mjs'
import { seatLink } from '../src/stores/phone.js'

const nic = (address, netmask='255.255.255.0') => ({address,netmask,internal:false})

test('热点与虚拟机共存时只选择可用的局域网网卡',()=>{
  const list=adapters({'VMware Network Adapter VMnet1':[nic('192.168.114.1')], '以太网 4':[nic('10.95.141.51')], Loopback:[{...nic('127.0.0.1'),internal:true}], IPv6:[nic('::1')]})
  assert.deepEqual(list.map(x=>x.address),['10.95.141.51'])
})

test('优先无线网卡，断网时不回退到回环地址或公网地址',()=>{
  assert.equal(adapters({Ethernet:[nic('192.168.0.2')],'Wi-Fi':[nic('172.20.10.3')]})[0].address,'172.20.10.3')
  assert.deepEqual(adapters({offline:[nic('127.0.0.1'),nic('169.254.1.1'),nic('203.0.113.1')]}),[])
})

test('按网络掩码识别热点客户端，支持小网段',()=>{
  const hotspot=nic('172.20.10.3','255.255.255.240')
  assert(sameSubnet('172.20.10.1',hotspot))
  assert(!sameSubnet('172.20.10.17',hotspot))
  assert(!sameSubnet('127.0.0.1',hotspot))
  assert(!sameSubnet('10.0.0.2',nic('10.0.0.1','0.0.0.0')))
})

test('座位码保留特殊字符，断开连接后不生成旧链接',()=>{
  const code='QR-101-A01&+ #'
  for(const ip of ['10.95.141.51','192.168.1.43']){
    const origin=`http://${ip}:5174`
    const url=new URL(seatLink(origin,code))
    assert.equal(url.origin,origin)
    assert.equal(url.pathname,'/checkin')
    assert.equal(url.searchParams.get('code'),code)
  }
  assert.equal(seatLink('',code),'')
  assert.equal(seatLink('http://192.168.1.2:5174',''),'')
})
