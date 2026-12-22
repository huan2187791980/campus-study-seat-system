<template>
  <div class="overview-wrap" :data-hall="hallDesks ? true : undefined" :class="'phase-' + ambiencePhase">
    <div class="plan-canvas-shell">
      <svg
        viewBox="0 0 1160 620"
        class="building-svg"
        role="img"
        :aria-label="hallDesks ? (replayMode ? '今日签到回放' : heatMode ? '全馆座位预约热度' : '全馆实时座位分布') : '主图书馆建筑俯瞰总平面图，点击任意自习室进入详细俯瞰选座图'"
      >
        <defs>
          <pattern id="corridorTile" width="32" height="32" patternUnits="userSpaceOnUse">
            <path d="M 32 0 L 0 0 0 32" fill="none" class="tile-grid" stroke-width="0.6" />
          </pattern>
          <linearGradient id="westSunWash" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" class="sun-stop-start" />
            <stop offset="100%" class="sun-stop-end" />
          </linearGradient>
          <linearGradient id="eastSunWash" x1="100%" y1="0%" x2="0%" y2="0%">
            <stop offset="0%" class="sun-stop-start" />
            <stop offset="100%" class="sun-stop-end" />
          </linearGradient>
        </defs>

        <!-- 建筑底板与外庭留白 -->
        <rect x="0" y="0" width="1160" height="620" class="plan-ground" />
        <rect x="52" y="34" width="1056" height="548" rx="4" fill="url(#corridorTile)" class="building-slab" />

        <!-- 东西向落地玻璃幕墙采光洗光 -->
        <rect x="56" y="42" width="120" height="532" fill="url(#westSunWash)" pointer-events="none" />
        <rect x="984" y="42" width="120" height="532" fill="url(#eastSunWash)" pointer-events="none" />

        <!-- 建筑外墙（厚实墙体） -->
        <rect x="52" y="34" width="1056" height="548" rx="2" fill="none" class="wall-ext" stroke-width="7" />

        <!-- 东西外墙双线落地窗 -->
        <g class="curtain-windows" aria-hidden="true">
          <rect x="48" y="88" width="8" height="176" class="win-glass" />
          <line x1="52" y1="88" x2="52" y2="264" class="win-mullion" stroke-width="1.5" />
          <rect x="48" y="352" width="8" height="176" class="win-glass" />
          <line x1="52" y1="352" x2="52" y2="528" class="win-mullion" stroke-width="1.5" />

          <rect x="1104" y="88" width="8" height="176" class="win-glass" />
          <line x1="1108" y1="88" x2="1108" y2="264" class="win-mullion" stroke-width="1.5" />
          <rect x="1104" y="352" width="8" height="176" class="win-glass" />
          <line x1="1108" y1="352" x2="1108" y2="528" class="win-mullion" stroke-width="1.5" />
        </g>

        <!-- 顶部北侧公共核心筒：双轿厢电梯厅 / 双跑折返步梯 / 男女卫生间 -->
        <g class="service-core" aria-hidden="true">
          <rect x="478" y="38" width="204" height="108" rx="3" class="core-bg" stroke-width="2" />
          <line x1="548" y1="38" x2="548" y2="146" class="wall-int" stroke-width="2" />
          <line x1="610" y1="38" x2="610" y2="146" class="wall-int" stroke-width="2" />

          <!-- 左格：电梯厅（双轿厢电梯 + 门缝 + 候梯区） -->
          <g class="elevator-bay">
            <rect x="484" y="45" width="26" height="42" rx="2" class="elev-car" />
            <line x1="484" y1="45" x2="510" y2="87" class="elev-cross" />
            <line x1="510" y1="45" x2="484" y2="87" class="elev-cross" />
            <line x1="491" y1="87" x2="503" y2="87" class="elev-door" stroke-width="2.6" />
            <text x="497" y="70" text-anchor="middle" class="elev-arrow">▲▼</text>

            <rect x="516" y="45" width="26" height="42" rx="2" class="elev-car" />
            <line x1="516" y1="45" x2="542" y2="87" class="elev-cross" />
            <line x1="542" y1="45" x2="516" y2="87" class="elev-cross" />
            <line x1="523" y1="87" x2="535" y2="87" class="elev-door" stroke-width="2.6" />
            <text x="529" y="70" text-anchor="middle" class="elev-arrow">▲▼</text>

            <rect x="486" y="94" width="54" height="14" rx="2" class="elev-wait" />
            <text x="513" y="104" text-anchor="middle" class="mini-sub">候梯厅</text>
            <text x="513" y="136" text-anchor="middle" class="core-text">电梯厅</text>
          </g>

          <!-- 中格：双跑折返步梯（休息平台 + 左右梯段踏步 + 行走箭头） -->
          <g class="stair-bay">
            <rect x="553" y="45" width="52" height="72" rx="2" class="stair-well" />
            <!-- 北侧休息平台 -->
            <rect x="553" y="45" width="52" height="18" class="stair-landing" />
            <!-- 中央分隔扶手 -->
            <line x1="579" y1="63" x2="579" y2="117" class="stair-divider" stroke-width="2" />
            <!-- 左跑踏步 -->
            <line x1="554" y1="71" x2="578" y2="71" class="stair-tread" />
            <line x1="554" y1="80" x2="578" y2="80" class="stair-tread" />
            <line x1="554" y1="89" x2="578" y2="89" class="stair-tread" />
            <line x1="554" y1="98" x2="578" y2="98" class="stair-tread" />
            <line x1="554" y1="107" x2="578" y2="107" class="stair-tread" />
            <!-- 右跑踏步 -->
            <line x1="580" y1="71" x2="604" y2="71" class="stair-tread" />
            <line x1="580" y1="80" x2="604" y2="80" class="stair-tread" />
            <line x1="580" y1="89" x2="604" y2="89" class="stair-tread" />
            <line x1="580" y1="98" x2="604" y2="98" class="stair-tread" />
            <line x1="580" y1="107" x2="604" y2="107" class="stair-tread" />
            <!-- 折返方向箭头 -->
            <path d="M 566 113 L 566 54 L 592 54 L 592 108" fill="none" class="stair-dir" stroke-width="1.5" />
            <polygon points="588.5,107 595.5,107 592,113" class="stair-dir-head" />
            <text x="579" y="136" text-anchor="middle" class="core-text">步梯</text>
          </g>

          <!-- 右格：卫生间（男 / 女分区 + 洗手台面） -->
          <g class="restroom-bay">
            <rect x="615" y="45" width="30" height="58" rx="2" class="wc-stall" />
            <rect x="647" y="45" width="30" height="58" rx="2" class="wc-stall" />
            <text x="630" y="69" text-anchor="middle" class="wc-label">男</text>
            <text x="662" y="69" text-anchor="middle" class="wc-label">女</text>
            <!-- 洗手台与双盆 -->
            <rect x="617" y="83" width="26" height="16" rx="2" class="wc-vanity" />
            <circle cx="630" cy="91" r="4.2" class="wc-sink" />
            <rect x="649" y="83" width="26" height="16" rx="2" class="wc-vanity" />
            <circle cx="662" cy="91" r="4.2" class="wc-sink" />
            <!-- 挡墙入口 -->
            <line x1="622" y1="112" x2="670" y2="112" class="wc-baffle" stroke-width="2" />
            <text x="646" y="136" text-anchor="middle" class="core-text">卫生间</text>
          </g>
        </g>

        <!-- 北走廊饮水间节点 -->
        <g class="water-nook" aria-hidden="true">
          <rect x="532" y="164" width="96" height="44" rx="6" class="nook-bg" />
          <rect x="544" y="172" width="18" height="14" rx="2" class="water-unit" />
          <circle cx="553" cy="179" r="3" class="core-dot" />
          <rect x="568" y="172" width="18" height="14" rx="2" class="water-unit" />
          <circle cx="577" cy="179" r="3" class="core-dot" />
          <circle cx="604" cy="179" r="6" class="cup-sink" />
          <text x="580" y="201" text-anchor="middle" class="core-text">饮水间</text>
        </g>

        <!-- 中央公共走廊指引、中庭与南侧候座等候区 -->
        <g aria-hidden="true">
          <circle cx="580" cy="311" r="20" class="atrium-ring" />
          <circle cx="580" cy="311" r="10" class="atrium-inner" />
          <text x="580" y="346" text-anchor="middle" class="corridor-text">中央公共中庭</text>
          <text x="580" y="248" text-anchor="middle" class="corridor-sub">主通道</text>

          <g class="plant" transform="translate(504, 291)">
            <circle r="8.5" class="plant-pot" />
            <circle cx="-3" cy="-3" r="3.8" class="plant-leaf" />
            <circle cx="3.8" cy="-2" r="3.2" class="plant-leaf" />
            <circle cx="0" cy="3.6" r="3.5" class="plant-leaf" />
          </g>
          <g class="plant" transform="translate(656, 291)">
            <circle r="8.5" class="plant-pot" />
            <circle cx="-3" cy="-3" r="3.8" class="plant-leaf" />
            <circle cx="3.8" cy="-2" r="3.2" class="plant-leaf" />
            <circle cx="0" cy="3.6" r="3.5" class="plant-leaf" />
          </g>
          <g class="plant" transform="translate(504, 331)">
            <circle r="8.5" class="plant-pot" />
            <circle cx="-3" cy="-3" r="3.8" class="plant-leaf" />
            <circle cx="3.8" cy="-2" r="3.2" class="plant-leaf" />
            <circle cx="0" cy="3.6" r="3.5" class="plant-leaf" />
          </g>
          <g class="plant" transform="translate(656, 331)">
            <circle r="8.5" class="plant-pot" />
            <circle cx="-3" cy="-3" r="3.8" class="plant-leaf" />
            <circle cx="3.8" cy="-2" r="3.2" class="plant-leaf" />
            <circle cx="0" cy="3.6" r="3.5" class="plant-leaf" />
          </g>

          <line x1="88" y1="311" x2="540" y2="311" class="guide-dash" />
          <line x1="620" y1="311" x2="1072" y2="311" class="guide-dash" />

          <!-- 南侧候座等候区（置于中庭与主入口闸机之间） -->
          <g class="waiting-lounge">
            <rect x="488" y="362" width="184" height="76" rx="8" class="lounge-zone" />
            <rect x="498" y="373" width="44" height="15" rx="4" class="lounge-bench" />
            <line x1="502" y1="376" x2="538" y2="376" class="lounge-back" stroke-width="2" />
            <rect x="498" y="401" width="44" height="15" rx="4" class="lounge-bench" />
            <line x1="502" y1="413" x2="538" y2="413" class="lounge-back" stroke-width="2" />

            <circle cx="563" cy="394" r="9.5" class="lounge-table" />
            <circle cx="597" cy="394" r="9.5" class="lounge-table" />

            <rect x="618" y="373" width="44" height="15" rx="4" class="lounge-bench" />
            <line x1="622" y1="376" x2="658" y2="376" class="lounge-back" stroke-width="2" />
            <rect x="618" y="401" width="44" height="15" rx="4" class="lounge-bench" />
            <line x1="622" y1="413" x2="658" y2="413" class="lounge-back" stroke-width="2" />
            <text x="580" y="432" text-anchor="middle" class="core-text">候座等候区</text>
          </g>
        </g>

        <!-- 底部南侧主入口门厅：可点击扫码核验闸机热区 -->
        <g
          class="main-entrance" v-if="!hallDesks"
          role="button"
          tabindex="0"
          aria-label="主入口闸机与扫码核验区，点击前往现场扫码入座"
          @click="emit('open-checkin')"
          @keydown.enter.prevent="emit('open-checkin')"
          @keydown.space.prevent="emit('open-checkin')"
        >
          <rect x="496" y="454" width="168" height="122" rx="10" class="gate-hotspot-bg" />
          <rect x="526" y="576" width="108" height="12" class="plan-ground" />
          <line x1="528" y1="582" x2="528" y2="532" class="door-leaf" stroke-width="2.5" />
          <path d="M 528 532 A 50 50 0 0 1 578 582" fill="none" class="door-arc" stroke-width="1.2" stroke-dasharray="4 3" />
          <line x1="632" y1="582" x2="632" y2="532" class="door-leaf" stroke-width="2.5" />
          <path d="M 582 582 A 50 50 0 0 1 632 532" fill="none" class="door-arc" stroke-width="1.2" stroke-dasharray="4 3" />
          <rect x="546" y="502" width="10" height="22" rx="3" class="gate-post" />
          <rect x="575" y="502" width="10" height="22" rx="3" class="gate-post" />
          <rect x="604" y="502" width="10" height="22" rx="3" class="gate-post" />
          <!-- 闸机胶囊行动按钮 -->
          <rect x="506" y="464" width="148" height="28" rx="14" class="gate-cta-pill" />
          <g transform="translate(520, 472)" class="gate-qr-glyph" aria-hidden="true">
            <rect x="0" y="0" width="5" height="5" rx="0.8" fill="none" stroke-width="1.4" />
            <rect x="7" y="0" width="5" height="5" rx="0.8" fill="none" stroke-width="1.4" />
            <rect x="0" y="7" width="5" height="5" rx="0.8" fill="none" stroke-width="1.4" />
            <rect x="7.5" y="7.5" width="2" height="2" class="gate-qr-dot" />
            <rect x="10.2" y="10.2" width="2" height="2" class="gate-qr-dot" />
          </g>
          <text x="590" y="482.5" text-anchor="middle" class="gate-cta-text">点击扫码核验入座</text>
        </g>

        <g v-else aria-hidden="true">
          <text x="580" y="484" text-anchor="middle" class="hall-gate">南侧主入口</text>
          <rect v-for="x in [548,575,602]" :key="x" :x="x" y="502" width="10" height="22" rx="3" class="gate-post" />
          <path d="M530 582H630" stroke-width="11" stroke="var(--blueprint-aisle)" />
          <path d="M530 582v-50 M630 582v-50 M530 532a50 50 0 0 1 50 50a50 50 0 0 1 50 -50" class="door-arc" stroke-width="2" fill="none" />
        </g>

        <!-- 4 大可交互自习室户型象限 -->
        <g
          v-for="zone in roomZones"
          :key="zone.code"
          class="room-zone"
          :class="{ hovered: hoveredCode === zone.code, disabled: !zone.room }"
          :role="hallDesks ? 'group' : 'button'"
          :tabindex="hallDesks ? undefined : 0"
          :aria-label="hallDesks ? zone.title : zoneAriaLabel(zone)"
          @mouseenter="hoveredCode = zone.code"
          @mouseleave="hoveredCode = null"
          @focus="hoveredCode = zone.code"
          @blur="hoveredCode = null"
          @click="enterZone(zone)"
          @keydown.enter.prevent="enterZone(zone)"
          @keydown.space.prevent="enterZone(zone)"
        >
          <rect :x="zone.x" :y="zone.y" :width="zone.w" :height="zone.h" rx="4" class="zone-floor" />
          <rect :x="zone.x" :y="zone.y" :width="zone.w" :height="zone.h" rx="4" fill="none" class="zone-wall" stroke-width="3.5" />
          <rect :x="zone.x + 2" :y="zone.y + 2" :width="zone.w - 4" :height="zone.h - 4" rx="2" fill="none" class="zone-hover-ring" />

          <!-- 通往中央走廊的开门弧线 -->
          <g aria-hidden="true">
            <rect :x="zone.door.gapX" :y="zone.door.gapY" :width="zone.door.gapW" :height="zone.door.gapH" class="building-slab-patch" />
            <line :x1="zone.door.x1" :y1="zone.door.y1" :x2="zone.door.x2" :y2="zone.door.y2" class="door-leaf" stroke-width="2" />
            <path :d="zone.door.arc" fill="none" class="door-arc" stroke-width="1.2" stroke-dasharray="3 3" />
          </g>

          <!-- 201 东侧白板投影墙标识 -->
          <line
            v-if="zone.code === '201'"
            :x1="zone.x + zone.w - 4"
            :y1="zone.y + 38"
            :x2="zone.x + zone.w - 4"
            :y2="zone.y + zone.h - 38"
            class="whiteboard-line"
            stroke-width="4"
            aria-hidden="true"
          />
          <!-- 401 强电配电条标识 -->
          <line
            v-if="zone.code === '401'"
            :x1="zone.x + zone.w - 4"
            :y1="zone.y + 42"
            :x2="zone.x + zone.w - 4"
            :y2="zone.y + zone.h - 42"
            class="power-bus-line"
            stroke-width="4"
            aria-hidden="true"
          />

          <!-- 缩略俯瞰家具排布 -->
          <g aria-hidden="true">
            <g v-for="(d, idx) in displayedDesks[zone.code]" :key="zone.code + '-d-' + idx">
              <rect
                v-if="zone.code === '201' && idx % 4 === 0"
                :x="d.groupX"
                :y="d.groupY"
                :width="d.groupW"
                :height="d.groupH"
                rx="8"
                class="mini-collab-table"
              />
              <rect
                :x="d.x"
                :y="d.y"
                :width="d.w"
                :height="d.h"
                rx="2.5"
                class="mini-desk"
                :class="d.stateClass"
                :style="d.heatStyle"
                :data-changed="d.no && changedSeats?.has(zone.code + '-' + d.no) ? 'true' : undefined"
                :data-seat="d.no ? zone.code + '-' + d.no : undefined"
              ><title v-if="d.no">{{ zone.code }}-{{ d.no }} · {{ heatMode ? d.count + ' 次预约' : deskLabels[d.state] }}</title></rect>
              <g v-if="hallDesks && !heatMode && d.state === 'used'" :transform="'translate(' + (d.x + d.w/2) + ',' + (d.y + d.h/2) + ')'" class="desk-reader" pointer-events="none">
                <path d="M-8 5Q-8 -2 0 -1Q8 -2 8 5Z" fill="var(--bg-card)" />
                <circle cy="-2.5" r="4" fill="var(--bg-card)" stroke="var(--brand)" stroke-width="1" />
              </g>
              <path v-else-if="hallDesks && !heatMode && d.state === 'away'" :transform="'translate(' + (d.x + d.w/2) + ',' + (d.y + d.h/2) + ')'" d="M-3 -4v8M3 -4v8" stroke="var(--bg-card)" stroke-width="3" />
              <circle
                v-if="d.stateClass === 'occ' && zone.code === '301'"
                :cx="d.x + d.w - 5"
                :cy="d.y + 5"
                r="2.4"
                class="mini-lamp"
              />
              <line
                v-if="zone.code === '301'"
                :x1="d.x - 2"
                :y1="d.y - 2"
                :x2="d.x + d.w + 2"
                :y2="d.y - 2"
                class="mini-partition"
                stroke-width="1.6"
              />
            </g>
          </g>

          <!-- 房间铭牌 -->
          <g :transform="`translate(${zone.plaqueX}, ${zone.plaqueY})`">
            <rect x="0" y="0" width="246" height="60" rx="5" class="room-plaque" />
            <text x="12" y="21" class="plaque-title">{{ zone.title }}</text>
            <text x="12" y="38" class="plaque-meta">{{ zone.floorLabel }}</text>
            <text x="234" y="22" text-anchor="end" class="plaque-free" :class="loadTone(zone.room)">
              余 {{ zone.room?.availableCount ?? 0 }}/{{ zone.room?.capacity ?? zone.cap }}
            </text>
            <rect x="12" y="47" width="222" height="5" rx="2.5" class="plaque-bar-bg" />
            <rect
              x="12"
              y="47"
              :width="hallDesks ? 2.22 * (zone.room?.occupancyRate || 0) : Math.max(4, Math.round(2.22 * occPercent(zone.room)))"
              height="5"
              rx="2.5"
              class="plaque-bar-fill"
              :class="loadTone(zone.room)"
            />
          </g>

          <text v-if="!hallDesks" :x="zone.x + zone.w / 2" :y="zone.enterLabelY" text-anchor="middle" class="zone-enter-hint">
            点击进入详细俯瞰选座
          </text>
        </g>

        <!-- 左上指北针 -->
        <g transform="translate(88, 66)" aria-hidden="true">
          <circle r="19" class="compass-ring" />
          <polygon points="0,-13 5,4 0,0 -5,4" class="compass-needle" />
          <text x="0" y="-21" text-anchor="middle" class="compass-n">北 N</text>
        </g>

        <!-- 左下比例尺（置于建筑外墙下侧留白带） -->
        <g transform="translate(56, 600)" aria-hidden="true">
          <line x1="0" y1="0" x2="90" y2="0" class="scale-line" stroke-width="1.5" />
          <line x1="0" y1="-4" x2="0" y2="4" class="scale-line" stroke-width="1.5" />
          <line x1="45" y1="-3" x2="45" y2="3" class="scale-line" stroke-width="1.2" />
          <line x1="90" y1="-4" x2="90" y2="4" class="scale-line" stroke-width="1.5" />
          <text x="0" y="13" class="scale-text">0</text>
          <text x="45" y="13" text-anchor="middle" class="scale-text">5m</text>
          <text x="90" y="13" text-anchor="end" class="scale-text">10m</text>
        </g>

        <!-- 下侧图例（左移与比例尺同行，避开右下角悬浮扫码按钮） -->
        <g v-if="!hallDesks" transform="translate(216, 604)" aria-hidden="true">
          <rect x="0" y="-9" width="12" height="10" rx="2" class="mini-desk free" />
          <text x="17" y="0" class="scale-text">空闲工位</text>
          <rect x="82" y="-9" width="12" height="10" rx="2" class="mini-desk occ" />
          <text x="99" y="0" class="scale-text">在座/已约</text>
          <rect x="176" y="-9" width="12" height="10" rx="2" class="mini-desk maint" />
          <text x="193" y="0" class="scale-text">维护</text>
        </g>
      </svg>
    </div>

    <!-- 单行建筑状态摘要条 -->
    <div v-if="!hallDesks" class="overview-status-bar">
      <div v-if="activeHoverRoom" class="osb-left">
        <strong>{{ activeHoverRoom.roomName }}</strong>
        <span>{{ activeHoverRoom.floor }} 楼</span>
        <span>在座 {{ activeHoverRoom.inUseCount ?? 0 }}</span>
        <span>暂离 {{ activeHoverRoom.tempLeaveCount ?? 0 }}</span>
        <span>待签 {{ activeHoverRoom.pendingCount ?? 0 }}</span>
        <span class="osb-free">余 {{ activeHoverRoom.availableCount ?? 0 }} / {{ activeHoverRoom.capacity ?? 0 }} 座</span>
      </div>
      <div v-else class="osb-left">
        <strong>主图书馆俯瞰总览</strong>
        <span>时段 {{ queryDate }} {{ startTime }}–{{ endTime }}</span>
        <span>全馆在座 {{ totals.inUse }}</span>
        <span>暂离 {{ totals.leave }}</span>
        <span>待签 {{ totals.pending }}</span>
        <span class="osb-free">剩余空位 {{ totals.free }} / {{ totals.cap }} 座</span>
      </div>
      <div class="osb-right">点击房间进入选座 · 点击大门闸机扫码入座</div>
    </div>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  hallDesks: { type: Object, default: null },
  heatMode: Boolean,
  replayMode: Boolean,
  changedSeats: Set,
  rooms: { type: Array, default: () => [] },
  ambiencePhase: { type: String, default: 'afternoon' },
  queryDate: { type: String, default: '' },
  startTime: { type: String, default: '' },
  endTime: { type: String, default: '' }
})

