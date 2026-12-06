import { beforeAll, describe, expect, it, vi } from 'vitest'

let adaptHybridRequest

beforeAll(async () => {
  vi.stubEnv('VITE_API_MODE', 'hybrid')
  vi.resetModules()
  ;({ adaptHybridRequest } = await import('@/api/hybrid'))
})

function config(url, method) {
  return { url, method, data: undefined, params: {}, headers: {} }
}

describe('混合模式后端路径映射', () => {
  it('举报走 mate 的 report/create', () => {
    const cfg = config('/reports', 'post')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/report/create')
    expect(cfg.baseURL).toBe('/app-api/mate')
  })

  it('支付订单查询走 v1 orders', () => {
    const cfg = config('/orders/MF123', 'get')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/orders/MF123')
    expect(cfg.baseURL).toBe('/api/v1')
  })

  it('二手线下确认走 goods-orders confirm', () => {
    const cfg = config('/goods-orders/2127/confirm', 'patch')
    expect(adaptHybridRequest(cfg)).toBe(true)
    expect(cfg.url).toBe('/goods-orders/2127/confirm')
    expect(cfg.baseURL).toBe('/api/v1')
    expect(cfg.__hybridV1Type).toBe('goods-order-confirm')
  })

  it('动态、关注、主页配置和拼单走 v1', () => {
    for (const [url, method] of [
      ['/feeds', 'get'],
      ['/posts/1/likes', 'post'],
      ['/users/2/follows', 'post'],
      ['/homepages/config', 'put'],
      ['/splits/9', 'get'],
      ['/value-added-orders', 'post']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.baseURL).toBe('/api/v1')
    }
  })

  it('认证接口走 /api/v1，走 app-api 会被鉴权过滤器挡成 401「账号未登录」', () => {
    for (const [url, method] of [
      ['/auth/sms-codes', 'post'],
      ['/auth/sessions', 'post'],
      ['/auth/password-sessions', 'post'],
      ['/auth/registrations', 'post'],
      ['/auth/verifications', 'post'],
      ['/users/profile', 'get']
    ]) {
      const cfg = config(url, method)
      expect(adaptHybridRequest(cfg), `${method} ${url}`).toBe(true)
      expect(cfg.baseURL, `${method} ${url}`).toBe('/api/v1')
    }
  })
})
