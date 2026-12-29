/**
 * 前端反爬虫动态请求签名、防重放 Nonce 生成与无头浏览器/自动化环境检测工具模块。
 * <p>
 * 内置零依赖同步纯 TypeScript 实现的 SHA-256 与 HMAC-SHA256，
 * 确保在 HTTPS、本地 localhost 以及非安全上下文（如内网 HTTP IP）下均能稳定生成与后端严格一致的签名头。
 */

/** 防爬签名默认密钥（可通过构建环境变量 VITE_ANTI_CRAWL_SIGN_SECRET 与后端保持同步覆盖） */
const DEFAULT_SIGN_SECRET =
  (import.meta.env.VITE_ANTI_CRAWL_SIGN_SECRET as string | undefined)?.trim() ||
  'zhige-ac-v2-default-sign-salt-2026'

/** SHA-256 初始哈希常量（FIPS 180-4） */
const SHA256_INIT = new Uint32Array([
  0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
  0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
])

/** SHA-256 64 轮常数表（FIPS 180-4） */
const SHA256_K = new Uint32Array([
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
])

const textEncoder = new TextEncoder()

/** 反爬虫动态签名请求头集合 */
export interface AntiCrawlHeaders {
  'X-Zhige-Ts': string
  'X-Zhige-Nonce': string
  'X-Zhige-Fp': string
  'X-Zhige-Sign': string
}

/**
 * 32 位无符号整数循环右移。
 *
 * @param value 原始 32 位整数
 * @param bits  右移位数
 * @returns 循环右移后的 32 位无符号整数
 */
function rotr(value: number, bits: number): number {
  return (value >>> bits) | (value << (32 - bits))
}

/**
 * 计算字节数组的 SHA-256 摘要（32 字节原始输出）。
 *
 * @param input 输入 UTF-8 字节数组
 * @returns 32 字节 SHA-256 摘要
 */
export function sha256Bytes(input: Uint8Array): Uint8Array {
  const bitLen = input.length * 8
  const paddedLen = Math.ceil((input.length + 9) / 64) * 64
  const padded = new Uint8Array(paddedLen)
  padded.set(input)
  padded[input.length] = 0x80

  const view = new DataView(padded.buffer)
  const highBits = Math.floor(bitLen / 0x100000000)
  const lowBits = bitLen >>> 0
  view.setUint32(paddedLen - 8, highBits, false)
  view.setUint32(paddedLen - 4, lowBits, false)

  const h = new Uint32Array(SHA256_INIT)
  const w = new Uint32Array(64)

  for (let offset = 0; offset < paddedLen; offset += 64) {
    for (let i = 0; i < 16; i += 1) {
      w[i] = view.getUint32(offset + i * 4, false)
    }
    for (let i = 16; i < 64; i += 1) {
      const s0 = rotr(w[i - 15]!, 7) ^ rotr(w[i - 15]!, 18) ^ (w[i - 15]! >>> 3)
      const s1 = rotr(w[i - 2]!, 17) ^ rotr(w[i - 2]!, 19) ^ (w[i - 2]! >>> 10)
      w[i] = (w[i - 16]! + s0 + w[i - 7]! + s1) >>> 0
    }

    let a = h[0]!
    let b = h[1]!
    let c = h[2]!
    let d = h[3]!
    let e = h[4]!
    let f = h[5]!
    let g = h[6]!
    let hh = h[7]!

    for (let i = 0; i < 64; i += 1) {
      const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25)
      const ch = (e & f) ^ (~e & g)
      const temp1 = (hh + S1 + ch + SHA256_K[i]! + w[i]!) >>> 0
      const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22)
      const maj = (a & b) ^ (a & c) ^ (b & c)
      const temp2 = (S0 + maj) >>> 0

      hh = g
      g = f
      f = e
      e = (d + temp1) >>> 0
      d = c
      c = b
      b = a
      a = (temp1 + temp2) >>> 0
    }

    h[0] = (h[0]! + a) >>> 0
    h[1] = (h[1]! + b) >>> 0
    h[2] = (h[2]! + c) >>> 0
    h[3] = (h[3]! + d) >>> 0
    h[4] = (h[4]! + e) >>> 0
    h[5] = (h[5]! + f) >>> 0
    h[6] = (h[6]! + g) >>> 0
    h[7] = (h[7]! + hh) >>> 0
  }

  const out = new Uint8Array(32)
  const outView = new DataView(out.buffer)
  for (let i = 0; i < 8; i += 1) {
    outView.setUint32(i * 4, h[i]!, false)
  }
  return out
}