const emit = defineEmits(['enter-room', 'open-checkin'])
const hoveredCode = ref(null)

const byCode = computed(() => {
  const m = new Map()
  ;(props.rooms || []).forEach((r) => m.set(String(r.roomCode), r))
  return m
})

const totals = computed(() => {
  return (props.rooms || []).reduce(
    (acc, r) => {
      acc.inUse += Number(r.inUseCount || 0)
      acc.leave += Number(r.tempLeaveCount || 0)
      acc.pending += Number(r.pendingCount || 0)
      acc.free += Number(r.availableCount || 0)
      acc.cap += Number(r.capacity || 0)
      return acc
    },
    { inUse: 0, leave: 0, pending: 0, free: 0, cap: 0 }
  )
})

const activeHoverRoom = computed(() => {
  if (!hoveredCode.value) return null
  return byCode.value.get(hoveredCode.value) || null
})

function occPercent(room) {
  if (!room || !room.capacity) return 0
  const occ = Math.max(0, Number(room.occupiedCount ?? (room.capacity - (room.availableCount ?? room.capacity))))
  return Math.min(100, Math.round((occ * 100) / room.capacity))
}

function loadTone(room) {
  const pct = occPercent(room)
  if (pct >= 80) return 'high'
  if (pct >= 50) return 'mid'
  return 'low'
}

