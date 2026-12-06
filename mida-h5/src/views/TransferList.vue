<template>
  <div class="page transfers">
    <van-nav-bar title="转账记录" left-arrow fixed placeholder @click-left="router.back()" />

    <van-tabs v-model:active="direction" @change="listRef?.refresh()">
      <van-tab title="全部" :name="0" />
      <van-tab title="转出" :name="1" />
      <van-tab title="转入" :name="2" />
    </van-tabs>

    <div class="section">
      <CursorList ref="listRef" :fetcher="fetchPage" row-key="transferNo" empty-text="还没有转账记录">
        <template #item="{ item }">
          <div class="card transfer-item">
            <div class="transfer-item__top">
              <span class="transfer-item__amount amount">¥{{ formatAmount(item.amount) }}</span>
              <van-tag :color="statusColor(item.status)" plain>{{ statusText(item.status) }}</van-tag>
            </div>
            <div class="transfer-item__meta">
              <span>{{ sceneText(item.scene) }}</span>
              <span class="muted">{{ item.transferNo }}</span>
            </div>
            <div v-if="item.remark" class="transfer-item__remark">{{ item.remark }}</div>
            <div class="transfer-item__foot">
              <span class="muted">{{ formatTime(item.createdAt || item.createTime) }}</span>
              <span class="muted">{{ item.direction === 2 ? '转入' : item.direction === 1 ? '转出' : '' }}</span>
            </div>
            <div v-if="Number(item.status) === 1" class="transfer-item__delay">
              延迟到账{{ item.delayUntil ? `，截止 ${formatTime(item.delayUntil)}` : '' }}
            </div>
            <div class="transfer-item__actions">
              <van-button
                v-if="isPayee(item) && Number(item.status) === 1"
                size="mini"
                type="primary"
                :loading="acting === item.transferNo"
                @click="onReceipt(item)"
              >
                确认收款
              </van-button>
              <van-button
                v-if="isPayer(item) && Number(item.status) === 1"
                size="mini"
                plain
                :loading="acting === item.transferNo"
                @click="onCancel(item)"
              >
                撤销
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
import { showDialog, showSuccessToast, showToast } from 'vant'
import CursorList from '@/components/CursorList.vue'
import { cancelTransfer, confirmReceipt, listTransfers } from '@/api/trade'
import { TRANSFER_SCENE_TEXT, TRANSFER_STATUS, TRANSFER_STATUS_COLOR, label as enumLabel } from '@/constants/enums'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()
const direction = ref(0)
const listRef = ref(null)
const acting = ref('')

function fetchPage({ cursor, size }) {
  return listTransfers({
    cursor,
    size,
    direction: direction.value ? direction.value : undefined
  })
}

function statusText(status) {
  return enumLabel(TRANSFER_STATUS, Number(status), '—')
}

function statusColor(status) {
  return TRANSFER_STATUS_COLOR[Number(status)] || '#86909c'
}

function sceneText(scene) {
  return enumLabel(TRANSFER_SCENE_TEXT, Number(scene), '转账')
}

function formatAmount(value) {
  return Number(value ?? 0).toFixed(2)
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : ''
}

function isPayee(item) {
  return String(item.payeeId || '') === String(userStore.userId || '')
}

function isPayer(item) {
  return String(item.payerId || '') === String(userStore.userId || '')
}

async function onReceipt(item) {
  acting.value = item.transferNo
  try {
    await confirmReceipt(item.transferNo)
    item.status = 2
    showSuccessToast('已确认收款')
  } catch (e) {
    showToast(e.message)
  } finally {
    acting.value = ''
  }
}

async function onCancel(item) {
  await showDialog({
    title: '撤销转账',
    message: '撤销后资金原路退回付款方，确认？',
    showCancelButton: true
  })
  acting.value = item.transferNo
  try {
    await cancelTransfer(item.transferNo)
    item.status = 3
    showSuccessToast('已撤销')
  } catch (e) {
    showToast(e.message)
  } finally {
    acting.value = ''
  }
}
</script>

<style scoped>
.transfer-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.transfer-item__amount {
  font-size: 20px;
  font-weight: 700;
}

.transfer-item__meta {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  margin-top: 6px;
  font-size: 12px;
}

.transfer-item__remark {
  margin-top: 6px;
  font-size: 13px;
  color: #4e5969;
  word-break: break-all;
}

.transfer-item__foot {
  display: flex;
  justify-content: space-between;
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed #e5e6eb;
}

.transfer-item__delay {
  margin-top: 8px;
  font-size: 12px;
  color: #ff7d00;
}

.transfer-item__actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 10px;
}
</style>
