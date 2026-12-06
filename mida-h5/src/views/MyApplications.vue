<template>
  <div class="page my-applications">
    <van-nav-bar title="我的申请" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="section">
      <van-tabs v-model:active="tab" sticky offset-top="46" @change="refreshKey += 1">
        <van-tab v-for="item in tabs" :key="item.name" :title="item.title" :name="item.name" />
      </van-tabs>

      <div class="apply-hint muted">
        闲置发布、实名认证与举报都走人工审批：待审批期间不对外展示、认证不生效、举报不处置；
        被驳回后可修改重新提交，状态会回到「审批中」并清除旧原因。
      </div>

      <CursorList
        :key="refreshKey + tab"
        ref="listRef"
        :fetcher="fetchPage"
        row-key="id"
        empty-text="还没有提交过申请"
      >
        <template #item="{ item }">
          <div class="card apply-card">
            <div class="apply-card__head">
              <div class="apply-card__tags">
                <van-tag type="primary" plain>{{ bizTypeText(item.bizType) }}</van-tag>
                <van-tag :type="statusTag(item.status).type" plain>{{ statusTag(item.status).text }}</van-tag>
              </div>
              <span class="muted">{{ shortTime(item.createTime) }}</span>
            </div>
            <div class="apply-card__title">{{ item.title || '（无标题）' }}</div>
            <div v-if="item.detail" class="muted apply-card__detail">{{ item.detail }}</div>

            <div class="apply-card__meta">
              <span>提交时间 {{ shortTime(item.createTime) }}</span>
              <span v-if="item.submitCount > 1">第 {{ item.submitCount }} 次提交</span>
              <span v-if="item.auditTime">审批时间 {{ shortTime(item.auditTime) }}</span>
            </div>

            <div v-if="Number(item.status) === 2 && item.rejectReason" class="apply-card__reject">
              驳回原因：{{ item.rejectReason }}
            </div>
            <div v-else-if="Number(item.status) === 0" class="muted apply-card__pending">
              审批通过前，相关功能不会生效；需要补充材料可以撤回修改后重新提交。
            </div>

            <div v-if="Number(item.status) === 2" class="apply-card__actions">
              <van-button size="small" type="primary" plain round @click="onResubmit(item)">
                {{ item.bizType === 'goods' ? '修改并重新提交' : '重新提交' }}
              </van-button>
            </div>
          </div>
        </template>
      </CursorList>
    </div>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import CursorList from '@/components/CursorList.vue'
import { listMyAuditTasks } from '@/api/audit'

const router = useRouter()
const tab = ref('all')
const refreshKey = ref(0)
const listRef = ref(null)

const tabs = [
  { name: 'all', title: '全部' },
  { name: 'goods', title: '闲置' },
  { name: 'auth', title: '认证' },
  { name: 'report', title: '举报' }
]

function bizTypeText(type) {
  return { goods: '闲置发布', auth: '实名认证', report: '举报' }[type] || type
}

function statusTag(status) {
  return {
    0: { text: '审批中', type: 'warning' },
    1: { text: '已通过', type: 'success' },
    2: { text: '已驳回', type: 'danger' }
  }[Number(status)] || { text: '未知', type: 'default' }
}

function shortTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

async function fetchPage({ cursor, size } = {}) {
  return listMyAuditTasks({
    cursor,
    size,
    bizType: tab.value === 'all' ? undefined : tab.value
  })
}

/**
 * 驳回后重提：闲置走发布页的编辑模式（同一件商品，改完回到待审批）；
 * 认证回认证中心按类型重填；举报本身不可改，回目标页面重新举报。
 */
function onResubmit(item) {
  if (item.bizType === 'goods') {
    router.push(`/market/publish?edit=${item.bizId}`)
    return
  }
  if (item.bizType === 'auth') {
    router.push({ path: '/auth', query: { from: '/my/applications' } })
    return
  }
  router.push('/security')
}
</script>

<style scoped>
.section {
  padding-top: 10px;
}

.apply-hint {
  margin: 10px 4px 2px;
  font-size: 12px;
  line-height: 1.6;
}

.apply-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
}

.apply-card__tags {
  display: flex;
  gap: 6px;
}

.apply-card__title {
  margin-top: 8px;
  font-size: 15px;
  font-weight: 600;
}

.apply-card__detail {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
}

.apply-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 8px;
  font-size: 12px;
  color: var(--mida-text-2, #86909c);
}

.apply-card__reject {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff1f0;
  color: #cf1322;
  font-size: 12px;
  line-height: 1.6;
}

.apply-card__pending {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.6;
}

.apply-card__actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
</style>