function buildGridDesks(ox, oy, rows, cols, deskW, deskH, gapX, gapY, aisleGap, room) {
  const total = rows * cols
  const occCount = Number(room?.occupiedCount || 0)
  const maintCount = Number(room?.maintenanceCount || 0)
  const desks = []
  let idx = 0
  for (let r = 0; r < rows; r++) {
    const extraY = r >= Math.ceil(rows / 2) ? aisleGap : 0
    for (let c = 0; c < cols; c++) {
      let stateClass = 'free'
      if (idx < occCount) stateClass = 'occ'
      else if (idx >= total - maintCount) stateClass = 'maint'
      desks.push({
        x: ox + c * (deskW + gapX),
        y: oy + r * (deskH + gapY) + extraY,
        w: deskW,
        h: deskH,
        stateClass
      })
      idx++
    }
  }
  return desks
}

function buildCollabDesks(ox, oy, room) {
  const occCount = Number(room?.occupiedCount || 0)
  const maintCount = Number(room?.maintenanceCount || 0)
  const total = 16
  const clusters = [
    { gx: ox, gy: oy },
    { gx: ox + 178, gy: oy },
    { gx: ox, gy: oy + 58 },
    { gx: ox + 178, gy: oy + 58 }
  ]
  const desks = []
  let idx = 0
  clusters.forEach((cl) => {
    const offsets = [
      [12, 7],
      [66, 7],
      [12, 28],
      [66, 28]
    ]
    offsets.forEach(([dx, dy]) => {
      let stateClass = 'free'
      if (idx < occCount) stateClass = 'occ'
      else if (idx >= total - maintCount) stateClass = 'maint'
      desks.push({
        x: cl.gx + dx,
        y: cl.gy + dy,
        w: 40,
        h: 14,
        groupX: cl.gx,
        groupY: cl.gy,
        groupW: 118,
        groupH: 48,
        stateClass
      })
      idx++
    })
  })
  return desks
}

