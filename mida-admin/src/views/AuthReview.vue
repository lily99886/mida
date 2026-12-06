<template>
  <section class="panel">
    <div class="panel-head">
      <div>
        <div class="panel-title">认证审核台</div>
        <div class="panel-desc">
          实名与学籍都先进入「待审批」：通过才升级等级、认证才生效；驳回必须填写原因，
          用户可在认证中心看到原因并修改重提，重提后回到待审批并清除旧原因。
        </div>
      </div>
      <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-select v-model="statusFilter" style="width: 150px" @change="onFilterChange">
          <el-option label="待人工" value="3" />
          <el-option label="已通过" value="1" />
          <el-option label="已驳回" value="2" />
          <el-option label="全部记录" value="all" />
        </el-select>
        <span class="muted">共 {{ total }} 条</span>
      </div>
      <div class="toolbar-right">
        <el-tag effect="plain" type="warning">审核动作幂等：非待人工不可再次审核</el-tag>
      </div>
    </div>

    <el-alert v-if="error" class="error-box" type="error" show-icon :closable="false" :title="error" />

    <el-table v-loading="loading" :data="rows" row-key="recordId" stripe>
      <el-table-column label="记录 ID" min-width="190">
        <template #default="{ row }"><span class="mono">{{ row.recordId }}</span></template>
      </el-table-column>
      <el-table-column label="用户 ID" min-width="190">
        <template #default="{ row }"><span class="mono">{{ row.userId }}</span></template>
      </el-table-column>
      <el-table-column label="认证类型" width="110">
        <template #default="{ row }">{{ authTypeText(row.authType) }}</template>
      </el-table-column>
      <el-table-column label="目标等级" width="95" align="center">
        <template #default="{ row }"><el-tag effect="plain">L{{ row.authLevel }}</el-tag></template>
      </el-table-column>
      <el-table-column label="材料摘要" min-width="150">
        <template #default="{ row }">{{ row.materialDigest || '—' }}</template>
      </el-table-column>
      <el-table-column label="提交时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="审批时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.auditTime) || '—' }}</template>
      </el-table-column>
      <el-table-column label="驳回原因" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.rejectReason || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="verifyTag(row.verifyResult).type" effect="plain">{{ verifyTag(row.verifyResult).text }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button link type="warning" :disabled="row.verifyResult !== 3" @click="openDetail(row)">审核</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="这个筛选条件下没有认证记录" :image-size="80" />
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
            <div class="panel-title">认证记录详情</div>
            <div class="panel-desc">核验材料和审核动作都在这处理</div>
          </div>
          <button class="side-close" type="button" @click="drawerVisible = false">×</button>
        </header>

        <div class="side-body">
          <template v-if="selected">
            <el-descriptions :column="1" border>
              <el-descriptions-item label="记录 ID"><span class="mono">{{ selected.recordId }}</span></el-descriptions-item>
              <el-descriptions-item label="用户 ID"><span class="mono">{{ selected.userId }}</span></el-descriptions-item>
              <el-descriptions-item label="认证类型">{{ authTypeText(selected.authType) }}</el-descriptions-item>
              <el-descriptions-item label="目标等级">L{{ selected.authLevel }}</el-descriptions-item>
              <el-descriptions-item label="核验渠道">{{ selected.verifyChannel || '—' }}</el-descriptions-item>
              <el-descriptions-item label="材料摘要">{{ selected.materialDigest || '—' }}</el-descriptions-item>
              <el-descriptions-item label="学籍报告号">{{ selected.reportNo || '—' }}</el-descriptions-item>
              <el-descriptions-item label="当前结论">
                <el-tag :type="verifyTag(selected.verifyResult).type" effect="plain">
                  {{ verifyTag(selected.verifyResult).text }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="提交时间">{{ formatDateTime(selected.createTime) }}</el-descriptions-item>
              <el-descriptions-item label="审批时间">{{ formatDateTime(selected.auditTime) || '—' }}</el-descriptions-item>
              <el-descriptions-item label="驳回原因">{{ selected.rejectReason || '—' }}</el-descriptions-item>
            </el-descriptions>

            <div v-if="selected.verifyResult === 3" class="review-form">
              <div class="panel-title" style="font-size: 14px; margin-bottom: 4px">人工审核</div>
              <div class="panel-desc" style="margin-bottom: 14px">
                学籍认证通过时，建议填写学校 ID；驳回必须写原因，用户会在认证中心看到它。
              </div>
              <el-form label-position="top">
                <el-form-item v-if="selected.authType === 2" label="学校 ID（可选）">
                  <el-input-number v-model="reviewForm.schoolId" :min="1" :controls="false" style="width: 100%" placeholder="例如 10001" />
                </el-form-item>
                <el-form-item label="驳回原因（驳回必填）">
                  <el-input
                    v-model="reviewForm.reason"
                    type="textarea"
                    :rows="3"
                    maxlength="200"
                    show-word-limit
                    placeholder="例如：学籍报告编号与姓名不一致，请重新提交"
                  />
                </el-form-item>
              </el-form>

              <div class="drawer-actions">
                <el-button type="danger" plain :loading="reviewing === 2" @click="submitReview(2)">驳回</el-button>
                <el-button type="primary" :loading="reviewing === 1" @click="submitReview(1)">通过并升级</el-button>
              </div>
            </div>
            <el-alert
              v-else
              type="info"
              show-icon
              :closable="false"
              title="该记录已经是终态，无需再次审核"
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
import { pageAuthRecords, reviewAuthRecord } from '@/api/admin'
import { formatDateTime } from '@/utils/format'

const loading = ref(false)
const error = ref('')
const rows = ref([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)
const statusFilter = ref('3')
const drawerVisible = ref(false)
const selected = ref(null)
const reviewing = ref(0)
const reviewForm = reactive({ schoolId: null, reason: '' })

function authTypeText(type) {
  return type === 2 ? '学籍认证' : '实名认证'
}

function verifyTag(result) {
  return {
    1: { text: '已通过', type: 'success' },
    2: { text: '已驳回', type: 'danger' },
    3: { text: '待人工', type: 'warning' }
  }[result] || { text: '未知', type: 'info' }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const params = { pageNo: pageNo.value, pageSize: pageSize.value }
    if (statusFilter.value !== 'all') params.verifyResult = Number(statusFilter.value)
    const data = await pageAuthRecords(params)
    rows.value = data.list || []
    total.value = data.total || 0
  } catch (e) {
    rows.value = []
    total.value = 0
    error.value = e?.status === 403 ? '当前账号没有认证审核权限（mate:auth-record:query）' : e?.message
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
  reviewForm.schoolId = null
  reviewForm.reason = ''
  drawerVisible.value = true
}

async function submitReview(action) {
  if (!selected.value || reviewing.value) return
  if (action === 2 && !reviewForm.reason.trim()) {
    ElMessage.warning('驳回请先写原因')
    return
  }
  const word = action === 1 ? '通过' : '驳回'
  const ok = await ElMessageBox.confirm(
    `确认${word}用户 ${selected.value.userId} 的${authTypeText(selected.value.authType)}记录？`,
    `${word}认证`,
    { type: action === 1 ? 'success' : 'warning' }
  ).then(() => true).catch(() => false)
  if (!ok) return

  reviewing.value = action
  try {
    await reviewAuthRecord({
      recordId: selected.value.recordId,
      action,
      reason: reviewForm.reason.trim() || undefined,
      schoolId: action === 1 && selected.value.authType === 2 && reviewForm.schoolId
        ? Number(reviewForm.schoolId)
        : undefined
    })
    ElMessage.success(`已${word}`)
    drawerVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '审核失败')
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

.drawer-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 8px;
}
</style>
