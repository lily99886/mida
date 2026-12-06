import { beforeEach, describe, expect, it, vi } from 'vitest'
import axios from 'axios'

/**
 * 上传封装的两条硬约束（踩过就会静默坏掉）：
 * 1. request.js 的 http 实例默认 Content-Type: application/json，axios 1.x 遇到
 *    「JSON 头 + FormData」会把表单转成 JSON 发出去 → 后端拿不到文件。必须显式覆盖。
 * 2. 幂等签名默认走 JSON.stringify(data)，对 FormData 只会得到 "{}" → 所有上传共用
 *    一个幂等键，第二次上传直接返回首次地址。必须显式传 idempotencySignature。
 */
describe('图片上传封装', () => {
  let post
  let uploadImage

  beforeEach(async () => {
    vi.resetModules()
    post = vi.fn(() => Promise.resolve({ url: '/api/v1/files/static/a.jpg' }))
    vi.doMock('@/api/request', () => ({ post }))
    ;({ uploadImage } = await import('@/api/file'))
  })

  function fakeFile(name = 'a.jpg', size = 1024) {
    const file = new File(['x'.repeat(size)], name, { type: 'image/jpeg' })
    Object.defineProperty(file, 'lastModified', { value: 1700000000000 })
    return file
  }

  it('请求体是 FormData 且字段名为 file', async () => {
    await uploadImage(fakeFile())
    const [, form] = post.mock.calls[0]
    expect(form).toBeInstanceOf(FormData)
    expect(form.get('file').name).toBe('a.jpg')
  })

  it('必须覆盖 Content-Type 为 multipart/form-data', async () => {
    await uploadImage(fakeFile())
    const [, , options] = post.mock.calls[0]
    expect(options.headers['Content-Type']).toBe('multipart/form-data')
  })

  it('必须显式带幂等签名，且两次上传签名不同（否则会复用同一个幂等键）', async () => {
    await uploadImage(fakeFile())
    await uploadImage(fakeFile())
    const first = post.mock.calls[0][2]
    const second = post.mock.calls[1][2]
    expect(first.idempotent).toBe(true)
    expect(first.idempotencySignature).toContain('upload a.jpg 1024')
    expect(first.idempotencySignature).not.toBe(second.idempotencySignature)
  })

  it('对照：不覆盖 Content-Type 时 axios 会把 FormData 转成 JSON（证明这条约束必要）', async () => {
    const instance = axios.create({ headers: { 'Content-Type': 'application/json' } })
    let captured
    instance.defaults.adapter = (config) => {
      captured = config
      return Promise.resolve({ data: {}, status: 200, config, headers: {} })
    }
    const form = new FormData()
    form.append('file', new Blob(['x'], { type: 'image/jpeg' }), 'a.jpg')

    await instance.post('/files/upload', form, { headers: { 'Content-Type': 'multipart/form-data' } })
    expect(captured.data).toBeInstanceOf(FormData)

    await instance.post('/files/upload', form)
    expect(captured.data).not.toBeInstanceOf(FormData)
  })
})