const roomZones = computed(() => {
  const r301 = byCode.value.get('301')
  const r401 = byCode.value.get('401')
  const r101 = byCode.value.get('101')
  const r201 = byCode.value.get('201')
  return [
    {
      code: '301',
      title: '301 静音考研自习室',
      floorLabel: '3 层 · 独立隔断静音区',
      cap: 20,
      room: r301,
      x: 78,
      y: 66,
      w: 388,
      h: 212,
      plaqueX: 149,
      plaqueY: 74,
      enterLabelY: 270,
      door: { gapX: 462, gapY: 216, gapW: 8, gapH: 38, x1: 466, y1: 218, x2: 432, y2: 218, arc: 'M 432 218 A 34 34 0 0 0 466 252' },
      desks: buildGridDesks(108, 146, 4, 5, 52, 18, 16, 8, 16, r301)
    },
    {
      code: '401',
      title: '401 电子电源自习室',
      floorLabel: '4 层 · 全员双口供电区',
      cap: 16,
      room: r401,
      x: 694,
      y: 66,
      w: 388,
      h: 212,
      plaqueX: 765,
      plaqueY: 74,
      enterLabelY: 270,
      door: { gapX: 690, gapY: 216, gapW: 8, gapH: 38, x1: 694, y1: 218, x2: 728, y2: 218, arc: 'M 728 218 A 34 34 0 0 1 694 252' },
      desks: buildGridDesks(738, 146, 4, 4, 62, 18, 18, 8, 16, r401)
    },
    {
      code: '101',
      title: '101 综合阅览自习室',
      floorLabel: '1 层 · 采光大厅阅览区',
      cap: 20,
      room: r101,
      x: 78,
      y: 344,
      w: 388,
      h: 206,
      plaqueX: 149,
      plaqueY: 352,
      enterLabelY: 542,
      door: { gapX: 462, gapY: 368, gapW: 8, gapH: 38, x1: 466, y1: 404, x2: 432, y2: 404, arc: 'M 432 404 A 34 34 0 0 1 466 370' },
      desks: buildGridDesks(108, 422, 4, 5, 52, 17, 16, 8, 14, r101)
    },
    {
      code: '201',
      title: '201 协作研讨自习室',
      floorLabel: '2 层 · 四人研讨长桌区',
      cap: 16,
      room: r201,
      x: 694,
      y: 344,
      w: 388,
      h: 206,
      plaqueX: 765,
      plaqueY: 352,
      enterLabelY: 542,
      door: { gapX: 690, gapY: 368, gapW: 8, gapH: 38, x1: 694, y1: 404, x2: 728, y2: 404, arc: 'M 728 404 A 34 34 0 0 0 694 370' },
      desks: buildCollabDesks(740, 422, r201)
    }
  ]
})

