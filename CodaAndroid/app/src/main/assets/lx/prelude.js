/*
 * LX Music 2.0 用户自定义源（音源脚本）的宿主环境。
 * 与上游 Coda 的 LXHostPreload 同协议：给脚本注入 globalThis.lx
 * （EVENT_NAMES / request / on / send / utils / version / env），
 * 网络请求与 md5 / AES / RSA 交给 Kotlin（window.__lxHost）。
 * 本文件由宿主在加载音源脚本之前执行，脚本看不到 __lxHost。
 */
(function () {
  'use strict'
  const bridge = window.__lxHost
  const keyOf = () => window.__lxKey || ''
  const send = (action, data) => bridge.send(keyOf(), action, JSON.stringify(data === undefined ? null : data))

  // ---- 事件 ----
  const EVENT_NAMES = { request: 'request', inited: 'inited', updateAlert: 'updateAlert' }
  const PLATFORMS = ['kw', 'kg', 'tx', 'wy', 'mg', 'qs']
  const PLATFORM_ALIASES = { qsvip: 'qs' }
  const sourceKeys = {}
  let requestHandler = null
  let isInited = false
  let isAlerted = false
  const infoOf = () => window.__lxInfo || {}

  const describe = (source) => {
    if (!source || source.type !== 'music') return null
    return {
      name: typeof source.name === 'string' ? source.name : '',
      actions: Array.isArray(source.actions) ? source.actions.filter((a) => typeof a === 'string') : [],
      qualitys: Array.isArray(source.qualitys) ? source.qualitys.filter((q) => typeof q === 'string') : [],
    }
  }
  const servesMusic = (source) => !!source && source.actions.includes('musicUrl')

  const handleInited = (info) => {
    const sources = {}
    const declared = (info && info.sources) || {}
    for (const platform of PLATFORMS) {
      const source = describe(declared[platform])
      if (source) sources[platform] = source
    }
    for (const key of Object.keys(PLATFORM_ALIASES)) {
      const platform = PLATFORM_ALIASES[key]
      const source = describe(declared[key])
      if (!servesMusic(source) || servesMusic(sources[platform])) continue
      sources[platform] = source
      sourceKeys[platform] = key
    }
    send('inited', { sources })
  }

  // ---- 网络：同步交给原生 OkHttp ----
  const pendingRequests = new Map()
  let requestSeq = 1
  const request = (url, options, callback) => {
    if (typeof options === 'function') { callback = options; options = {} }
    const opts = options || {}
    const id = String(requestSeq++)
    pendingRequests.set(id, callback)
    send('request', {
      id: id,
      url: String(url),
      method: String(opts.method || 'get').toUpperCase(),
      timeout: typeof opts.timeout === 'number' && opts.timeout > 0 ? opts.timeout : 0,
      headers: opts.headers || {},
      body: opts.body === undefined ? null : opts.body,
      form: opts.form || null,
      formData: opts.formData || null,
      binary: opts.binary === true,
    })
    return () => { if (pendingRequests.delete(id)) send('cancel', { id }) }
  }

  const bytesFromBase64 = (text) => {
    const clean = String(text || '').replace(/[^A-Za-z0-9+/]/g, '')
    const binary = atob(clean)
    const bytes = new Uint8Array(binary.length)
    for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i)
    return bytes
  }
  const base64FromBytes = (bytes) => {
    let binary = ''
    for (let i = 0; i < bytes.length; i++) binary += String.fromCharCode(bytes[i])
    return btoa(binary)
  }
  const toBytes = (data) => {
    if (typeof data === 'string') return new TextEncoder().encode(data)
    if (Array.isArray(data) || ArrayBuffer.isView(data)) return new Uint8Array(data)
    if (data instanceof ArrayBuffer) return new Uint8Array(data)
    throw new Error('Unsupported data type: ' + typeof data)
  }

  const handleResponse = (data) => {
    const callback = pendingRequests.get(data.id)
    if (!pendingRequests.delete(data.id) || typeof callback !== 'function') return
    if (data.error) return callback(new Error(data.error), null, null)
    const response = data.response || {}
    if (response.bodyBase64 != null) {
      response.body = bytesFromBase64(response.bodyBase64)
      delete response.bodyBase64
    } else if (typeof response.body === 'string') {
      try { response.body = JSON.parse(response.body) } catch (_) {}
    }
    response.raw = response.body
    callback(null, response, response.body)
  }

  const handleCall = (data) => {
    const fail = (err) => send('reply', { id: data.id, ok: false, error: String((err && err.message) || err || 'failed').slice(0, 300) })
    if (!requestHandler) return fail('脚本没有注册 request 处理器')
    try {
      const source = sourceKeys[data.source] || data.source
      Promise.resolve(requestHandler.call(globalThis.lx, { source: source, action: data.action, info: data.info })).then((result) => {
        if (data.action !== 'musicUrl') throw new Error('Unsupported action')
        if (typeof result === 'string' && /^https?:/i.test(result)) return send('reply', { id: data.id, ok: true, url: result })
        const holder = result && typeof result === 'object' ? result : null
        const address = holder && (holder.url || holder.playUrl || holder.music_url)
        if (typeof address === 'string' && /^https?:/i.test(address)) return send('reply', { id: data.id, ok: true, url: address })
        throw new Error('音源没有返回有效地址')
      }).catch(fail)
    } catch (err) {
      fail(err)
    }
  }

  // ---- 定时器：交给原生，避免脚本忙等 ----
  const timers = new Map()
  let timerSeq = 1
  const fireTimer = (id) => {
    const timer = timers.get(id)
    if (!timer) return
    if (timer.repeat) bridge.setTimeout(keyOf(), id, timer.repeat)
    else timers.delete(id)
    try { timer.callback.apply(undefined, timer.args) } catch (e) { console.error('timer: ' + (e && e.message)) }
  }
  const startTimer = (callback, delay, args, repeat) => {
    if (typeof callback !== 'function') throw new Error('callback required a function')
    const id = timerSeq++
    timers.set(id, { callback: callback, args: args, repeat: repeat })
    bridge.setTimeout(keyOf(), id, Math.max(0, Number(delay) || 0))
    return id
  }
  window.setTimeout = (fn, delay) => startTimer(fn, delay, Array.prototype.slice.call(arguments, 2), 0)
  window.setInterval = (fn, delay) => startTimer(fn, delay, Array.prototype.slice.call(arguments, 2), Math.max(10, Number(delay) || 0))
  window.clearTimeout = window.clearInterval = (id) => { timers.delete(id) }

  // ---- utils ----
  const utils = {
    crypto: {
      md5(text) {
        if (typeof text !== 'string') throw new Error('param required a string')
        return bridge.md5(text)
      },
      randomBytes(size) {
        const bytes = new Uint8Array(size)
        for (let i = 0; i < size; i++) bytes[i] = Math.floor(Math.random() * 256)
        return bytes
      },
      aesEncrypt(buffer, mode, keyBytes, iv) {
        const result = bridge.aesEncrypt(
          base64FromBytes(toBytes(buffer)),
          base64FromBytes(toBytes(keyBytes)),
          iv == null ? '' : base64FromBytes(toBytes(iv)),
          String(mode)
        )
        if (result == null || result === '') throw new Error('aesEncrypt failed')
        return bytesFromBase64(result)
      },
      rsaEncrypt(buffer, publicKey) {
        if (typeof publicKey !== 'string') throw new Error('Invalid RSA key')
        const result = bridge.rsaEncrypt(base64FromBytes(toBytes(buffer)), publicKey)
        if (result == null || result === '') throw new Error('rsaEncrypt failed')
        return bytesFromBase64(result)
      },
    },
    buffer: {
      from(input, encoding) {
        if (typeof input === 'string') {
          switch (encoding) {
            case 'base64': return bytesFromBase64(input)
            case 'hex': return new Uint8Array((input.match(/.{1,2}/g) || []).map((b) => parseInt(b, 16)))
            case 'binary':
            case 'latin1': return new Uint8Array(Array.from(input, (ch) => ch.charCodeAt(0) & 0xff))
            default: return new TextEncoder().encode(input)
          }
        }
        if (Array.isArray(input) || ArrayBuffer.isView(input)) return new Uint8Array(input)
        if (input instanceof ArrayBuffer) return new Uint8Array(input)
        throw new Error('Unsupported input type')
      },
      bufToString(buf, format) {
        const bytes = toBytes(buf)
        switch (format) {
          case 'hex': return Array.from(bytes).map((b) => b.toString(16).padStart(2, '0')).join('')
          case 'base64': return base64FromBytes(bytes)
          case 'binary':
          case 'latin1': return Array.from(bytes).map((b) => String.fromCharCode(b)).join('')
          default: return new TextDecoder('utf-8').decode(bytes)
        }
      },
    },
  }

  const lx = {
    EVENT_NAMES: EVENT_NAMES,
    request: request,
    send(eventName, data) {
      return new Promise((resolve, reject) => {
        if (eventName === EVENT_NAMES.inited) {
          if (isInited) return reject(new Error('Script is inited'))
          isInited = true
          handleInited(data)
          return resolve()
        }
        if (eventName === EVENT_NAMES.updateAlert) {
          if (isAlerted) return reject(new Error('The update alert can only be called once.'))
          isAlerted = true
          if (!data || typeof data.log !== 'string') return reject(new Error('log is required.'))
          send('updateAlert', {
            log: data.log.slice(0, 1024),
            updateUrl: typeof data.updateUrl === 'string' && /^https?:\/\//i.test(data.updateUrl) ? data.updateUrl.slice(0, 1024) : null,
          })
          return resolve()
        }
        reject(new Error('The event is not supported: ' + eventName))
      })
    },
    on(eventName, handler) {
      if (eventName !== EVENT_NAMES.request) return Promise.reject(new Error('The event is not supported: ' + eventName))
      requestHandler = handler
      return Promise.resolve()
    },
    utils: utils,
    get currentScriptInfo() { return infoOf() },
    version: '2.0.0',
    env: 'mobile',
  }

  Object.freeze(lx.EVENT_NAMES)
  Object.freeze(lx.utils.crypto)
  Object.freeze(lx.utils.buffer)
  Object.freeze(lx.utils)
  Object.freeze(lx)
  Object.defineProperty(globalThis, 'lx', { value: lx, writable: false, configurable: false, enumerable: true })

  // ---- 原生 → 脚本 ----
  window.__lxNative = (action, payload) => {
    const data = payload == null ? null : payload
    switch (action) {
      case 'timer': return fireTimer(data)
      case 'response': return handleResponse(data)
      case 'call': return handleCall(data)
      default: return undefined
    }
  }
  window.__lxReady = true
})()
