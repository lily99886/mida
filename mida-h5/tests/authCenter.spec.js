import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

/**
 * 认证中心的"已实名成功 → 更改实名"闭环是用户直接看得见的部分：
 * 之前 /auth/identity 漏了混合模式映射，真实账号明明已实名，页面却一直显示「未认证」+ 空表单。
 * 这里用真实组件 + Mock 接口，把三种状态（已实名 / 审核中 / 未认证）和「更改实名」入口钉住。
 */

vi.mock('vue-router', () => ({
  useRouter: () => ({ back: vi.fn(), push: vi.fn(), replace: vi.fn() })
}))

vi.mock('@/api/auth', () => ({
  getIdentityStatus: vi.fn(),
  listVerifications: vi.fn(),
  submitVerification: vi.fn()
}))

vi.mock('@/stores/user', () => ({
  useUserStore: () => ({
    profile: { nickname: '林晚', avatarUrl: '', benefits: {} },
    authLevel: 2,
    fetchProfile: vi.fn().mockResolvedValue({})
  })
}))

const stubs = {
  'van-nav-bar': true,
  'van-icon': true,
  UserAvatar: true,
  'van-tag': { template: '<span class="tag"><slot /></span>' },
  'van-cell': {
    props: ['title', 'value'],
    template: '<div class="cell">{{ title }} {{ value }}</div>'
  },
  'van-field': {
    props: ['modelValue', 'label'],
    template: '<input class="field" :data-label="label" />'
  },
  'van-button': { template: '<button class="btn"><slot /></button>' }
}

let identity
let records

async function mountPage() {
  const AuthCenter = (await import('@/views/AuthCenter.vue')).default
  const wrapper = mount(AuthCenter, { global: { stubs } })
  await flushPromises()
  return wrapper
}

beforeEach(() => {
  setActivePinia(createPinia())
  vi.resetModules()
  identity = {
    verified: true,
    realNameMask: '张*',
    idCardMask: '513401********1234',
    verifiedAt: '2026-12-06T15:02:32',
    expireAt: null,
    pendingChange: false,
    pendingRecordId: null
  }
  records = [{ recordId: '9002', authType: 1, verifyResult: 1, realNameMask: '张*', createTime: '2026-12-06 15:02:32' }]

  vi.doMock('@/api/auth', () => ({
    getIdentityStatus: vi.fn().mockImplementation(() => Promise.resolve(identity)),
    listVerifications: vi.fn().mockImplementation(() => Promise.resolve({ list: records, hasMore: false })),
    submitVerification: vi.fn()
  }))
})

describe('认证中心实名状态', () => {
  it('已实名时显示「已实名成功」+ 脱敏要素 + 「更改实名」入口', async () => {
    const wrapper = await mountPage()
    const text = wrapper.text()
    expect(text).toContain('已实名成功')
    expect(text).toContain('更改实名')
    expect(text).toContain('张*')
    expect(text).toContain('513401********1234')
    // 已实名后不应再挂一个空白的实名提交表单（学籍报告输入框不算）
    expect(wrapper.findAll('input.field[data-label="姓名"]')).toHaveLength(0)
  })

  it('点「更改实名」才展开表单，形成"提交 → 人工审核"闭环', async () => {
    const wrapper = await mountPage()
    await wrapper.find('.auth-page__link').trigger('click')
    expect(wrapper.findAll('input.field[data-label="姓名"]')).toHaveLength(1)
    expect(wrapper.findAll('input.field[data-label="身份证号"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('提交变更，等待审核')
    expect(wrapper.text()).toContain('取消修改')
  })

  it('变更审核中只显示状态，不再让人重复提交', async () => {
    identity.pendingChange = true
    identity.pendingRecordId = '9003'
    const wrapper = await mountPage()
    expect(wrapper.text()).toContain('审批中')
    expect(wrapper.text()).toContain('正在人工审批')
    // 入口保留但点了不发请求（不会叠出第二条待审记录）
    await wrapper.find('.auth-page__link').trigger('click')
    expect(wrapper.findAll('input.field[data-label="姓名"]')).toHaveLength(0)
  })

  it('实名被驳回时展示原因，并允许修改后重新提交', async () => {
    identity = {
      verified: false,
      pendingChange: false,
      auditStatus: 2,
      rejectReason: '证件号与姓名不一致，请核对后重提',
      auditTime: '2026-12-06 10:00:00'
    }
    records = [{ recordId: '9004', authType: 1, verifyResult: 2, rejectReason: '证件号与姓名不一致，请核对后重提' }]
    const wrapper = await mountPage()
    expect(wrapper.text()).toContain('已驳回')
    expect(wrapper.text()).toContain('证件号与姓名不一致')
    // 驳回后回到可编辑表单，提交即重新进入待审批
    expect(wrapper.findAll('input.field[data-label="姓名"]')).toHaveLength(1)
    expect(wrapper.text()).toContain('提交实名认证')
  })

  it('从未实名时才显示提交表单和「未认证」', async () => {
    identity = { verified: false, pendingChange: false }
    records = []
    const wrapper = await mountPage()
    expect(wrapper.text()).toContain('未认证')
    expect(wrapper.text()).not.toContain('已实名成功')
    expect(wrapper.text()).toContain('提交实名认证')
    expect(wrapper.findAll('input.field[data-label="姓名"]')).toHaveLength(1)
    expect(wrapper.findAll('input.field[data-label="身份证号"]')).toHaveLength(1)
  })
})
