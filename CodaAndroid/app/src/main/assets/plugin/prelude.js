/*
 * Coda plugin host prelude.
 * Mirrors the coda.* API described in PluginSDK/GUIDE.md, backed by the
 * Android host bridge (window.__codaHost). Everything is loaded before the
 * plugin script so `module.exports.activate(coda)` sees a complete surface.
 */
(function () {
  'use strict';

  var H = window.__codaHost;
  var seq = 0;
  var pending = new Map();
  var sources = Object.create(null);
  var storageCache = Object.create(null);
  var storageLoaded = false;

  window.__sources = sources;

  function makeError(info) {
    var message = (info && info.message) || '插件调用失败';
    var err = new Error(message);
    err.code = (info && info.code) || 'script';
    return err;
  }

  function b64FromBytes(bytes) {
    var bin = '';
    var chunk = 0x8000;
    for (var i = 0; i < bytes.length; i += chunk) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
    }
    return btoa(bin);
  }

  function bytesFromBase64(text) {
    var bin = atob(text || '');
    var out = new Uint8Array(bin.length);
    for (var i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  function bytesSpec(value) {
    if (value == null) return null;
    if (value instanceof Uint8Array) return { base64: b64FromBytes(value) };
    if (typeof ArrayBuffer !== 'undefined' && value instanceof ArrayBuffer) {
      return { base64: b64FromBytes(new Uint8Array(value)) };
    }
    if (typeof value === 'string') return { text: value };
    if (typeof value === 'object') {
      if (typeof value.hex === 'string') return { hex: value.hex };
      if (typeof value.base64 === 'string') return { base64: value.base64 };
      if (typeof value.text === 'string') return { text: value.text };
    }
    return { text: String(value) };
  }

  function syncCall(name, args) {
    var raw = H.sync(name, JSON.stringify(args === undefined ? null : args));
    var obj;
    try {
      obj = JSON.parse(raw);
    } catch (e) {
      throw makeError({ code: 'script', message: '宿主返回了无法解析的数据' });
    }
    if (obj && obj.ok) return obj.value;
    throw makeError(obj && obj.error);
  }

  function asyncCall(name, args) {
    return new Promise(function (resolve, reject) {
      var id = 'r' + (++seq);
      pending.set(id, { resolve: resolve, reject: reject });
      H.async(name, id, JSON.stringify(args === undefined ? null : args));
    });
  }

  window.__codaAsync = function (id, payload) {
    var entry = pending.get(id);
    if (!entry) return;
    pending.delete(id);
    var obj;
    try {
      obj = JSON.parse(payload);
    } catch (e) {
      entry.reject(makeError({ code: 'script', message: '宿主响应解析失败' }));
      return;
    }
    if (obj && obj.ok) entry.resolve(obj.value);
    else entry.reject(makeError(obj && obj.error));
  };

  // ---------------------------------------------------------------- network

  function headerBag(entries, setCookies) {
    // 宿主回传的 headers 是 { name: "v1, v2" } 这样的对象；插件按 Headers 的语义
    // 用 get/getSetCookie 取 Location、Set-Cookie，所以这里必须先摊平成名字/值对。
    var list = [];
    if (entries) {
      if (Array.isArray(entries)) {
        list = entries;
      } else {
        Object.keys(entries).forEach(function (name) { list.push([name, entries[name]]); });
      }
    }
    var cookiePairs = setCookies || [];
    return {
      get: function (name) {
        var key = String(name).toLowerCase();
        for (var i = 0; i < list.length; i++) {
          if (String(list[i][0]).toLowerCase() === key) return list[i][1];
        }
        return null;
      },
      has: function (name) {
        return this.get(name) !== null;
      },
      forEach: function (fn) {
        list.forEach(function (pair) { fn(pair[1], pair[0]); });
      },
      entries: function () {
        var index = 0;
        var iterator = {
          next: function () {
            if (index >= list.length) return { done: true, value: undefined };
            var pair = list[index++];
            return { done: false, value: [pair[0], pair[1]] };
          }
        };
        iterator[Symbol.iterator] = function () { return iterator; };
        return iterator;
      },
      getSetCookie: function () { return cookiePairs.slice(); }
    };
  }

  function makeResponse(payload) {
    var bodyBytes = null;
    function bytes() {
      if (bodyBytes) return bodyBytes;
      bodyBytes = payload.base64 ? bytesFromBase64(payload.base64) : new TextEncoder().encode(payload.text || '');
      return bodyBytes;
    }
    function text() {
      if (payload.text != null) return payload.text;
      return new TextDecoder('utf-8').decode(bytes());
    }
    return {
      status: payload.status,
      statusText: payload.statusText || '',
      ok: payload.status >= 200 && payload.status < 300,
      url: payload.url || '',
      redirected: !!payload.redirected,
      headers: headerBag(payload.headers, payload.setCookie),
      text: function () { return Promise.resolve(text()); },
      json: function () {
        try { return Promise.resolve(JSON.parse(text())); }
        catch (e) { return Promise.reject(makeError({ code: 'network', message: '响应不是合法 JSON' })); }
      },
      bytes: function () { return Promise.resolve(bytes()); },
      arrayBuffer: function () {
        var b = bytes();
        return Promise.resolve(b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength));
      },
      clone: function () { return makeResponse(payload); }
    };
  }

  function netFetch(input, init) {
    var options = init || {};
    var url = typeof input === 'string' ? input : (input && input.url) || String(input);
    var headers = {};
    if (options.headers) {
      if (typeof options.headers.forEach === 'function' && !Array.isArray(options.headers)) {
        options.headers.forEach(function (value, key) { headers[key] = value; });
      } else {
        Object.keys(options.headers).forEach(function (key) { headers[key] = options.headers[key]; });
      }
    }
    var body = options.body;
    var bodyBase64 = null;
    var multipart = null;
    if (body && body.__codaMultipart) {
      multipart = (body.fields || []).map(function (f) {
        return {
          name: f.name,
          value: bytesSpec(f.value),
          filename: f.filename || null,
          contentType: f.contentType || null
        };
      });
      body = null;
    } else if (body instanceof Uint8Array) {
      bodyBase64 = b64FromBytes(body);
      body = null;
    } else if (typeof URLSearchParams !== 'undefined' && body instanceof URLSearchParams) {
      body = body.toString();
    } else if (body != null && typeof body !== 'string') {
      body = JSON.stringify(body);
    }
    return asyncCall('net.fetch', {
      url: url,
      method: options.method || null,
      headers: headers,
      query: options.query || null,
      json: options.json || null,
      form: options.form || null,
      multipart: multipart,
      body: body == null ? null : body,
      bodyBase64: bodyBase64,
      timeout: options.timeout || null,
      userAgent: options.userAgent || null,
      redirect: options.redirect || null,
      cookies: options.cookies !== false
    }).then(makeResponse);
  }

  // -------------------------------------------------------- crypto / codec

  var cryptoApi = {
    md5: function (data, output) { return syncCall('crypto.hash', { algorithm: 'md5', data: bytesSpec(data), output: output }); },
    sha1: function (data, output) { return syncCall('crypto.hash', { algorithm: 'sha1', data: bytesSpec(data), output: output }); },
    sha256: function (data, output) { return syncCall('crypto.hash', { algorithm: 'sha256', data: bytesSpec(data), output: output }); },
    sha384: function (data, output) { return syncCall('crypto.hash', { algorithm: 'sha384', data: bytesSpec(data), output: output }); },
    sha512: function (data, output) { return syncCall('crypto.hash', { algorithm: 'sha512', data: bytesSpec(data), output: output }); },
    hash: function (algorithm, data, output) {
      return syncCall('crypto.hash', { algorithm: String(algorithm), data: bytesSpec(data), output: output });
    },
    hmac: function (algorithm, key, data, output) {
      return syncCall('crypto.hmac', { algorithm: algorithm, key: bytesSpec(key), data: bytesSpec(data), output: output });
    },
    aes: {
      encrypt: function (data, key, options) {
        options = options || {};
        return syncCall('crypto.aes', {
          op: 'encrypt', data: bytesSpec(data), key: bytesSpec(key), mode: options.mode || 'cbc',
          iv: options.iv ? bytesSpec(options.iv) : null, padding: options.padding !== false,
          output: options.output || 'bytes'
        });
      },
      decrypt: function (data, key, options) {
        options = options || {};
        return syncCall('crypto.aes', {
          op: 'decrypt', data: bytesSpec(data), key: bytesSpec(key), mode: options.mode || 'cbc',
          iv: options.iv ? bytesSpec(options.iv) : null, padding: options.padding !== false,
          output: options.output || 'utf8'
        });
      }
    },
    randomBytes: function (length) {
      var base64 = syncCall('crypto.random', { length: length });
      return bytesFromBase64(base64);
    },
    rsa: {
      // 酷狗的签名用裸 base64 的 SPKI 公钥；padding 可选 pkcs1 / none。
      encrypt: function (data, publicKey, options) {
        options = options || {};
        var value = syncCall('crypto.rsa.encrypt', {
          data: bytesSpec(data),
          key: String(publicKey || ''),
          padding: options.padding || 'pkcs1',
          output: options.output || 'hex'
        });
        return options.output === 'bytes' ? bytesFromBase64(value) : value;
      }
    },
    uuid: function () { return syncCall('crypto.uuid', {}); }
  };

  var codecApi = {
    base64: {
      encode: function (data, options) {
        var value = syncCall('codec.base64.encode', { data: bytesSpec(data), url: !!(options && options.url) });
        return value;
      },
      decode: function (text) {
        return bytesFromBase64(syncCall('codec.base64.decode', { text: String(text) }));
      }
    },
    hex: {
      encode: function (data) { return syncCall('codec.hex.encode', { data: bytesSpec(data) }); },
      decode: function (text) { return bytesFromBase64(syncCall('codec.hex.decode', { text: String(text) })); }
    },
    gzip: {
      decompress: function (data) { return bytesFromBase64(syncCall('codec.gzip.decompress', { data: bytesSpec(data) })); }
    },
    zlib: {
      inflate: function (data, mode) {
        return bytesFromBase64(syncCall('codec.zlib.inflate', { data: bytesSpec(data), mode: mode || 'zlib' }));
      },
      deflate: function (data, mode) {
        return bytesFromBase64(syncCall('codec.zlib.deflate', { data: bytesSpec(data), mode: mode || 'zlib' }));
      }
    },
    concat: function () {
      var parts = Array.prototype.slice.call(arguments).map(bytesSpec);
      return bytesFromBase64(syncCall('codec.concat', { parts: parts }));
    },
    utf8: {
      encode: function (text) { return new TextEncoder().encode(String(text)); },
      decode: function (bytes) {
        if (typeof bytes === 'string') return bytes;
        return new TextDecoder('utf-8').decode(bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes || []));
      }
    }
  };

  // ---------------------------------------------------------------- storage

  function storageLoad() {
    if (storageLoaded) return;
    var snapshot = syncCall('storage.snapshot', {});
    Object.keys(snapshot || {}).forEach(function (key) { storageCache[key] = snapshot[key]; });
    storageLoaded = true;
  }

  var storageApi = {
    get: function (key, fallback) {
      storageLoad();
      return Object.prototype.hasOwnProperty.call(storageCache, key) ? storageCache[key] : fallback;
    },
    set: function (key, value) {
      storageLoad();
      storageCache[key] = value;
      syncCall('storage.set', { key: key, value: value === undefined ? null : value });
    },
    remove: function (key) {
      storageLoad();
      delete storageCache[key];
      syncCall('storage.remove', { key: key });
    },
    keys: function () {
      storageLoad();
      return Object.keys(storageCache);
    }
  };

  var secretsApi = {
    get: function (slot) { return syncCall('secrets.get', { slot: slot }); },
    set: function (slot, value) { syncCall('secrets.set', { slot: slot, value: value }); },
    remove: function (slot) { syncCall('secrets.remove', { slot: slot }); },
    legacy: function (slot) { return syncCall('secrets.get', { slot: slot, legacy: true }); }
  };

  // ------------------------------------------------------------------ misc

  var deviceInfo = syncCall('device.info', {});
  var logApi = {
    debug: function () { syncCall('log.write', { level: 'debug', message: Array.prototype.join.call(arguments, ' ') }); },
    info: function () { syncCall('log.write', { level: 'info', message: Array.prototype.join.call(arguments, ' ') }); },
    warn: function () { syncCall('log.write', { level: 'warn', message: Array.prototype.join.call(arguments, ' ') }); },
    error: function () { syncCall('log.write', { level: 'error', message: Array.prototype.join.call(arguments, ' ') }); }
  };

  var uiApi = {
    toast: function (text) { syncCall('ui.toast', { text: String(text) }); },
    openExternal: function (url) {
      syncCall('ui.open', { url: String(url) });
      return Promise.resolve();
    },
    openWebSession: function (options) {
      var o = options || {};
      return asyncCall('ui.openWebSession', {
        url: String(o.url || ''),
        title: o.title || null,
        userAgent: o.userAgent || null,
        cookies: o.cookies || null,
        finish: o.finish || null
      });
    },
    openPage: function (options) {
      var o = options || {};
      return asyncCall('ui.openPage', {
        url: String(o.url || ''),
        userAgent: o.userAgent || null,
        fetchHosts: o.fetchHosts || []
      }).then(function (pageId) {
        return {
          load: function () { return asyncCall('ui.pageLoad', { pageId: pageId }); },
          evaluate: function (script, args) {
            return asyncCall('ui.pageEvaluate', { pageId: pageId, script: String(script || ''), args: args || {} });
          },
          runScript: function (path) {
            return asyncCall('ui.pageRunScript', { pageId: pageId, path: String(path || '') });
          },
          cookies: function () { return asyncCall('ui.pageCookies', { pageId: pageId }); },
          show: function (options) {
            var s = options || {};
            return asyncCall('ui.pageShow', { pageId: pageId, title: s.title || null });
          },
          hide: function () { return asyncCall('ui.pageHide', { pageId: pageId }); },
          close: function () { return asyncCall('ui.pageClose', { pageId: pageId }); }
        };
      });
    }
  };

  var filesApi = {
    pick: function (options) {
      return asyncCall('files.pick', { types: (options && options.types) || [] });
    },
    describe: function (handle) {
      return asyncCall('files.describe', { handle: String(handle) });
    },
    read: function (handle, offset, length) {
      return asyncCall('files.read', {
        handle: String(handle),
        offset: offset == null ? 0 : offset,
        length: length == null ? null : length
      }).then(bytesFromBase64);
    }
  };

  var i18nApi = {
    text: function (key, values) { return syncCall('i18n.text', { key: key, values: values || null }); }
  };

  function describeCapabilities(capabilities) {
    var out = {};
    Object.keys(capabilities || {}).forEach(function (cap) {
      var impl = capabilities[cap] || {};
      var members = [];
      var values = {};
      Object.keys(impl).forEach(function (key) {
        if (typeof impl[key] === 'function') members.push(key);
        else values[key] = impl[key];
      });
      out[cap] = { members: members, values: values };
    });
    return out;
  }

  function describeAll() {
    var out = {};
    Object.keys(sources).forEach(function (id) { out[id] = describeCapabilities(sources[id].capabilities); });
    return out;
  }

  var sourcesApi = {
    register: function (definition) {
      if (!definition || typeof definition.id !== 'string') {
        throw makeError({ code: 'invalid-argument', message: 'source id 缺失' });
      }
      sources[definition.id] = definition;
      syncCall('sources.registered', { id: definition.id, capabilities: describeCapabilities(definition.capabilities) });
      return {
        changed: function () {
          syncCall('sources.changed', { id: definition.id, capabilities: describeCapabilities(definition.capabilities) });
        }
      };
    },
    error: function (code, message) {
      return makeError({ code: code || 'script', message: message || '插件调用失败' });
    }
  };

  var decryptApi = {
    schemes: function () {
      return { audio: ['qmc', 'qishui'], lyrics: ['qrc', 'krc', 'lrcx'] };
    },
    lyrics: function (format, text) {
      return syncCall('decrypt.lyrics', { format: format, text: text });
    }
  };

  var cookiesApi = {
    list: function (domain) { return syncCall('net.cookies.list', { domain: domain || null }) || []; },
    get: function (name, domain) { return syncCall('net.cookies.get', { name: name, domain: domain || null }); },
    set: function (cookie) { syncCall('net.cookies.set', { cookie: cookie }); },
    remove: function (name, domain) { syncCall('net.cookies.remove', { name: name || null, domain: domain || null }); },
    clear: function () { syncCall('net.cookies.clear', {}); }
  };

  window.coda = {
    version: syncCall('host.version', {}),
    plugin: { id: '', version: '' },
    net: {
      fetch: netFetch,
      cookies: cookiesApi,
      multipart: function (fields) {
        return { __codaMultipart: true, fields: fields || [] };
      },
      upload: function () { return Promise.reject(makeError({ code: 'unsupported', message: 'Android 版暂不支持文件上传' })); }
    },
    crypto: cryptoApi,
    codec: codecApi,
    storage: storageApi,
    secrets: secretsApi,
    device: deviceInfo,
    i18n: i18nApi,
    log: logApi,
    ui: uiApi,
    files: filesApi,
    sources: sourcesApi,
    decrypt: decryptApi
  };

  window.fetch = function (input, init) { return coda.net.fetch(input, init); };
  window.__describe = describeAll;

  // ------------------------------------------------------------------ boot

  window.__boot = function () {
    syncCall('boot.started', {});
    try {
      if (!module || !module.exports || typeof module.exports.activate !== 'function') {
        throw new Error('入口必须导出 module.exports.activate');
      }
      var result = module.exports.activate(window.coda);
      Promise.resolve(result).then(function (deactivate) {
        window.__deactivate = typeof deactivate === 'function' ? deactivate : null;
        syncCall('boot.ok', { sources: Object.keys(sources), capabilities: describeAll() });
      }).catch(function (err) {
        syncCall('boot.error', { message: (err && err.message) || String(err) });
      });
    } catch (err) {
      syncCall('boot.error', { message: (err && err.message) || String(err) });
    }
  };

  window.__invoke = function (requestId, sourceId, capability, member, argsJson) {
    var args = [];
    try { args = JSON.parse(argsJson || '[]'); } catch (e) { args = []; }
    Promise.resolve().then(function () {
      var source = sources[sourceId];
      if (!source || !source.capabilities || !source.capabilities[capability]) {
        throw makeError({ code: 'unsupported', message: '插件没有注册 ' + capability });
      }
      var fn = source.capabilities[capability][member];
      if (typeof fn !== 'function') {
        throw makeError({ code: 'unsupported', message: '插件没有实现 ' + capability + '.' + member });
      }
      return fn.apply(source.capabilities[capability], args);
    }).then(function (value) {
      H.jsDone(requestId, JSON.stringify({ ok: true, value: value === undefined ? null : value }));
    }).catch(function (err) {
      H.jsDone(requestId, JSON.stringify({
        ok: false,
        error: { code: (err && err.code) || 'script', message: (err && err.message) || String(err) }
      }));
    });
  };

  window.__stop = function () {
    if (typeof window.__deactivate === 'function') {
      try { window.__deactivate(); } catch (e) { /* ignore */ }
    }
  };
})();