const deskLabels = { used: '在座', free: '空闲', away: '暂离', waiting: '待签', maint: '维护', unknown: '待更新' }
const displayedDesks = computed(() => {
  const out = {}
  for (const zone of roomZones.value) {
    if (!props.hallDesks) { out[zone.code] = zone.desks; continue }
    out[zone.code] = zone.desks.map((d, idx) => {
      const s = props.hallDesks[zone.code]?.[idx]
      if (!s) return { ...d, stateClass: 'unknown' }
      if (!props.heatMode || s.state === 'maint') return { ...d, ...s, stateClass: s.state }
      return { ...d, ...s, stateClass: 'thermal', heatStyle: { fill: 'color-mix(in srgb, var(--warn) ' + Math.round(s.heat * 100) + '%, var(--bg-muted))' } }
    })
  }
  return out
})

function zoneAriaLabel(zone) {
  const r = zone.room
  if (!r) return `${zone.title}，暂不可进入`
  return `进入${zone.title}，${r.floor}楼，剩余${r.availableCount}座，共${r.capacity}座`
}

function enterZone(zone) {
  if (props.hallDesks || !zone.room) return
  emit('enter-room', zone.room)
}
</script>

<style scoped>
.overview-wrap {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--border-strong);
  border-radius: var(--radius-md);
  background: var(--blueprint-floor);
  overflow: hidden;
  box-shadow: var(--shadow-sm);
}

