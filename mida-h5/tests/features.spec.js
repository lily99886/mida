import { beforeEach, describe, expect, it } from 'vitest'
import { handleMock } from '@/mock/handler'
import { resetState } from '@/mock/state'
import { CITIES, cityNameOf } from '@/constants/cities'

function call(method, url, data, params) {
  return handleMock({ method, url, data, params })
}

describe('city picker data', () => {
  it('maps known city codes to names and falls back to 全部城市', () => {
    expect(cityNameOf('513401')).toBe('西昌')
    expect(cityNameOf('')).toBe('全部城市')
    expect(cityNameOf('999999')).toBe('全部城市')
  })

  it('keeps codes unique and six digits except 全部', () => {
    const codes = CITIES.map((item) => item.code).filter(Boolean)
    expect(new Set(codes).size).toBe(codes.length)
    codes.forEach((code) => expect(/^\d{6}$/.test(code)).toBe(true))
  })
})

describe('a2 extra endpoints', () => {
  beforeEach(() => {
    localStorage.clear()
    resetState()
  })

  it('filters nearby users by gender', () => {
    const male = call('GET', '/nearby/users', null, { gender: 1 })
    expect(male.data.list.every((item) => item.gender === 1)).toBe(true)
    const female = call('GET', '/nearby/users', null, { gender: 2 })
    expect(female.data.list.every((item) => item.gender === 2)).toBe(true)
  })

  it('returns session members from session detail', () => {
    const detail = call('GET', '/sessions/3001')
    expect(detail.code).toBe(0)
    expect(detail.data.members.length).toBeGreaterThan(1)
    expect(detail.data.members.some((item) => item.role === 1)).toBe(true)
  })

  it('accepts a report and returns a report id', () => {
    const result = call('POST', '/reports', { targetType: 3, targetId: '3001', reason: 1 })
    expect(result.code).toBe(0)
    expect(result.data.reportId).toMatch(/^R/)
  })

  it('returns only contract fields on user card', () => {
    const card = call('GET', '/users/2001/card')
    // 与后端 CardVO 对齐：userId 也要返回（弹窗头像/跳主页要靠它，不能只靠入参）
    expect(Object.keys(card.data).sort()).toEqual(['authLevel', 'distance', 'nickname', 'schoolName', 'userId'])
  })
})
