<template>
  <div class="page login">
    <div class="login__brand">
      <div class="login__mark">觅</div>
      <div class="login__logo">觅搭</div>
      <p class="login__tagline">找搭子，从一场具体的活动开始</p>
      <div class="login__chips">
        <span>同城搭子</span>
        <span>实名认证</span>
        <span>聊天转账</span>
      </div>
    </div>

    <div class="login__panel card">
      <van-tabs v-model:active="mode" shrink @change="resetForm">
        <van-tab title="登录" name="login" />
        <van-tab title="注册" name="register" />
      </van-tabs>

      <div v-if="mode === 'login'" class="login__methods">
        <button
          type="button"
          class="login__method"
          :class="{ 'login__method--active': loginMethod === 'phone' }"
          @click="switchMethod('phone')"
        >
          手机号
        </button>
        <button
          type="button"
          class="login__method"
          :class="{ 'login__method--active': loginMethod === 'email' }"
          @click="switchMethod('email')"
        >
          QQ邮箱
        </button>
        <button
          type="button"
          class="login__method"
          :class="{ 'login__method--active': loginMethod === 'password' }"
          @click="switchMethod('password')"
        >
          账号密码
        </button>
      </div>

      <template v-if="mode === 'login' && loginMethod === 'phone'">
        <van-field
          v-model="form.phone"
          label="手机号"
          type="tel"
          maxlength="11"
          placeholder="11 位手机号"
          clearable
        />
        <van-field
          v-model="form.code"
          label="验证码"
          type="digit"
          maxlength="6"
          placeholder="6 位验证码"
        >
          <template #button>
            <van-button size="small" plain type="primary" :disabled="countdown > 0 || sending" @click="onSendCode">
              {{ countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
            </van-button>
          </template>
        </van-field>
      </template>

      <template v-else-if="mode === 'login' && loginMethod === 'password'">
        <van-field
          v-model="passwordForm.phone"
          label="手机号"
          type="tel"
          maxlength="11"
          placeholder="11 位手机号"
          clearable
        />
        <van-field
          v-model="passwordForm.password"
          label="登录密码"
          type="password"
          maxlength="20"
          placeholder="注册后在安全中心设置"
        />
        <p class="muted login__password-tip">
          没设置过密码？先用手机号验证码登录，再到「我的 - 安全中心」设置登录密码。
        </p>
      </template>

      <template v-else-if="mode === 'login'">
        <van-field
          v-model="emailForm.email"
          label="QQ邮箱"
          type="email"
          maxlength="64"
          placeholder="xxxxx@qq.com"
          clearable
          :disabled="needBind"
        />
        <van-field
          v-model="emailForm.code"
          label="邮箱验证码"
          type="digit"
          maxlength="6"
          placeholder="6 位验证码"
        >
          <template #button>
            <van-button size="small" plain type="primary" :disabled="emailCountdown > 0 || emailSending" @click="onSendEmailCode">
              {{ emailCountdown > 0 ? `${emailCountdown}s 后重发` : '发送验证码' }}
            </van-button>
          </template>
        </van-field>

        <div v-if="needBind" class="login__bind">
          <div class="login__bind-title">这个 QQ 邮箱还没绑定手机号</div>
          <div class="login__bind-desc">先用手机号验证码绑定，之后就能直接用 QQ 邮箱登录。</div>
          <van-field
            v-model="emailForm.phone"
            label="手机号"
            type="tel"
            maxlength="11"
            placeholder="已注册的手机号"
            clearable
          />
          <van-field
            v-model="emailForm.smsCode"
            label="短信验证码"
            type="digit"
            maxlength="6"
            placeholder="6 位验证码"
          >
            <template #button>
              <van-button size="small" plain type="primary" :disabled="smsCountdown > 0 || smsSending" @click="onSendBindSms">
                {{ smsCountdown > 0 ? `${smsCountdown}s 后重发` : '获取验证码' }}
              </van-button>
            </template>
          </van-field>
        </div>
      </template>

      <template v-else>
        <van-field
          v-model="form.phone"
          label="手机号"
          type="tel"
          maxlength="11"
          placeholder="11 位手机号"
          clearable
        />
        <van-field
          v-model="form.code"
          label="验证码"
          type="digit"
          maxlength="6"
          placeholder="6 位验证码"
        >
          <template #button>
            <van-button size="small" plain type="primary" :disabled="countdown > 0 || sending" @click="onSendCode">
              {{ countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
            </van-button>
          </template>
        </van-field>
        <van-field
          v-model="form.nickname"
          label="昵称"
          maxlength="32"
          placeholder="可不填，系统随机生成"
        />
      </template>

      <div class="login__submit">
        <van-button type="primary" block round :loading="submitting || emailSubmitting" @click="onSubmit">
          {{ submitText }}
        </van-button>
      </div>
      <p class="muted login__tip">
        <template v-if="mockMode">
          当前为本地 Mock 模式：不连后端也能走完流程，验证码随便填 6 位，手机号填 11 位即可。
        </template>
        <template v-else-if="useEmail">
          QQ邮箱验证码是真实发送的，请检查收件箱和垃圾邮件；发件服务未配置时接口会直接报错，不会假装发送。
        </template>
        <template v-else-if="devSmsHint">
          <!-- 必须与后端 AuthServiceImpl.MOCK_SMS_CODE 一致；点「获取验证码」后会自动填入 -->
          演示环境手机号验证码固定为 <b>{{ DEV_SMS_CODE }}</b>（5 分钟内有效），点「获取验证码」会自动填入。
        </template>
        <template v-else>
          验证码将通过短信发送，请注意查收。
        </template>
      </p>
    </div>
  </div>
</template>

<script setup>
import { computed, onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import { register, sendEmailCode, sendSmsCode } from '@/api/auth'
import { loginByPassword } from '@/api/auth'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const mode = ref('login')
const loginMethod = ref('phone')
const mockMode = String(import.meta.env.VITE_MOCK).toLowerCase() === 'true'
// 开发环境后端使用固定验证码（AuthServiceImpl.MOCK_SMS_CODE = 123456），
// 发码成功后由页面自动填入，避免"提示写着 A、前端却填 B"这类误伤。
const DEV_SMS_CODE = '123456'
// 开发/演示构建才明示固定验证码，生产打包不留这段提示
const devSmsHint = Boolean(import.meta.env.DEV)
// Mock 模式下预填体验账号，本地打开页面直接点登录即可，不用手输手机号和验证码
const form = reactive({
  phone: mockMode ? '13800000000' : '',
  code: mockMode ? DEV_SMS_CODE : '',
  nickname: ''
})
const emailForm = reactive({ email: '', code: '', phone: '', smsCode: '' })
const passwordForm = reactive({ phone: '', password: '' })
const sending = ref(false)
const submitting = ref(false)
const emailSending = ref(false)
const emailSubmitting = ref(false)
const smsSending = ref(false)
const needBind = ref(false)
const countdown = ref(0)
const emailCountdown = ref(0)
const smsCountdown = ref(0)
let timer = null
let emailTimer = null
let smsTimer = null

const useEmail = computed(() => mode.value === 'login' && loginMethod.value === 'email')
const usePassword = computed(() => mode.value === 'login' && loginMethod.value === 'password')
const submitText = computed(() => {
  if (mode.value === 'register') return '注册并登录'
  if (usePassword.value) return '密码登录'
  if (!useEmail.value) return '登录'
  return needBind.value ? '绑定并登录' : 'QQ邮箱登录'
})

function resetForm() {
  form.code = ''
  form.nickname = ''
  emailForm.code = ''
  emailForm.smsCode = ''
  passwordForm.password = ''
  needBind.value = false
}

function switchMethod(method) {
  if (loginMethod.value === method) return
  loginMethod.value = method
  resetForm()
}

function validPhone(phone) {
  return /^1\d{10}$/.test(phone)
}

function validEmail(email) {
  return /^[A-Za-z0-9._%+-]+@(qq\.com|foxmail\.com)$/i.test(String(email || '').trim())
}

function startPhoneCountdown() {
  countdown.value = 60
  clearInterval(timer)
  timer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0) clearInterval(timer)
  }, 1000)
}

function startEmailCountdown() {
  emailCountdown.value = 60
  clearInterval(emailTimer)
  emailTimer = setInterval(() => {
    emailCountdown.value -= 1
    if (emailCountdown.value <= 0) clearInterval(emailTimer)
  }, 1000)
}

function startSmsCountdown() {
  smsCountdown.value = 60
  clearInterval(smsTimer)
  smsTimer = setInterval(() => {
    smsCountdown.value -= 1
    if (smsCountdown.value <= 0) clearInterval(smsTimer)
  }, 1000)
}

async function onSendCode() {
  if (!validPhone(form.phone)) {
    showToast('请输入正确的手机号')
    return
  }
  sending.value = true
  try {
    const data = await sendSmsCode(form.phone)
    if (data === true || data?.sent) {
      // 开发环境后端是固定码：直接回填，用户不用抄、也不会被页面提示带偏
      if (devSmsHint && !mockMode) {
        form.code = DEV_SMS_CODE
      }
      showSuccessToast(devSmsHint && !mockMode ? '验证码已发送并自动填入' : '验证码已发送')
      startPhoneCountdown()
    } else {
      showToast('验证码发送失败，请稍后重试')
    }
  } catch (e) {
    showToast(e.message)
  } finally {
    sending.value = false
  }
}

async function onSendEmailCode() {
  if (!validEmail(emailForm.email)) {
    showToast('请输入正确的 QQ 邮箱')
    return
  }
  emailSending.value = true
  try {
    await sendEmailCode(emailForm.email.trim())
    showSuccessToast('验证码已发送到邮箱')
    startEmailCountdown()
  } catch (e) {
    showToast(e.message)
  } finally {
    emailSending.value = false
  }
}

async function onSendBindSms() {
  if (!validPhone(emailForm.phone)) {
    showToast('请输入正确的手机号')
    return
  }
  smsSending.value = true
  try {
    const data = await sendSmsCode(emailForm.phone)
    if (data === true || data?.sent) {
      showSuccessToast('短信验证码已发送')
      startSmsCountdown()
    } else {
      showToast('验证码发送失败，请稍后重试')
    }
  } catch (e) {
    showToast(e.message)
  } finally {
    smsSending.value = false
  }
}

function finishLogin(message) {
  showSuccessToast(message)
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/plaza'
  router.replace(redirect)
}

async function onEmailSubmit() {
  if (!validEmail(emailForm.email)) {
    showToast('请输入正确的 QQ 邮箱')
    return
  }
  if (!/^\d{6}$/.test(emailForm.code)) {
    showToast('请输入 6 位邮箱验证码')
    return
  }
  if (needBind.value) {
    if (!validPhone(emailForm.phone)) {
      showToast('请输入已注册的手机号')
      return
    }
    if (!/^\d{6}$/.test(emailForm.smsCode)) {
      showToast('请输入 6 位短信验证码')
      return
    }
  }
  emailSubmitting.value = true
  try {
    if (needBind.value) {
      await userStore.bindEmailAndLogin({
        email: emailForm.email.trim(),
        emailCode: emailForm.code,
        phone: emailForm.phone,
        smsCode: emailForm.smsCode
      })
      finishLogin('绑定成功，已登录')
    } else {
      await userStore.loginByEmail({
        email: emailForm.email.trim(),
        code: emailForm.code
      })
      finishLogin('登录成功')
    }
  } catch (e) {
    if (e.code === 1001005) {
      needBind.value = true
      showToast('这个 QQ 邮箱还没绑定手机号，请补手机号验证')
    } else {
      showToast(e.message)
    }
  } finally {
    emailSubmitting.value = false
  }
}

async function onPasswordSubmit() {
  if (!validPhone(passwordForm.phone)) {
    showToast('请输入正确的手机号')
    return
  }
  if (!passwordForm.password) {
    showToast('请输入登录密码')
    return
  }
  submitting.value = true
  try {
    const data = await loginByPassword({
      phone: passwordForm.phone,
      password: passwordForm.password
    })
    await userStore.applyLogin(data)
    finishLogin('登录成功')
  } catch (e) {
    // 1001010 = 该账号未设置登录密码，引导改用验证码登录
    showToast(e.code === 1001010 ? '这个账号还没设置登录密码，请用验证码登录' : e.message)
  } finally {
    submitting.value = false
  }
}

async function onSubmit() {
  if (useEmail.value) {
    await onEmailSubmit()
    return
  }
  if (usePassword.value) {
    await onPasswordSubmit()
    return
  }
  if (!validPhone(form.phone)) {
    showToast('请输入正确的手机号')
    return
  }
  if (!/^\d{6}$/.test(form.code)) {
    showToast('请输入 6 位验证码')
    return
  }
  submitting.value = true
  try {
    if (mode.value === 'register') {
      await register({ phone: form.phone, code: form.code, nickname: form.nickname || undefined })
    }
    await userStore.login({ phone: form.phone, code: form.code })
    finishLogin(mode.value === 'register' ? '注册成功' : '登录成功')
  } catch (e) {
    // 后端的"验证码错误或已过期"对用户没有指导性：大概率是没先获取验证码，或已过 5 分钟
    const msg = String(e?.message || '')
    showToast(/验证码/.test(msg) ? '验证码已过期或未获取，请先点「获取验证码」' : msg)
  } finally {
    submitting.value = false
  }
}

onUnmounted(() => {
  clearInterval(timer)
  clearInterval(emailTimer)
  clearInterval(smsTimer)
})
</script>

<style scoped>
.login {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 24px 20px 40px;
}

.login__brand {
  padding: 0 0 26px;
  text-align: center;
}

.login__mark {
  width: 58px;
  height: 58px;
  margin: 0 auto 12px;
  border-radius: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #ff9a6b, #ff5a1f);
  color: #fff;
  font-size: 24px;
  font-weight: 800;
  box-shadow: 0 12px 24px rgba(255, 90, 31, 0.24);
}

.login__logo {
  font-size: 32px;
  font-weight: 700;
  letter-spacing: 5px;
  color: var(--mida-primary-deep);
}

.login__tagline {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--mida-text-weak);
}

.login__chips {
  display: flex;
  justify-content: center;
  gap: 8px;
  margin-top: 14px;
}

.login__chips span {
  padding: 5px 10px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.72);
  color: #a66a4c;
  font-size: 11px;
}

.login__panel {
  padding-top: 4px;
}

.login__methods {
  display: flex;
  gap: 8px;
  padding: 14px 16px 2px;
}

.login__method {
  border: 0;
  background: #f5f5f5;
  color: #7a7a7a;
  padding: 7px 14px;
  border-radius: 999px;
  font-size: 12px;
  line-height: 1.2;
}

.login__method--active {
  background: #fff1e8;
  color: #ff5a1f;
  font-weight: 600;
}

.login__bind {
  margin: 12px 16px 0;
  padding: 12px 12px 4px;
  border-radius: 12px;
  background: #fff7f0;
}

.login__bind-title {
  font-size: 13px;
  font-weight: 600;
  color: #873800;
}

.login__bind-desc {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: #a66a4c;
}

.login__submit {
  padding: 16px 4px 4px;
}

.login__tip {
  padding: 8px 4px 0;
  line-height: 1.6;
}

/* 登录页是独立落地页（没有左侧导航），桌面端把内容收成居中的一列，
   否则去掉侧栏后卡片会横向拉满，和品牌区宽度不匹配 */
@media (min-width: 760px) {
  .login {
    max-width: 560px;
    margin: 0 auto;
  }
}
</style>
