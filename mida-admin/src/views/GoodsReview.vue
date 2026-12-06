<template>
  <section class="panel">
    <div class="panel-head">
      <div>
        <div class="panel-title">闲置发布审批</div>
        <div class="panel-desc">
          用户发布闲置后进入「待审批」，审批通过前不对外展示、不能被下单；驳回必须填写原因，
          用户按原因修改重提后状态回到待审批并清除旧原因。
        </div>
      </div>
      <el-button :icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-select v-model="statusFilter" style="width: 160px" @change="onFilterChange">
          <el-option label="待审批" value="0" />
          <el-option label="已通过" value="1" />
          <el-option label="已驳回" value="2" />
          <el-option label="全部" value="all" />
        </el-select>
        <span class="muted">共 {{ total }} 条</span>
      </div>
      <div class="toolbar-right">
        <el-tag effect="plain" type="warning">通过后才对外可见</el-tag>
      </div>
    </div>

    <el-alert v-if="error" class="error-box" type="error" show-icon :closable="false" :title="error" />

    <el-table v-loading="loading" :data="rows" row-key="goodsId" stripe>
      <el-table-column label="商品 ID" min-width="180">
        <template #default="{ row }"><span class="mono">{{ row.goodsId }}</span></template>
      </el-table-column>
      <el-table-column label="标题" min-width="220" show-overflow-tooltip>
        <template #default="{ row }">{{ row.title }}</template>
      </el-table-column>
      <el-table-column label="卖家" min-width="180">
        <template #default="{ row }"><span class="mono">{{ row.sellerId }}</span></template>
      </el-table-column>
      <el-table-column label="价格" width="110">
        <template #default="{ row }">¥{{ row.price }}</template>
      </el-table-column>
      <el-table-column label="分类 / 成色" width="130">
        <template #default="{ row }">{{ row.category }} · {{ row.condition || '—' }}</template>
      </el-table-column>
      <el-table-column label="提交时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="审批时间" width="160">
        <template #default="{ row }">{{ formatDateTime(row.auditTime) || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="auditTag(row.auditStatus).type" effect="plain">{{ auditTag(row.auditStatus).text }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="驳回原因" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.rejectReason || '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button link type="warning" :disabled="row.auditStatus !== 0" @click="openDetail(row)">审批</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="这个筛选条件下没有闲置申请" :image-size="80" />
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
            <div class="panel-title">闲置申请详情</div>
            <div class="panel-desc">核对标题、描述与图片后再决定通过或驳回</div>
          </div>
          <button class="side-close" type="button" @click="drawerVisible = false">×</button>
        </header>

        <div class="side-body">
          <template v-if="selected">
            <el-descriptions :column="1" border>
              <el-descriptions-item label="商品 ID"><span class="mono">{{ selected.goodsId }}</span></el-descriptions-item>
              <el-descriptions-item label="卖家"><span class="mono">{{ selected.sellerId }}</span></el-descriptions-item>
              <el-descriptions-item label="标题">{{ selected.title }}</el-descriptions-item>
              <el-descriptions-item label="价格">¥{{ selected.price }}</el-descriptions-item>
              <el-descriptions-item label="分类 / 成色">
                {{ selected.category }} · {{ selected.condition || '—' }}
              </el-descriptions-item>
              <el-descriptions-item label="交易城市">{{ selected.cityCode || '—' }}</el-descriptions-item>
              <el-descriptions-item label="描述">{{ selected.description || '—' }}</el-descriptions-item>
              <el-descriptions-item label="图片">
                <div v-if="selected.images && selected.images.length" class="image-list">
                  <el-image
                    v-for="(url, index) in selected.images"
                    :key="index"
                    :src="url"
                    :preview-src-list="selected.images"
                    :initial-index="index"
                    fit="cover"
                    class="image-item"
                  />
                </div>
                <span v-else class="muted">无图片（纯文字卡）</span>
              </el-descriptions-item>
              <el-descriptions-item label="提交次数">{{ selected.submitCount || 1 }}</el-descriptions-item>
              <el-descriptions-item label="提交时间">{{ formatDateTime(selected.createTime) }}</el-descriptions-item>
              <el-descriptions-item label="当前状态">
                <el-tag :type="auditTag(selected.auditStatus).type" effect="plain">
                  {{ auditTag(selected.auditStatus).text }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="审批时间">{{ formatDateTime(selected.auditTime) || '—' }}</el-descriptions-item>
              <el-descriptions-item label="审批人">{{ selected.auditorName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="驳回原因">{{ selected.rejectReason || '—' }}</el-descriptions-item>
            </el-descriptions>

            <div v-if="selected.auditStatus === 0" class="review-form">
              <div class="panel-title" style="font-size: 14px; margin-bottom: 8px">审批动作</div>
              <el-form label-position="top">
                <el-form-item label="驳回原因（驳回必填）">
                  <el-input
                    v-model="reviewForm.reason"
                    type="textarea"
                    :rows="3"
                    maxlength="200"
                    show-word-limit
                    placeholder="例如：描述含联系方式，请改为站内沟通；或图片与标题不符"
                  />
                </el-form-item>
              </el-form>
              <div class="drawer-actions">
                <el-button type="danger" plain :loading="reviewing === 2" @click="submitReview(2)">驳回</el-button>
                <el-button type="primary" :loading="reviewing === 1" @click="submitReview(1)">通过并上架</el-button>
              </div>
            </div>
            <el-alert
              v-else
              type="info"
              show-icon
              :closable="false"
              title="该申请已是终态，等待用户修改重提后可再次审批"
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
import { pageGoodsReview, reviewGoods } from '@/api/admin'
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

function auditTag(status) {
  return {
    0: { text: '待审批', type: 'warning' },
    1: { text: '已通过', type: 'success' },
    2: { text: '已驳回', type: 'danger' }
  }[Number(status)] || { text: '未知', type: 'info' }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const params = { pageNo: pageNo.value, pageSize: pageSize.value }
    if (statusFilter.value !== 'all') params.auditStatus = Number(statusFilter.value)
    const data = await pageGoodsReview(params)
    rows.value = data.list || []
    total.value = data.total || 0
  } catch (e) {
    rows.value = []
    total.value = 0
    error.value = e?.status === 403 ? '当前账号没有闲置审核权限（mate:goods:query）' : e?.message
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

async function submitReview(action) {
  if (!selected.value || reviewing.value) return
  if (action === 2 && !reviewForm.reason.trim()) {
    ElMessage.warning('驳回必须填写原因，用户要按原因修改后重提')
    return
  }
  const word = action === 1 ? '通过' : '驳回'
  const ok = await ElMessageBox.confirm(
    action === 1
      ? `确认通过「${selected.value.title}」？通过后立即对外展示并可被下单。`
      : `确认驳回「${selected.value.title}」？驳回后用户需修改并重新提交。`,
    `${word}闲置`,
    { type: action === 1 ? 'success' : 'warning' }
  ).then(() => true).catch(() => false)
  if (!ok) return

  reviewing.value = action
  try {
    await reviewGoods({
      goodsId: selected.value.goodsId,
      action,
      reason: reviewForm.reason.trim() || undefined
    })
    ElMessage.success(`已${word}`)
    drawerVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '审批失败')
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

.image-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.image-item {
  width: 72px;
  height: 72px;
  border-radius: 8px;
  cursor: zoom-in;
}
</style>
