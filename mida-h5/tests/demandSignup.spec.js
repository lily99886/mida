import { describe, expect, it } from 'vitest'
import { pickMySignupStatus } from '@/api/demand'
import { DEMAND_STATUS, DEMAND_STATUS_COLOR } from '@/constants/enums'

/**
 * 需求详情页"我报没报名"完全靠这个函数判定：
 * 判错就会出现"已经报名了还显示报名参加"或者"退出后仍显示审核中"。
 */
describe('需求详情：我的报名状态', () => {
  const rows = [
    { signupId: 1, userId: '2129460000000000106', auditStatus: 1 },
    { signupId: 2, userId: '2129460000000000104', auditStatus: 0 },
    { signupId: 3, userId: 4001, auditStatus: 2 }
  ]

  it('字符串 ID 按字符串比较（雪花号必须传字符串，数字会丢精度）', () => {
    expect(pickMySignupStatus(rows, '2129460000000000104')).toBe(0)
    // 数字入参只会命中短 ID：19 位雪花号转 Number 后末位已经变了
    expect(pickMySignupStatus(rows, 4001)).toBe(2)
  })

  it('已通过返回 1，用于显示"退出需求"', () => {
    expect(pickMySignupStatus(rows, '2129460000000000106')).toBe(1)
  })

  it('没报过名返回 null，页面显示"报名参加"', () => {
    expect(pickMySignupStatus(rows, '2129460000000000999')).toBeNull()
    expect(pickMySignupStatus([], '2129460000000000104')).toBeNull()
  })

  it('列表缺字段或不是数组时不报错', () => {
    expect(pickMySignupStatus(null, '1')).toBeNull()
    expect(pickMySignupStatus([{ signupId: 3 }], '1')).toBeNull()
  })
})

describe('需求审核状态', () => {
  it('已驳回(7) 有独立文案与颜色，不能落到"—"', () => {
    expect(DEMAND_STATUS[7]).toBe('已驳回')
    expect(DEMAND_STATUS_COLOR[7]).toBe('#f53f3f')
  })
})
