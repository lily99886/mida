import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  bindEmailAndLogin as bindEmailAndLoginApi,
  getProfile,
  login as loginApi,
  loginByEmail as loginByEmailApi,
  updateProfile as updateProfileApi
} from '@/api/auth'
import { clearTokens, getAccessToken, getUserId, setTokens } from '@/utils/token'
import { clearAllIdempotencyKeys } from '@/utils/idempotency'

export const useUserStore = defineStore('user', () => {
  const profile = ref(null)
  const loaded = ref(false)
  const userId = ref(getUserId())

  const isLoggedIn = computed(() => Boolean(getAccessToken()))
  const authLevel = computed(() => Number(profile.value?.authLevel || 1))
  const nickname = computed(() => profile.value?.nickname || '未登录')

  async function applyLogin(data) {
    setTokens(data)
    userId.value = String(data.userId)
    await fetchProfile(true)
    return data
  }

  async function login(payload) {
    const data = await loginApi(payload)
    return applyLogin(data)
  }

  async function loginByEmail(payload) {
    const data = await loginByEmailApi(payload)
    return applyLogin(data)
  }

  async function bindEmailAndLogin(payload) {
    const data = await bindEmailAndLoginApi(payload)
    return applyLogin(data)
  }

  async function fetchProfile(force = false) {
    if (!getAccessToken()) return null
    if (loaded.value && !force) return profile.value
    const data = await getProfile()
    profile.value = data
    loaded.value = true
    if (data?.userId) userId.value = String(data.userId)
    return data
  }

  async function updateProfile(payload) {
    await updateProfileApi(payload)
    return fetchProfile(true)
  }

  function logout() {
    clearTokens()
    clearAllIdempotencyKeys()
    profile.value = null
    loaded.value = false
    userId.value = ''
  }

  function hasLevel(required) {
    return authLevel.value >= Number(required || 1)
  }

  /**
   * 等级够就直接用缓存；不够时强制刷新一次再判。
   *
   * 场景：用户提交实名 → 管理员审核通过，但前端 profile 还是审核前拉的（authLevel 停在 1），
   * 这时点发布/购买会被本地门禁拦成「需要 L2 实名认证」，明明已经实名成功。
   * 只在不足时刷一次，正常用户不会多打请求。
   */
  async function ensureLevel(required) {
    const need = Number(required || 1)
    if (authLevel.value >= need) return true
    try {
      await fetchProfile(true)
    } catch (e) {
      return false
    }
    return authLevel.value >= need
  }

  return {
    profile,
    loaded,
    userId,
    isLoggedIn,
    authLevel,
    nickname,
    applyLogin,
    login,
    loginByEmail,
    bindEmailAndLogin,
    fetchProfile,
    updateProfile,
    logout,
    hasLevel,
    ensureLevel
  }
})