.plan-canvas-shell {
  width: 100%;
  overflow-x: auto;
  background: var(--blueprint-floor);
}

.building-svg {
  display: block;
  width: 100%;
  min-width: 780px;
  max-height: calc(100vh - 172px);
  height: auto;
}

.plan-ground { fill: var(--bg-subtle); }
.building-slab { fill: var(--blueprint-aisle); }
.building-slab-patch { fill: var(--blueprint-aisle); }
.tile-grid { stroke: var(--border); opacity: 0.48; }

.sun-stop-start { stop-color: var(--window-beam); stop-opacity: 1; }
.sun-stop-end { stop-color: var(--window-beam); stop-opacity: 0; }

.wall-ext { stroke: var(--text-primary); }
.wall-int { stroke: var(--border-strong); }
.win-glass { fill: var(--window-glass); stroke: var(--window-stroke); stroke-width: 1.2; }
.win-mullion { stroke: var(--window-stroke); }

.core-bg { fill: var(--bg-card); stroke: var(--border-strong); }
.core-item { fill: var(--bg-subtle); stroke: var(--border-strong); stroke-width: 1.2; }
.core-line { stroke: var(--text-muted); stroke-width: 1; }
.core-dot { fill: var(--brand); }
.core-text { font-size: 10.5px; fill: var(--text-secondary); font-weight: 700; }
.mini-sub { font-size: 8.5px; fill: var(--text-muted); font-weight: 600; }

