<template>
  <section class="phone-link no-print">
    <div class="link-row">
      <Smartphone :size="17"/><strong>{{ phone.origin ? '手机扫码已开启' : '手机扫码' }}</strong>
      <button v-if="!phone.origin" type="button" class="btn btn-sm" :disabled="phone.busy || !phone.ready" @click="start">{{phone.busy ? '正在连接…' : '开启手机连接'}}</button>
      <button v-else type="button" class="btn btn-sm" :aria-expanded="show" @click="show=!show">{{show?'收起测试码':'手机连接测试'}}</button>
      <button v-if="phone.until" type="button" class="text-btn" :disabled="phone.busy" @click="refreshPhone('stop')">关闭连接</button>
    </div>
    <p v-if="phone.failure" role="status">{{phone.failure}}</p>
    <p v-else-if="!phone.origin">仅在可信的手机热点或 Wi-Fi 下开启，90 分钟后自动关闭。</p>
    <p v-else>{{phone.origin}} · {{time(phone.until)}} 自动关闭</p>
    <div v-if="phone.until && phone.choices.length>1" class="link-row"><label>电脑地址　<select aria-label="选择局域网地址" :value="phone.preferred" @change="refreshPhone('start',$event.target.value)"><option value="">自动识别</option><option v-for="ip in phone.choices" :key="ip">{{ip}}</option></select></label></div>
    <div v-if="phone.origin && show" class="phone-test">
      <img v-if="img" :src="img" width="156" height="156" alt="手机连接测试二维码"/>
      <div><strong>连接测试 · 不会签到</strong><p>电脑连接手机热点，或两台设备连同一 Wi-Fi。用手机相机扫码，用系统浏览器打开。</p>
      <p class="test-url">{{phone.origin}}/phone-test</p>
      <p role="status" class="result">{{phone.lastPhone ? time(phone.lastPhone)+' 已收到其他设备的测试回执' : '等待其他设备测试'}}</p></div>
    </div>
  </section>
</template>
<script setup>
import { ref, watch } from 'vue'
import { Smartphone } from 'lucide-vue-next'
import QRCode from 'qrcode'
import { usePhone,refreshPhone } from '../stores/phone'
const phone=usePhone(),show=ref(false),img=ref('')
const time=t=>new Date(t).toLocaleTimeString('zh-CN',{hour12:false})
async function start(){await refreshPhone('start','');show.value=true}
watch(()=>[phone.origin,show.value],async ([origin,open],_,cleanup)=>{
  img.value=''
  if(!origin||!open)return
  let stale=false;cleanup(()=>{stale=true})
  const url=await QRCode.toDataURL(origin+'/phone-test',{width:240,margin:4,errorCorrectionLevel:'M'}).catch(()=>null)
  if(!stale)img.value=url
},{immediate:true})
</script>
<style scoped>
.phone-link{margin:10px 0;padding:12px 14px;border:1px solid var(--border);border-radius:10px;background:var(--bg-subtle);font-size:13px;text-align:left;color:var(--text-primary);max-width:100%;box-sizing:border-box}
.link-row,.phone-test{display:flex;align-items:center;gap:9px;flex-wrap:wrap}.link-row strong{margin-right:auto}.phone-link p{margin:6px 0 0;font-size:12px;color:var(--text-secondary);line-height:1.6;overflow-wrap:anywhere}.text-btn{border:0;background:none;color:var(--text-secondary);font-size:12px;cursor:pointer}.phone-test{border-top:1px solid var(--border);padding-top:10px;margin-top:10px;justify-content:center}.phone-test div{flex:1 1 145px;max-width:360px}.phone-link .result{color:var(--brand);font-weight:600}.phone-test img{border-radius:5px}.phone-link select{margin-top:6px;color:inherit;background:var(--bg-card);border:1px solid var(--border);border-radius:4px;padding:3px}
@media print{.phone-link{display:none!important}}
</style>
