/**
 * 可选城市 + 城市中心坐标。
 * center 用于"按城市定位"：演示/联调环境里浏览器定位经常被拒或在别的城市，
 * 直接拿城市中心上报才不会把坐标写进错误城市的 GEO key（否则附近列表永远是空的）。
 */
export const CITIES = [
  { code: '', name: '全部城市' },
  { code: '513401', name: '西昌', center: [102.2644, 27.8943] },
  { code: '510421', name: '米易', center: [102.1112, 26.8875] },
  { code: '513424', name: '德昌', center: [102.1785, 27.4030] },
  { code: '513402', name: '会理', center: [102.2490, 26.6550] },
  { code: '513433', name: '冕宁', center: [102.1700, 28.5500] },
  { code: '510400', name: '攀枝花', center: [101.7186, 26.5823] },
  { code: '510100', name: '成都', center: [104.0665, 30.5723] },
  { code: '510700', name: '绵阳', center: [104.6796, 31.4675] }
]

export function cityNameOf(code) {
  const matched = CITIES.find((item) => item.code === String(code || ''))
  return matched ? matched.name : '全部城市'
}

export function cityCenterOf(code) {
  const matched = CITIES.find((item) => item.code === String(code || ''))
  return matched?.center || null
}