.elev-car { fill: var(--bg-subtle); stroke: var(--text-secondary); stroke-width: 1.3; }
.elev-cross { stroke: var(--border-strong); stroke-width: 1; }
.elev-door { stroke: var(--brand); }
.elev-arrow { font-size: 7px; fill: var(--brand); font-weight: 700; }
.elev-wait { fill: var(--brand-soft); stroke: var(--brand-border); stroke-width: 0.9; stroke-dasharray: 2 2; }

.stair-well { fill: var(--bg-subtle); stroke: var(--text-secondary); stroke-width: 1.3; }
.stair-landing { fill: var(--bg-muted); stroke: var(--border-strong); stroke-width: 1; }
.stair-divider { stroke: var(--text-secondary); }
.stair-tread { stroke: var(--text-secondary); stroke-width: 1.1; }
.stair-dir { stroke: var(--brand); }
.stair-dir-head { fill: var(--brand); }

.wc-stall { fill: var(--bg-subtle); stroke: var(--text-secondary); stroke-width: 1.2; }
.wc-label { font-size: 10.5px; fill: var(--text-primary); font-weight: 700; }
.wc-vanity { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1; }
.wc-sink { fill: var(--mine-soft); stroke: var(--mine); stroke-width: 1.1; }
.wc-baffle { stroke: var(--border-strong); }

.nook-bg { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1.2; stroke-dasharray: 4 3; }
.water-unit { fill: var(--bg-subtle); stroke: var(--brand-border); stroke-width: 1.1; }
.cup-sink { fill: var(--bg-subtle); stroke: var(--text-muted); stroke-width: 1.1; }

.lounge-zone {
  fill: var(--warn-soft);
  fill-opacity: 0.42;
  stroke: var(--warn);
  stroke-opacity: 0.55;
  stroke-width: 1.2;
  stroke-dasharray: 5 3;
}
.lounge-bench { fill: var(--bg-card); stroke: var(--warn); stroke-width: 1.2; }
.lounge-back { stroke: var(--warn); stroke-linecap: round; }
.lounge-table { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1.2; }

.atrium-ring { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1.5; }
.atrium-inner { fill: var(--brand-soft); stroke: var(--brand-border); stroke-width: 1.2; }
.corridor-text { font-size: 11px; fill: var(--text-muted); font-weight: 600; }
.corridor-sub { font-size: 10.5px; fill: var(--text-muted); letter-spacing: 2px; }
.guide-dash { stroke: var(--border-strong); stroke-width: 1; stroke-dasharray: 5 5; opacity: 0.7; }

.plant-pot { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1; }
.plant-leaf { fill: var(--brand); opacity: 0.48; }

