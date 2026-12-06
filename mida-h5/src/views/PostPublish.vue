<template>
  <div class="page post-publish">
    <van-nav-bar title="发动态" left-arrow fixed placeholder @click-left="router.back()" />

    <div class="section post-publish__intro">
      <h1>记录一件小事</h1>
      <p>发完会先进审核，审核通过后出现在搭子动态里。支持中文、英文和表情。</p>
    </div>

    <div class="section">
      <div class="card post-publish__editor">
        <van-field
          v-model="content"
          type="textarea"
          rows="6"
          maxlength="2000"
          show-word-limit
          autosize
          placeholder="今天想找谁一起？或者刚结束一场活动，想留句话……"
        />

        <div class="post-publish__images">
          <div class="post-publish__label">
            <span>图片</span>
            <span class="muted">选填，最多 3 张</span>
          </div>
          <div class="post-publish__uploader">
            <van-uploader
              :max-count="3"
              :disabled="uploading"
              accept="image/jpeg,image/png,image/gif,image/webp"
              :before-read="onPickFile"
            />
            <span class="muted post-publish__upload-tip">
              {{ uploading ? '上传中…' : 'jpg / png / gif / webp，单张不超过 5MB' }}
            </span>
          </div>
          <van-field
            v-model="imageText"
            type="textarea"
            rows="2"
            autosize
            placeholder="也可以直接粘贴图片地址，一行一个"
          />
          <div v-if="imageUrls.length" class="post-publish__preview">
            <van-image
              v-for="(image, index) in imageUrls"
              :key="image"
              :src="image"
              fit="cover"
              class="post-publish__thumb"
              @click="removeImage(index)"
            >
              <template #loading><span class="muted">加载中</span></template>
              <template #error><span class="muted">无法预览</span></template>
            </van-image>
          </div>
          <p class="muted post-publish__tip">点图片可以移除。上传后的地址形如 /api/v1/files/static/xxx.jpg，可以直接引用。</p>
        </div>
      </div>
    </div>

    <div class="section">
      <div class="card post-publish__rules">
        <div class="post-publish__rule">
          <van-icon name="shield-o" />
          <div>
            <strong>审核说明</strong>
            <span>发布后由后端审核，状态为“审核中”时只有自己能在主页看到。</span>
          </div>
        </div>
        <div class="post-publish__rule">
          <van-icon name="friends-o" />
          <div>
            <strong>别放联系方式</strong>
            <span>手机号、微信号容易被审核拦下，用站内消息联系更稳。</span>
          </div>
        </div>
      </div>
    </div>

    <div class="bottom-bar">
      <van-button block round type="primary" :loading="submitting" @click="submit">
        发布动态
      </van-button>
    </div>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { createPost } from '@/api/social'
import { uploadImage } from '@/api/file'

const router = useRouter()
const content = ref('')
const imageText = ref('')
const submitting = ref(false)
const uploading = ref(false)

const imageUrls = computed(() =>
  imageText.value
    .split(/\n|,/)
    .map((item) => item.trim())
    .filter(Boolean)
    .slice(0, 3)
)

async function submit() {
  const text = content.value.trim()
  if (!text) {
    showToast('先写点内容再发')
    return
  }
  if (text.length > 2000) {
    showToast('内容最多 2000 字')
    return
  }
  // 后端只收站内相对路径（object_key），http(s) 开头会被判 1001；这里提前拦下并给明确提示
  const external = imageUrls.value.find((item) => /^https?:\/\//i.test(item))
  if (external) {
    showToast('外链图片后端不收，请用上方按钮上传')
    return
  }
  submitting.value = true
  try {
    const result = await createPost({ content: text, images: imageUrls.value })
    const passed = Number(result?.auditStatus) === 1
    showToast(passed ? '发布成功' : '已提交，审核通过后展示')
    router.replace(passed ? `/post/${result.postId}` : '/feed')
  } catch (e) {
    showToast(e.message || '发布失败')
  } finally {
    submitting.value = false
  }
}

function removeImage(index) {
  const rows = imageText.value.split(/\n|,/)
  const target = imageUrls.value[index]
  const kept = rows.filter((item) => item.trim() !== target)
  imageText.value = kept.join('\n')
}

/**
 * van-uploader 只当「选文件」的触发器：图片列表统一由 imageText 渲染，
 * 所以这里返回 false 阻止它把文件读进自己的列表。
 */
function onPickFile(file) {
  const raw = file?.file || file
  if (!raw) return false
  if (imageUrls.value.length >= 3) {
    showToast('最多 3 张')
    return false
  }
  upload(raw)
  return false
}

async function upload(raw) {
  uploading.value = true
  try {
    const result = await uploadImage(raw)
    const url = result?.url
    if (!url) throw new Error('上传成功但没拿到图片地址')
    const current = imageText.value.trim()
    imageText.value = current ? `${current}\n${url}` : url
    showToast('图片已上传')
  } catch (e) {
    showToast(e.message || '上传失败')
  } finally {
    uploading.value = false
  }
}
</script>

<style scoped>
.post-publish {
  padding-bottom: 80px;
}

.post-publish__intro {
  padding-bottom: 0;
}

.post-publish__intro h1 {
  margin: 0;
  font-size: 20px;
  letter-spacing: 0.2px;
}

.post-publish__intro p {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--mida-text-weak);
}

.post-publish__editor {
  padding: 4px 0;
}

.post-publish__editor :deep(.van-cell) {
  padding: 10px 16px;
}

.post-publish__editor :deep(.van-field__control) {
  font-size: 15px;
  line-height: 1.7;
}

.post-publish__images {
  margin: 4px 16px 12px;
  padding-top: 10px;
  border-top: 1px solid #f1f2f4;
}

.post-publish__label {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 4px;
  font-size: 13px;
  font-weight: 500;
}

.post-publish__label .muted {
  font-weight: 400;
}

.post-publish__images :deep(.van-cell) {
  padding-left: 0;
  padding-right: 0;
}

.post-publish__uploader {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 6px 0 4px;
}

.post-publish__upload-tip {
  font-size: 12px;
  line-height: 1.5;
}

.post-publish__preview {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}

.post-publish__thumb {
  width: 76px;
  height: 76px;
  border-radius: 10px;
  overflow: hidden;
  background: #f2f3f5;
}

.post-publish__tip {
  margin: 8px 0 0;
  line-height: 1.5;
}

.post-publish__rules {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.post-publish__rule {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.post-publish__rule > .van-icon {
  flex: none;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: #fff4e8;
  color: #c25a1f;
  font-size: 17px;
}

.post-publish__rule strong {
  display: block;
  font-size: 13px;
}

.post-publish__rule span {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.55;
  color: var(--mida-text-weak);
}

.bottom-bar {
  position: fixed;
  left: calc(var(--mida-shell-left) + var(--mida-nav-width));
  right: var(--mida-shell-left);
  bottom: 0;
  width: auto;
  max-width: none;
  transform: none;
  z-index: 10;
}
</style>
