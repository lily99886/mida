<template>
  <section class="panel">
    <div class="panel-head">
      <div>
        <div class="panel-title">举报工单</div>
        <div class="panel-desc">
          举报提交后进入「待审批」：审批通过才处置（用户拉黑 / 内容下架 / 扣信用分），
          驳回必须填写原因，举报人可在「我的申请」里看到审批状态与原因。
        </div>
      </div>
      <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-select v-model="statusFilter" style="width: 150px" @change="onFilterChange">
          <el-option label="待受理" value="0" />
          <el-option label="处理中" value="1" />
          <el-option label="已处置" value="2" />
          <el-option label="已驳回" value="3" />
          <el-option label="全部工单" value="all" />
        </el-select>
        <span class="muted">共 {{ total }} 条</span>
      </div>
      <div class="toolbar-right">
        <el-tag effect="plain" type="warning">举报查实 → 自动拉黑用户</el-tag>
      </div>
    </div>

    <el-alert v-if="error" class="error-box" type="error" show-icon :closable="false" :title="error" />

    <el-table v-loading="loading" :data="rows" row-key="reportId" stripe>
      <el-table-column label="工单 ID" min-width="190">
        <template #default="{ row }"><span class="mono">{{ row.reportId }}</span></template>
      </el-table-column>
      <el-table-column label="举报人" min-width="180">
        <template #default="{ row }"><span class="mono">{{ row.reporterId }}</span></template>
      </el-table-column>
      <el-table-column label="举报对象" min-width="130">
        <template #default="{ row }">
          {{ targetTypeText(row.targetType) }}
          <div class="mono muted">#{{ row.targetId }}</div>
        </template>
      </el-table-column>
      <el-table-column label="理由" min-width="170">
        <template #default="{ row }">{{ reasonText(row.targetType, row.reason) }}</template>
      </el-table-column>
      <el-table-column label="证据" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">{{ row.evidenceRef || '—' }}</template>
      </el-table-column>
      <el-table-column label="截止时间" width="160">
        <template #default="{ row }">
          <span :class="{ overdue: isOverdue(row) }">{{ formatDateTime(row.deadlineAt) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="审批时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.auditTime) || '—' }}</template>
      </el-table-column>
      <el-table-column label="驳回原因" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">{{ row.rejectReason || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="reportTag(row.status).type" effect="plain">{{ reportTag(row.status).text }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button
            link
            type="warning"
            :disabled="row.status === 2 || row.status === 3"
            @click="openDetail(row)"
          >
            处置
          </el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="这个筛选条件下没有举报工单" :image-size="80" />
      </template>
    </el-table>

    <div class="pagination">
      <el-pagination
        v-model:current-page="pageNo"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="load"
        @size-change="onSizeChange"
      />
    </div>

  </section>

  <teleport to="body">
    <div v-if="drawerVisible" class="side-mask" @click.self="drawerVisible = false">
      <aside class="side-panel">
        <header class="side-head">
          <div>
            <div class="panel-title">举报工单详情</div>
            <div class="panel-desc">核查对象、证据和 SLA 后再处置</div>
          </div>
          <button class="side-close" type="button" @click="drawerVisible = false">×</button>
        </header>

        <div class="side-body">
          <template v-if="selected">
            <el-descriptions :column="1" border>
              <el-descriptions-item label="工单 ID"><span class="mono">{{ selected.reportId }}</span></el-descriptions-item>
              <el-descriptions-item label="举报人"><span class="mono">{{ selected.reporterId }}</span></el-descriptions-item>
              <el-descriptions-item label="举报对象">{{ targetTypeText(selected.targetType) }}</el-descriptions-item>
              <el-descriptions-item label="对象 ID"><span class="mono">{{ selected.targetId }}</span></el-descriptions-item>
              <el-descriptions-item label="举报理由">{{ reasonText(selected.targetType, selected.reason) }}</el-descriptions-item>
              <el-descriptions-item label="证据引用">{{ selected.evidenceRef || '—' }}</el-descriptions-item>
              <el-descriptions-item label="提交时间">{{ formatDateTime(selected.createTime) }}</el-descriptions-item>
              <el-descriptions-item label="截止时间">
                <span :class="{ overdue: isOverdue(selected) }">{{ formatDateTime(selected.deadlineAt) }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="当前状态">
                <el-tag :type="reportTag(selected.status).type" effect="plain">{{ reportTag(selected.status).text }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="审批时间">{{ formatDateTime(selected.auditTime) || '—' }}</el-descriptions-item>
              <el-descriptions-item label="驳回原因">{{ selected.rejectReason || '—' }}</el-descriptions-item>
            </el-descriptions>

            <div v-if="selected.status !== 2 && selected.status !== 3" class="review-form">
              <div class="panel-title" style="font-size: 14px; margin-bottom: 8px">审批动作</div>
              <el-form label-position="top">
                <el-form-item label="驳回原因（驳回必填）">
                  <el-input
                    v-model="reviewForm.reason"
                    type="textarea"
                    :rows="3"
                    maxlength="200"
                    show-word-limit
                    placeholder="例如：证据不足，无法确认违规；或举报对象与描述不符"
                  />
                </el-form-item>
              </el-form>
              <div class="drawer-actions">
                <el-button type="danger" plain :loading="reviewing === 2" @click="review(2)">驳回举报</el-button>
                <el-button type="primary" :loading="reviewing === 1" @click="review(1)">通过并处置</el-button>
              </div>
            </div>
            <el-alert
              v-else
              type="info"
              show-icon
              :closable="false"
              title="该工单已是终态，不需要再次处理"
              style="margin-top: 18px"
            />
          </template>
        </div>
      </aside>
    </div>
  </teleport>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { pageReports, reviewReport } from '@/api/admin'
import { formatDateTime } from '@/utils/format'

const loading = ref(false)
const error = ref('')
const rows = ref([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)
const statusFilter = ref('0')
const drawerVisible = ref(false)
const selected = ref(null)
const reviewing = ref(0)
const reviewForm = reactive({ reason: '' })

function targetTypeText(type) {
  return { 1: '用户', 2: '需求/动态', 3: '会话', 4: '转账', 5: '二手商品' }[type] || '其他'
}

function reasonText(type, reason) {
  const maps = {
    1: ['骚扰、辱骂或威胁', '虚假身份或冒充他人', '诱导私下交易、诈骗', '其他违规行为'],
    2: ['虚假活动信息', '内容低俗或违规', '诱导线下交易', '其他违规内容']
  }
  return maps[type]?.[reason - 1] || `理由 #${reason}`
}

function reportTag(status) {
  return {
    0: { text: '待受理', type: 'warning' },
    1: { text: '处理中', type: 'primary' },
    2: { text: '已处置', type: 'success' },
    3: { text: '已驳回', type: 'info' }
  }[status] || { text: '未知', type: 'info' }
}

function isOverdue(row) {
  if (!row?.deadlineAt || row.status === 2 || row.status === 3) return false
  const date = new Date(String(row.deadlineAt).replace(/-/g, '/'))
  return !Number.isNaN(date.getTime()) && date.getTime() < Date.now()
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const params = { pageNo: pageNo.value, pageSize: pageSize.value }
    if (statusFilter.value !== 'all') params.status = Number(statusFilter.value)
    const data = await pageReports(params)
    rows.value = data.list || []
    total.value = data.total || 0
  } catch (e) {
    rows.value = []
    total.value = 0
    error.value = e?.status === 403 ? '当前账号没有举报工单权限（mate:risk:query）' : e?.message
  } finally {
    loading.value = false
  }
}

function onFilterChange() {
  pageNo.value = 1
  load()
}

function onSizeChange() {
  pageNo.value = 1
  load()
}

function openDetail(row) {
  selected.value = row
  reviewForm.reason = ''
  drawerVisible.value = true
}

async function review(action) {
  if (!selected.value || reviewing.value) return
  if (action === 2 && !reviewForm.reason.trim()) {
    ElMessage.warning('驳回必须填写原因，举报人会在「我的申请」里看到')
    return
  }
  const word = action === 1 ? '查实处置' : '驳回'
  const tip = action === 1 && selected.value.targetType === 1
    ? '该举报对象是用户，处置后会自动拉黑该用户。'
    : `确认${word}工单 #${selected.value.reportId}？`
  const ok = await ElMessageBox.confirm(tip, `${word}举报`, {
    type: action === 1 ? 'warning' : 'info'
  }).then(() => true).catch(() => false)
  if (!ok) return

  reviewing.value = action
  try {
    await reviewReport({
      reportId: selected.value.reportId,
      action,
      reason: reviewForm.reason.trim() || undefined
    })
    ElMessage.success(`已${word}`)
    drawerVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '工单处置失败')
  } finally {
    reviewing.value = 0
  }
}

onMounted(load)
</script>

<style scoped>
.review-form {
  margin-top: 22px;
  padding-top: 18px;
  border-top: 1px solid var(--line);
}

.overdue {
  color: var(--danger);
  font-weight: 600;
}

.drawer-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 22px;
  padding-top: 18px;
  border-top: 1px solid var(--line);
}
</style>