/**
 * 将字节数组编码为小写十六进制字符串。
 *
 * @param bytes 原始字节数组
 * @returns 小写十六进制字符串
 */
function bytesToHex(bytes: Uint8Array): string {
  let hex = ''
  for (let i = 0; i < bytes.length; i += 1) {
    hex += bytes[i]!.toString(16).padStart(2, '0')
  }
  return hex
}

/**
 * 同步计算 HMAC-SHA256 十六进制签名（小写，符合 RFC 2104，与后端 Hutool HMacSHA256 完全一致）。
 *
 * @param message 待签名明文字符串
 * @param secret  HMAC 签名密钥
 * @returns 64 位小写十六进制签名
 */
export function hmacSha256Hex(message: string, secret: string = DEFAULT_SIGN_SECRET): string {
  const blockSize = 64
  let keyBytes: Uint8Array = textEncoder.encode(secret)
  if (keyBytes.length > blockSize) {
    keyBytes = sha256Bytes(keyBytes)
  }
  const normalizedKey = new Uint8Array(blockSize)
  normalizedKey.set(keyBytes)

  const oKeyPad = new Uint8Array(blockSize)
  const iKeyPad = new Uint8Array(blockSize)
  for (let i = 0; i < blockSize; i += 1) {
    oKeyPad[i] = normalizedKey[i]! ^ 0x5c
    iKeyPad[i] = normalizedKey[i]! ^ 0x36
  }

  const msgBytes = textEncoder.encode(message)
  const innerInput = new Uint8Array(blockSize + msgBytes.length)
  innerInput.set(iKeyPad, 0)
  innerInput.set(msgBytes, blockSize)
  const innerHash = sha256Bytes(innerInput)

  const outerInput = new Uint8Array(blockSize + innerHash.length)
  outerInput.set(oKeyPad, 0)
  outerInput.set(innerHash, blockSize)
  return bytesToHex(sha256Bytes(outerInput))
}

/**
 * 检测当前浏览器环境是否处于无头浏览器或自动化驱动（Selenium / WebDriver / Puppeteer / Playwright / PhantomJS）之下。
 *
 * @returns 命中自动化爬虫特征返回 true，正常浏览器返回 false
 */
export function isAutomatedBrowser(): boolean {
  if (typeof window === 'undefined' || typeof navigator === 'undefined') {
    return false
  }
  try {
    if (navigator.webdriver === true) {
      return true
    }
    const ua = (navigator.userAgent || '').toLowerCase()
    if (
      ua.includes('headlesschrome') ||
      ua.includes('phantomjs') ||
      ua.includes('selenium') ||
      ua.includes('playwright') ||
      ua.includes('puppeteer')
    ) {
      return true
    }

    const winRecord = window as unknown as Record<string, unknown>
    if (
      '_phantom' in winRecord ||
      'callPhantom' in winRecord ||
      '__nightmare' in winRecord ||
      'domAutomation' in winRecord ||
      'domAutomationController' in winRecord
    ) {
      return true
    }

    const docRecord = document as unknown as Record<string, unknown>
    if (
      '__webdriver_evaluate' in docRecord ||
      '__selenium_unwrapped' in docRecord ||
      '__webdriver_script_fn' in docRecord ||
      '$cdc_asdjflasutopfhvcZLmcfl_' in docRecord
    ) {
      return true
    }

    for (const key of Object.keys(docRecord)) {
      if (key.startsWith('$cdc_') || key.startsWith('__webdriver')) {
        return true
      }
    }
  } catch {
    // 忽略只读宿主环境读取异常
  }
  return false
}

