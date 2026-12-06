import { post } from './request'

/**
 * 上传图片（后端 M8：本地落盘 + 公开可读）。
 *
 * <p>两个必须显式指定的参数，缺一个都会出问题：
 * <ul>
 *   <li>{@code Content-Type: multipart/form-data}——{@code request.js} 里 http 实例默认
 *       {@code application/json}，axios 1.x 遇到「JSON 头 + FormData」会把表单转成 JSON 发出去，
 *       后端拿不到文件。</li>
 *   <li>{@code idempotencySignature}——默认签名走 {@code JSON.stringify(data)}，对 FormData
 *       只会得到 {@code "{}"}，于是所有上传共用一个幂等键，第二次上传会直接返回首次的地址。
 *       所以签名里带上文件特征 + 时间戳。</li>
 * </ul>
 *
 * @param {File} file 浏览器 File 对象
 * @returns {Promise<{url: string, name: string, size: number}>} url 形如
 *          {@code /api/v1/files/static/<32位hex>.png}，可直接给 <img src> 用（公开可读，不需要 token）
 */
export function uploadImage(file) {
  const form = new FormData()
  form.append('file', file)
  const signature = `upload ${file.name} ${file.size} ${file.lastModified} ${Date.now()}`
  return post('/files/upload', form, {
    idempotent: true,
    idempotencySignature: signature,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}
