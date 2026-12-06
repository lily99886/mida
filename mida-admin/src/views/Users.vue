<template>
  <div>
    <section class="panel">
      <div class="panel-head">
        <div>
          <div class="panel-title">平台用户</div>
          <div class="panel-desc">
            真实用户分页（昵称模糊 / 用户 ID 精确）。点「查看」可以看到资料、封禁状态、处置记录和风险事件。
          </div>
        </div>
        <div class="head-actions">
          <el-input
            v-model="keyword"
            clearable
            placeholder="昵称或用户 ID"
            style="width: 240px"
            @keyup.enter="reload"
            @clear="reload"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :loading="loadingUsers" @click="reload">查询</el-button>
        </div>
      </div>

      <el-alert v-if="error" class="error-box" type="error" show-icon :closable="false" :title="error" />

      <el-table v-loading="loadingUsers" :data="users" row-key="userId" size="small" stripe @row-click="openDetail">
        <el-table-column label="用户 ID" min-width="180">
          <template #default="{ row }"><span class="mono">{{ row.userId }}</span></template>
        </el-table-column>
        <el-table-column label="昵称" min-width="120">
          <template #default="{ row }">{{ row.nickname || '未设置' }}</template>
        </el-table-column>
        <el-table-column label="等级" width="70" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">L{{ row.authLevel || 1 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="信用分" width="80" align="center">
          <template #default="{ row }">{{ row.creditScore ?? 0 }}</template>
        </el-table-column>
        <el-table-column label="最近认证" width="150">
          <template #default="{ row }">{{ row.lastAuthTime ? formatDateTime(row.lastAuthTime) : '未认证' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.blocked" size="small" type="danger" effect="plain">{{ blockTypeText(row.blockType) }}</el-tag>
            <el-tag v-else size="small" type="success" effect="plain">正常</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="注册时间" width="150">
          <template #default="{ row }">{{ formatDateTime(row.registerTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openDetail(row)">查看</el-button>
            <el-button v-if="row.blocked" link type="success" @click.stop="unblock(row.userId)">解封</el-button>
            <el-button v-else link type="danger" @click.stop="openBlacklistFor(row.userId)">封禁</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有匹配的用户" :image-size="70" />
        </template>
      </el-table>

      <div class="pager">
        <span class="muted">共 {{ total }} 位用户</span>
        <el-pagination
          v-model:current-page="pageNo"
          v-model:page-size="pageSize"
          layout="prev, pager, next, sizes"
          :page-sizes="[10, 20, 50]"
          :total="total"
          @current-change="loadUsers"
          @size-change="reload"
        />
      </div>
    </section>

    <!-- 用户详情抽屉：资料 + 封禁状态 + 处置记录 + 风险事件 -->
    <el-drawer v-model="detailVisible" :title="detail ? `用户 ${detail.userId}` : '用户详情'" size="620px">
      <div v-if="detail" v-loading="loadingDetail" class="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="用户 ID"><span class="mono">{{ detail.userId }}</span></el-descriptions-item>
          <el-descriptions-item label="昵称">{{ detail.nickname || '未设置' }}</el-descriptions-item>
          <el-descriptions-item label="认证等级">L{{ detail.authLevel || 1 }}</el-descriptions-item>
          <el-descriptions-item label="信用分">{{ detail.creditScore ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="学校">{{ detail.schoolId ? `学校 ${detail.schoolId}` : '未填写' }}</el-descriptions-item>
          <el-descriptions-item label="手机">{{ detail.phoneBound ? '已绑定' : '未绑定' }}</el-descriptions-item>
          <el-descriptions-item label="注册时间">{{ formatDateTime(detail.registerTime) }}</el-descriptions-item>
          <el-descriptions-item label="最近认证">
            {{ detail.lastAuthTime ? `${detail.lastAuthType || '实名认证'} · ${formatDateTime(detail.lastAuthTime)}` : '暂无' }}
          </el-descriptions-item>
        </el-descriptions>

        <el-alert
          v-if="detail.blocked"
          class="block-alert"
          type="error"
          show-icon
          :closable="false"
          :title="`当前${blockTypeText(detail.blockType)}：${detail.blockReason || '未填写原因'}`"
          :description="`操作人 ${detail.blockedBy || '未知'} · ${formatDateTime(detail.blockedAt)}`"
        />
        <el-alert
          v-else
          class="block-alert"
          type="success"
          show-icon
          :closable="false"
          title="当前状态正常，无生效中的封禁"
        />

        <div class="detail-actions">
          <el-button v-if="detail.blocked" type="success" plain :loading="acting" @click="unblock(detail.userId)">
            解除封禁
          </el-button>
          <el-button v-else type="danger" plain @click="openBlacklistFor(detail.userId)">封禁该用户</el-button>
          <el-button :icon="Refresh" :loading="loadingDetail" @click="reloadDetail">刷新</el-button>
        </div>

        <div class="detail-section">
          <div class="panel-title">管理员处置记录</div>
          <div class="panel-desc">每次封禁 / 解封都会留一条流水，解封后也不会丢。</div>
          <el-empty v-if="!dispositions.length" description="还没有处置记录" :image-size="60" />
          <el-table v-else :data="dispositions" size="small" row-key="id">
            <el-table-column label="时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
            <el-table-column label="动作" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="actionTag(row.action).type" effect="plain">{{ actionTag(row.action).text }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作人" width="120">
              <template #default="{ row }">{{ row.operatorName || '系统' }}</template>
            </el-table-column>
            <el-table-column label="原因" min-width="160" show-overflow-tooltip>
              <template #default="{ row }">{{ row.reason || '—' }}</template>
            </el-table-column>
          </el-table>
        </div>

        <div class="detail-section">
          <div class="panel-title">风险事件（{{ detail.riskEventCount || 0 }} 条）</div>
          <el-empty v-if="!events.length" description="该用户暂无风险事件" :image-size="60" />
          <el-table v-else :data="events" size="small" row-key="eventId">
            <el-table-column label="事件类型" width="110">
              <template #default="{ row }">{{ row.eventType }}</template>
            </el-table-column>
            <el-table-column label="命中规则" width="90" align="center">
              <template #default="{ row }">#{{ row.ruleId }}</template>
            </el-table-column>
            <el-table-column label="评分" width="70" align="center">
              <template #default="{ row }">{{ row.score }}</template>
            </el-table-column>
            <el-table-column label="建议" width="90">
              <template #default="{ row }">
                <el-tag size="small" :type="adviceTag(row.advice).type" effect="plain">{{ adviceTag(row.advice).text }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="时间" width="160">
              <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
            </el-table-column>
          </el-table>
        </div>
      </div>
    </el-drawer>

    <!-- 风险评分试算 -->
    <section class="panel">
      <div class="panel-head">
        <div>
          <div class="panel-title">风险评分试算</div>
          <div class="panel-desc">命中黑名单→冻结；金额超过 200→延迟到账；其余放行。试算会写一条风险事件。</div>
        </div>
      </div>

      <el-form label-position="top" class="score-form">
        <el-form-item label="用户 ID">
          <el-input :model-value="userId" placeholder="先在表格里选一个用户" />
        </el-form-item>
        <el-form-item label="转账金额（元）">
          <el-input-number v-model="amount" :min="0" :precision="2" style="width: 100%" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" plain :loading="scoring" :disabled="!userId" @click="runScore">试算风险</el-button>
        </el-form-item>
      </el-form>

      <el-alert
        v-if="scoreResult"
        :type="scoreResult.riskLevel === 2 ? 'error' : scoreResult.riskLevel === 1 ? 'warning' : 'success'"
        :title="`风险等级 ${scoreResult.riskLevel} · ${adviceText(scoreResult.advice)}`"
        show-icon
        :closable="false"
      />
    </section>

    <teleport to="body">
      <div v-if="blacklistVisible" class="modal-mask" @click.self="blacklistVisible = false">
        <div class="modal-card">
          <header class="modal-head">
            <div>
              <div class="panel-title">拉黑 / 封禁用户</div>
              <div class="panel-desc">封禁后该用户登录和交易都会被风控拦截；处置记录可在「查看」里回看</div>
            </div>
            <button class="side-close" type="button" @click="blacklistVisible = false">×</button>
          </header>

          <div class="modal-body">
            <el-form label-position="top">
              <el-form-item label="用户 ID">
                <el-input :model-value="userId" disabled />
              </el-form-item>
              <el-form-item label="处置类型">
                <el-select v-model="blacklistForm.type" style="width: 100%">
                  <el-option label="账号封禁（默认）" :value="3" />
                  <el-option label="限制发言" :value="1" />
                  <el-option label="限制交易" :value="2" />
                </el-select>
              </el-form-item>
              <el-form-item label="原因">
                <el-input v-model="blacklistForm.reason" type="textarea" :rows="3" maxlength="100" show-word-limit placeholder="例如：举报查实，骚扰多名用户" />
              </el-form-item>
            </el-form>
          </div>

          <footer class="modal-foot">
            <el-button @click="blacklistVisible = false">取消</el-button>
            <el-button type="danger" :loading="blacklisting" @click="submitBlacklist">确认拉黑</el-button>
          </footer>
        </div>
      </div>
    </teleport>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import {
  pageUsers,
  getUserDetail,
  listDispositions,
  addBlacklist,
  removeBlacklist,
  listRiskEvents,
  scoreRisk
} from '@/api/admin'
import { formatDateTime } from '@/utils/format'

const keyword = ref('')
const users = ref([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)
const loadingUsers = ref(false)
const error = ref('')

const userId = ref('')
const amount = ref(0)
const scoring = ref(false)
const scoreResult = ref(null)

const detailVisible = ref(false)
const loadingDetail = ref(false)
const detail = ref(null)
const events = ref([])
const dispositions = ref([])
const acting = ref(false)

const blacklistVisible = ref(false)
const blacklisting = ref(false)
const blacklistForm = reactive({ type: 3, reason: '' })

function adviceText(advice) {
  return { 0: '放行', 1: '延迟到账', 2: '冻结 / 拦截' }[advice] || `建议 #${advice}`
}

function adviceTag(advice) {
  return (
    { 0: { text: '放行', type: 'success' }, 1: { text: '延迟', type: 'warning' }, 2: { text: '冻结', type: 'danger' } }[advice] || {
      text: '未知',
      type: 'info'
    }
  )
}

function blockTypeText(type) {
  return { 1: '限制发言', 2: '限制交易', 3: '已封禁' }[type] || '已封禁'
}

function actionTag(action) {
  return (
    {
      1: { text: '封禁', type: 'danger' },
      2: { text: '解封', type: 'success' },
      3: { text: '限制发言', type: 'warning' },
      4: { text: '限制交易', type: 'warning' }
    }[action] || { text: `动作 ${action}`, type: 'info' }
  )
}

async function loadUsers() {
  loadingUsers.value = true
  error.value = ''
  try {
    const data = await pageUsers({
      pageNo: pageNo.value,
      pageSize: pageSize.value,
      keyword: keyword.value.trim() || undefined
    })
    users.value = data?.list || []
    total.value = Number(data?.total || 0)
  } catch (e) {
    users.value = []
    total.value = 0
    error.value = e?.message || '用户列表加载失败'
  } finally {
    loadingUsers.value = false
  }
}

function reload() {
  pageNo.value = 1
  loadUsers()
}

async function openDetail(row) {
  userId.value = String(row.userId)
  scoreResult.value = null
  detailVisible.value = true
  await reloadDetail()
}

async function reloadDetail() {
  if (!userId.value) return
  loadingDetail.value = true
  error.value = ''
  try {
    const [info, dispositionPage, eventList] = await Promise.all([
      getUserDetail(userId.value),
      listDispositions({ userId: userId.value, pageNo: 1, pageSize: 50 }).catch(() => ({ list: [] })),
      listRiskEvents(userId.value).catch(() => [])
    ])
    detail.value = info
    dispositions.value = dispositionPage?.list || []
    events.value = Array.isArray(eventList) ? eventList : []
  } catch (e) {
    detail.value = null
    error.value = e?.message || '用户详情加载失败'
  } finally {
    loadingDetail.value = false
  }
}

function openBlacklistFor(id) {
  userId.value = String(id)
  blacklistForm.type = 3
  blacklistForm.reason = ''
  blacklistVisible.value = true
}

async function submitBlacklist() {
  if (blacklisting.value) return
  if (!blacklistForm.reason.trim()) {
    ElMessage.warning('请写拉黑原因')
    return
  }
  blacklisting.value = true
  try {
    await addBlacklist({
      userId: userId.value,
      type: blacklistForm.type,
      reason: blacklistForm.reason.trim()
    })
    ElMessage.success('已提交，处置记录已写入')
    blacklistVisible.value = false
    await Promise.all([loadUsers(), detailVisible.value ? reloadDetail() : Promise.resolve()])
  } catch (e) {
    ElMessage.error(e?.message || '拉黑失败')
  } finally {
    blacklisting.value = false
  }
}

async function unblock(id) {
  const target = String(id || userId.value)
  if (!target) return
  const ok = await ElMessageBox.confirm(`确认解除用户 ${target} 的封禁？`, '解除封禁', { type: 'warning' })
    .then(() => true)
    .catch(() => false)
  if (!ok) return

  acting.value = true
  try {
    await removeBlacklist(target)
    ElMessage.success('已解除封禁')
    await Promise.all([loadUsers(), detailVisible.value ? reloadDetail() : Promise.resolve()])
  } catch (e) {
    ElMessage.error(e?.message || '解除失败')
  } finally {
    acting.value = false
  }
}

async function runScore() {
  if (!userId.value || scoring.value) return
  scoring.value = true
  try {
    scoreResult.value = await scoreRisk({
      userId: userId.value,
      scene: 1,
      amount: Number(amount.value || 0)
    })
    ElMessage.success('试算完成')
    if (detailVisible.value) await reloadDetail()
  } catch (e) {
    scoreResult.value = null
    ElMessage.error(e?.message || '风险试算失败')
  } finally {
    scoring.value = false
  }
}

onMounted(loadUsers)
</script>

<style scoped>
.head-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.pager {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 12px;
}

.detail {
  padding-right: 4px;
}

.block-alert {
  margin: 14px 0;
}

.detail-actions {
  display: flex;
  gap: 8px;
  margin-bottom: 18px;
}

.detail-section {
  margin-top: 20px;
}

.detail-section .panel-desc {
  margin-bottom: 10px;
}

.score-form {
  max-width: 420px;
}

.error-box {
  margin-bottom: 12px;
}
</style>
