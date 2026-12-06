import axios from 'axios'
import { showToast } from 'vant'
import { getAccessToken, getRefreshToken, setTokens, clearTokens } from '@/utils/token'
import { signRequest, takeIdempotencyKey, dropIdempotencyKey } from '@/utils/idempotency'
import { resolveBizError, ERROR_ACTIONS } from '@/constants/errorCode'
import { mockAdapter } from '@/mock/adapter'
import { adaptHybridRequest, adaptHybridResponse, HYBRID_MODE } from './hybrid'

const BASE_URL = import.meta.env.VITE_API_BASE || '/api/v1'
const TIMEOUT = Number(import.meta.env.VITE_REQUEST_TIMEOUT || 15000)
const TENANT_ID = import.meta.env.VITE_TENANT_ID || '1'
const USE_MOCK = String(import.meta.env.VITE_MOCK).toLowerCase() === 'true' && !HYBRID_MODE

export class BizError extends Error {
  constructor(code, message, action) {
    super(message)
    this.name = 'BizError'
    this.code = code
    this.action = action
  }
}

const http = axios.create({
  baseURL: BASE_URL,
  timeout: TIMEOUT,
  headers: { 'Content-Type': 'application/json' }
})

if (USE_MOCK) {
  http.defaults.adapter = mockAdapter
}

let refreshingPromise = null

/**
 * 支付密码类错误（5003 密码错 / 5006 已冻结）需要在弹窗内就地反馈，
 * 这里广播一个全局事件，PayPasswordDialog 监听到就能更新剩余次数或切成冻结态，
 * 不必让每个调用方各写一遍 catch。
 */
function notifyPayError(code, message) {
  if (typeof window === 'undefined') return
  // 5002 未设置密码、5003 密码错、5006 已冻结：都交给支付弹窗就地展示，
  // 比统一 toast 更贴近微信支付"在密码框里报错"的体验。
  if (code === 5002 || code === 5003 || code === 5006) {
    window.dispatchEvent(new CustomEvent('mida:pay-error', { detail: { code, message } }))
  }
  // 任何失败都广播一次，支付弹窗据此解锁键盘，避免请求挂了还停在"正在支付"。
  window.dispatchEvent(new CustomEvent('mida:request-failed', { detail: { code, message } }))
}

function toastOnce(message) {
  showToast({ message, position: 'middle' })
}

function applyAction(action, message) {
  if (action === ERROR_ACTIONS.SILENT) return
  toastOnce(message)
  if (action === ERROR_ACTIONS.LOGIN) {
    clearTokens()
    if (!window.location.hash.startsWith('#/login')) {
      window.location.hash = '#/login'
    }
    return
  }
  if (action === ERROR_ACTIONS.VERIFY) {
    if (!window.location.hash.startsWith('#/auth')) {
      window.location.hash = '#/auth'
    }
  }
}

async function refreshAccessToken() {
  const refreshToken = getRefreshToken()
  if (!refreshToken) throw new BizError(1002, '登录已过期，请重新登录', ERROR_ACTIONS.LOGIN)
  if (!refreshingPromise) {
    refreshingPromise = axios
      .post(
        `${BASE_URL}/auth/sessions/refresh`,
        { refreshToken },
        { timeout: TIMEOUT, headers: { 'Content-Type': 'application/json', 'tenant-id': TENANT_ID } }
      )
      .then((response) => {
        const body = response.data || {}
        if (body.code !== 0 || !body.data?.accessToken) {
          throw new BizError(body.code || 1002, body.msg || '登录已过期，请重新登录', ERROR_ACTIONS.LOGIN)
        }
        setTokens({ accessToken: body.data.accessToken })
        return body.data.accessToken
      })
      .finally(() => {
        refreshingPromise = null
      })
  }
  return refreshingPromise
}

http.interceptors.request.use((config) => {
  if (HYBRID_MODE) {
    // 后端已经实现的模块走真实接口，其余模块继续走前端 Mock，保证演示不中断。
    if (!adaptHybridRequest(config)) config.adapter = mockAdapter
  }
  const token = getAccessToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  config.headers['tenant-id'] = TENANT_ID
  if (config.idempotent) {
    const signature = config.idempotencySignature || signRequest(config.method, config.url, config.data)
    config.__idemSignature = signature
    config.headers['Idempotency-Key'] = takeIdempotencyKey(signature)
  }
  return config
})

function parseBody(body) {
  if (!body || typeof body !== 'object' || !('code' in body)) {
    return { code: 0, data: body, msg: '' }
  }
  return { code: Number(body.code), data: body.data, msg: body.msg || body.message || '' }
}

http.interceptors.response.use(
  (response) => {
    if (HYBRID_MODE) adaptHybridResponse(response)
    const config = response.config
    const { code, data, msg } = parseBody(response.data)
    if (code === 0) {
      if (config.__idemSignature) dropIdempotencyKey(config.__idemSignature)
      if (config.rawResponse) return response
      return data
    }
    const resolved = resolveBizError(code, msg)
    notifyPayError(code, msg)
    const error = new BizError(code, msg || resolved.message, resolved.action)
    // silentError：调用方自己会处理（例如聊天页补标题的名片请求），不要再弹全局红点
    if (resolved.action !== ERROR_ACTIONS.SILENT && !config.silentError) {
      applyAction(resolved.action, resolved.message)
    }
    return Promise.reject(error)
  },
  async (error) => {
    const config = error.config || {}
    const response = error.response
    const status = response?.status
    const { code, msg } = parseBody(response?.data)

    if ((status === 401 || code === 1002) && !config.__retried) {
      config.__retried = true
      try {
        await refreshAccessToken()
        return http.request(config)
      } catch (refreshError) {
        clearTokens()
        applyAction(ERROR_ACTIONS.LOGIN, '登录已过期，请重新登录')
        return Promise.reject(refreshError)
      }
    }

    if (code && code !== 0) {
      const resolved = resolveBizError(code, msg)
      notifyPayError(code, msg)
      if (resolved.action !== ERROR_ACTIONS.SILENT && !config.silentError) {
        applyAction(resolved.action, resolved.message)
      }
      return Promise.reject(new BizError(code, msg || resolved.message, resolved.action))
    }

    const networkMessage = status
      ? `请求失败（${status}）`
      : error.code === 'ECONNABORTED'
        ? '请求超时，请检查网络'
        : '网络异常，请检查网络连接'
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('mida:request-failed', { detail: { code: -1, message: networkMessage } }))
    }
    toastOnce(networkMessage)
    return Promise.reject(new BizError(status || -1, networkMessage, ERROR_ACTIONS.RETRY))
  }
)

export function request(config) {
  return http.request(config)
}

export function get(url, params, options = {}) {
  return http.request({ ...options, method: 'get', url, params })
}

export function post(url, data, options = {}) {
  return http.request({ ...options, method: 'post', url, data })
}

export function patch(url, data, options = {}) {
  return http.request({ ...options, method: 'patch', url, data })
}

export function put(url, data, options = {}) {
  return http.request({ ...options, method: 'put', url, data })
}

export function del(url, data, options = {}) {
  return http.request({ ...options, method: 'delete', url, data })
}

export { http }