/**
 * 生成 24 位高熵防重放随机串 Nonce。
 *
 * @returns 安全随机十六进制字符串
 */
function generateNonce(): string {
  const bytes = new Uint8Array(12)
  if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
    crypto.getRandomValues(bytes)
  } else {
    for (let i = 0; i < bytes.length; i += 1) {
      bytes[i] = Math.floor(Math.random() * 256)
    }
  }
  return bytesToHex(bytes)
}

/**
 * 生成轻量客户端环境摘要指纹（含自动化特征标记）。
 *
 * @returns 客户端摘要字符串
 */
function buildClientFingerprint(): string {
  const wd = isAutomatedBrowser() ? '1' : '0'
  const lang = typeof navigator !== 'undefined' ? navigator.language || 'unknown' : 'unknown'
  const tz =
    typeof Intl !== 'undefined'
      ? Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
      : 'UTC'
  const scr =
    typeof screen !== 'undefined' ? `${screen.width || 0}x${screen.height || 0}` : '0x0'
  return `v2|wd=${wd}|lang=${lang}|tz=${tz}|scr=${scr}`
}

/**
 * 规范化待签名 API 路径，与后端 {@code AntiCrawlService#normalizePath} 保持逐字符一致。
 *
 * @param requestUrl 请求路径（可能为相对路径或完整 URL）
 * @param baseUrl    Axios 配置的 baseURL（如 `/api`）
 * @returns 去除查询串并解码 UTF-8 后的规范路径
 */
export function normalizeSignPath(requestUrl: string, baseUrl: string = ''): string {
  let raw = (requestUrl || '/').trim()

  if (/^https?:\/\//i.test(raw)) {
    try {
      raw = new URL(raw).pathname
    } catch {
      // 保持原值回退
    }
  } else if (baseUrl && !raw.startsWith(baseUrl)) {
    const cleanBase = baseUrl.endsWith('/') ? baseUrl.slice(0, -1) : baseUrl
    const cleanRel = raw.startsWith('/') ? raw : `/${raw}`
    raw = `${cleanBase}${cleanRel}`
  }

  const queryIdx = raw.indexOf('?')
  if (queryIdx >= 0) {
    raw = raw.slice(0, queryIdx)
  }
  const hashIdx = raw.indexOf('#')
  if (hashIdx >= 0) {
    raw = raw.slice(0, hashIdx)
  }

  try {
    raw = decodeURI(raw)
  } catch {
    // 非法百分号编码时保留原值
  }

  while (raw.startsWith('//')) {
    raw = raw.slice(1)
  }
  return raw.startsWith('/') ? raw : `/${raw}`
}

/**
 * 为单次 API 请求生成完整的反爬虫动态签名请求头（时间戳 + 防重放 Nonce + 指纹 + HMAC-SHA256 签名）。
 *
 * @param method     HTTP 请求方法（如 GET / POST）
 * @param requestUrl 请求相对路径或完整路径
 * @param baseUrl    可选的基准路径前缀（如 `/api`）
 * @returns 包含全部反爬虫校验请求头的对象
 */
export function buildAntiCrawlHeaders(
  method: string | undefined,
  requestUrl: string | undefined,
  baseUrl: string = '',
): AntiCrawlHeaders {
  const normalizedMethod = (method || 'GET').toUpperCase()
  const canonicalPath = normalizeSignPath(requestUrl || '/', baseUrl)
  const ts = String(Date.now())
  const nonce = generateNonce()
  const fp = buildClientFingerprint()
  const payload = `${normalizedMethod}\n${canonicalPath}\n${ts}\n${nonce}\n${fp}`
  const sign = hmacSha256Hex(payload, DEFAULT_SIGN_SECRET)

  return {
    'X-Zhige-Ts': ts,
    'X-Zhige-Nonce': nonce,
    'X-Zhige-Fp': fp,
    'X-Zhige-Sign': sign,
  }
}