.door-leaf { stroke: var(--brand); }
.door-arc { stroke: var(--brand); opacity: 0.65; }
.gate-post { fill: var(--brand); }
.main-entrance { cursor: pointer; outline: none; }
.gate-hotspot-bg {
  fill: var(--brand-soft);
  fill-opacity: 0.48;
  stroke: var(--brand-border);
  stroke-width: 1.4;
  stroke-dasharray: 5 3;
  transition: fill-opacity 0.16s ease, stroke 0.16s ease, stroke-width 0.16s ease;
}
.main-entrance:hover .gate-hotspot-bg,
.main-entrance:focus-visible .gate-hotspot-bg {
  fill-opacity: 0.92;
  stroke: var(--brand);
  stroke-width: 2;
  stroke-dasharray: none;
}
.gate-cta-pill { fill: var(--brand); transition: filter 0.16s ease; }
.main-entrance:hover .gate-cta-pill,
.main-entrance:focus-visible .gate-cta-pill { filter: brightness(1.08); }
.gate-qr-glyph rect { stroke: #ffffff; }
.gate-qr-dot { fill: #ffffff; stroke: none !important; }
.gate-cta-text {
  font-size: 11.5px;
  font-weight: 700;
  fill: #ffffff;
  letter-spacing: 0.3px;
}
.phase-night .gate-qr-glyph rect { stroke: #051618; }
.phase-night .gate-qr-dot { fill: #051618; }
.phase-night .gate-cta-text { fill: #051618; }

.whiteboard-line { stroke: var(--mine); }
.power-bus-line { stroke: var(--warn); }

.room-zone { cursor: pointer; outline: none; }
.room-zone.disabled { cursor: default; opacity: 0.55; }
.zone-floor { fill: var(--bg-card); transition: fill 0.16s ease; }
.zone-wall { stroke: var(--text-secondary); transition: stroke 0.16s ease; }
.zone-hover-ring { stroke: transparent; stroke-width: 2; transition: stroke 0.16s ease; }

.room-zone:hover .zone-floor,
.room-zone:focus-visible .zone-floor { fill: var(--brand-soft); }
.room-zone:hover .zone-wall,
.room-zone:focus-visible .zone-wall { stroke: var(--brand); }
.room-zone:focus-visible .zone-hover-ring { stroke: var(--brand); stroke-dasharray: 6 3; }

.mini-collab-table { fill: var(--bg-subtle); stroke: var(--border-strong); stroke-width: 1.2; stroke-dasharray: 3 2; }
.mini-desk { stroke-width: 1.2; }
.mini-desk.free { fill: var(--brand-soft); stroke: var(--brand-border); }
.mini-desk.occ { fill: var(--bg-muted); stroke: var(--text-muted); }
.mini-desk.maint { fill: var(--danger-soft); stroke: var(--danger); stroke-dasharray: 2 2; }
.mini-partition { stroke: var(--border-strong); }
.mini-lamp { fill: #f59e0b; }

.room-plaque { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1; }
.room-zone:hover .room-plaque { stroke: var(--brand); }
.plaque-title { font-size: 12.5px; font-weight: 700; fill: var(--text-primary); }
.plaque-meta { font-size: 11px; fill: var(--text-muted); }
.plaque-free { font-size: 12.5px; font-weight: 700; font-variant-numeric: tabular-nums; }
.plaque-free.low { fill: var(--brand); }
.plaque-free.mid { fill: var(--warn); }
.plaque-free.high { fill: var(--danger); }

.plaque-bar-bg { fill: var(--bg-muted); }
.plaque-bar-fill.low { fill: var(--brand); }
.plaque-bar-fill.mid { fill: var(--warn); }
.plaque-bar-fill.high { fill: var(--danger); }

.zone-enter-hint {
  font-size: 11px;
  fill: var(--text-muted);
  font-weight: 600;
  transition: fill 0.16s ease;
}
.room-zone:hover .zone-enter-hint,
.room-zone:focus-visible .zone-enter-hint {
  fill: var(--brand);
}

.compass-ring { fill: var(--bg-card); stroke: var(--border-strong); stroke-width: 1.2; }
.compass-needle { fill: var(--brand); }
.compass-n { font-size: 10.5px; fill: var(--text-secondary); font-weight: 700; }
.scale-line { stroke: var(--text-secondary); }
.scale-text { font-size: 11px; fill: var(--text-secondary); font-weight: 500; }

.overview-status-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 9px 190px 9px 16px;
  background: var(--bg-card);
  border-top: 1px solid var(--border);
  font-size: 13px;
  color: var(--text-secondary);
}
.osb-left {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  font-variant-numeric: tabular-nums;
}
.osb-left strong { color: var(--text-primary); }
.osb-free { color: var(--brand); font-weight: 700; }
.osb-right { font-size: 12px; color: var(--text-muted); }
@media (max-width: 720px) {
  .overview-status-bar { padding-right: 16px; }
}
[data-hall] { border: 0; border-radius: 0; box-shadow: none; height: 100%; background: transparent; }
[data-hall] .plan-canvas-shell { height: 100%; overflow: hidden; background: transparent; }
[data-hall] .building-svg { width: 100%; height: 100%; min-width: 0; max-height: none; }
[data-hall] .plan-ground { fill: transparent; }
[data-hall] .wall-ext { stroke: var(--text-secondary); stroke-width: 4; }
[data-hall] .room-zone { cursor: default; }
[data-hall] .room-zone:hover .zone-floor { fill: var(--bg-card); }
[data-hall] .zone-wall { stroke: color-mix(in srgb, var(--text-secondary) 55%, var(--border-strong)); stroke-width: 2.5; }
[data-hall] .plaque-title, [data-hall] .plaque-free { font-size: 15px; }
[data-hall] .plaque-meta { fill: var(--text-secondary); font-size: 12px; }
[data-hall] .plaque-title { font-size: 14px; }
[data-hall] .plaque-free { font-size: 14px; }
[data-hall] .mini-desk { stroke-width: 1.5; transition: fill .25s; }
[data-hall] .mini-desk.free { fill: var(--bg-hover); stroke: color-mix(in srgb, var(--text-secondary) 45%, var(--border-strong)); }
[data-hall] .mini-desk.used { fill: var(--brand); stroke: var(--brand); }
[data-hall] .mini-desk.away { fill: var(--warn); stroke: var(--warn); }
[data-hall] .mini-desk.waiting { fill: var(--mine-soft); stroke: var(--mine); stroke-dasharray: 5 2; }
[data-hall] .mini-desk.unknown { fill: var(--bg-muted); stroke: var(--border); }
[data-hall] .mini-desk.thermal { stroke: var(--border-strong); }
[data-hall] .mini-desk[data-changed] { stroke: var(--warn); stroke-width: 3; animation: seat-change .85s ease-out 2; }
@keyframes seat-change { from { stroke-width: 5; filter: drop-shadow(0 0 6px var(--warn)); } to { stroke-width: 2; filter: none; } }
.hall-gate { fill: var(--text-secondary); font-weight: 700; font-size: 15px; }
.desk-reader { animation: take-seat .75s ease-out; }
@keyframes take-seat { 0% { opacity: .15; filter: drop-shadow(0 0 8px var(--brand)); } 100% { opacity: 1; } }
</style>
