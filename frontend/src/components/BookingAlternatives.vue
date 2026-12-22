<template>
  <section class="solutions" aria-label="预约冲突处理">
    <header><ArrowRightLeft :size="15"/><strong>{{ result.reason }}</strong></header>
    <div v-if="result.personal" class="mine-note">已有预约会保留，不会自动取消。<router-link to="/my">查看我的预约</router-link></div>
    <div v-for="group in groups" :key="group.type" class="alternative-group">
      <div class="group-name">{{ group.name }}</div>
      <button type="button" v-for="c in group.items" :key="c.seat.id+'-'+c.from" :data-kind="c.kind" :disabled="disabled" @click="emit('pick',c)">
        <span><b>{{ c.seat.seatNo }} · {{ spanText(c) }}</b><small>{{ description(c) }}</small></span>
        <ChevronRight :size="16" aria-hidden="true"/>
      </button>
    </div>
    <p v-if="result.confirmed">这个时段已在你的预约内，无需重复预约。</p>
    <p v-else-if="!result.choices.length">{{ result.filtered ? '本室暂无符合当前筛选的替代方案，可调整筛选或日期。' : '本室当天暂无合适的替代方案，请更换日期或房间。' }}</p>
    <p v-else>点选后重新核对余位，确认后才会预约。</p>
  </section>
</template>
<script setup>
import { computed } from 'vue'
import { ArrowRightLeft, ChevronRight } from 'lucide-vue-next'
import { spanText } from '../utils/seatDay.js'
const props=defineProps({result:{type:Object,required:true},disabled:Boolean})
const emit=defineEmits(['pick'])
const groups=computed(()=>[['seat','时间不变 · 换座'],['time','座位不变 · 调整时间'],['both','换座并调整时间']].map(([type,name])=>({type,name,items:props.result.choices.filter(c=>c.kind===type)})).filter(g=>g.items.length))
function description(c) {
  const s=c.seat
  const features=[s.hasWindow && '靠窗',s.hasPower && '电源',s.hasLamp && '台灯'].filter(Boolean)
  const time=c.delta ? (c.delta>0 ? '推迟 ' : '提前 ')+Math.abs(c.delta)+' 分钟' : ''
  return [time,c.loss ? '缩短 '+c.loss+' 分钟' : c.kind!=='seat' && '时长不变',c.kind!=='time' && (features.join(' · ') || s.zoneLabel || '同室空座')].filter(Boolean).join(' · ')
}
</script>
<style scoped>
.solutions { margin:12px 0; padding:11px; border:1px solid var(--border); border-radius:7px; background:var(--bg-subtle); font-size:12px; color:var(--text-secondary); line-height:1.55; font-variant-numeric:tabular-nums; }
header,button { display:flex; align-items:center; gap:7px; }
header { color:var(--warn); font-size:13px; }
svg { flex:none; }
.mine-note,.group-name { margin-top:7px; }
a { color:var(--brand); font-weight:600; }
button { margin-top:5px; width:100%; background:var(--bg-card); border:1px solid var(--border); border-radius:5px; padding:7px 9px; color:var(--brand); text-align:left; justify-content:space-between; cursor:pointer; }
button:hover,button:focus-visible { background:var(--brand-soft); border-color:var(--brand); }
button:disabled { opacity:.6; cursor:wait; }
b { font-size:13px; }
small { display:block; margin-top:3px; color:var(--text-secondary); font-size:11.5px; line-height:1.4; }
p { margin:9px 0 0; }
</style>
