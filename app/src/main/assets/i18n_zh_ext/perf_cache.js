(function (rootScope) {
  "use strict";

  const STATIC_WEB_PREFIX = "https://antigravity.static.usercontent.goog/web/";
  const SEMVER_PREFIX_REGEX =
    /^https:\/\/antigravity\.static\.usercontent\.goog\/web\/\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?(?:\+[0-9A-Za-z.-]+)?\//;
  const IMMUTABLE_ASSET_SUFFIX_REGEX =
    /^[^?#]+\.(?:js|mjs|css|woff2?|ttf|otf|svg|png|webp|wasm)(?:\?[^#]*)?$/i;
  const VERSIONED_HTML_SUFFIX_REGEX = /^(?:index\.html)?(?:\?[^#]*)?$/i;

  const BLOCKED_TELEMETRY_PATTERNS = [
    /^https:\/\/csp\.withgoogle\.com(?:\/|$)/i,
    /^https:\/\/play\.google\.com\/log(?:[/?#]|$)/i,
    /^https:\/\/antigravity\.google\.com\/_\/GoogleAntigravity\/(?:cspreport|web-reports)(?:[/?#]|$)/i
  ];
  const TELEMETRY_URL_FILTER_PATTERNS = [
    "https://csp.withgoogle.com/*",
    "https://play.google.com/log*",
    "https://antigravity.google.com/_/GoogleAntigravity/cspreport*",
    "https://antigravity.google.com/_/GoogleAntigravity/web-reports*"
  ];

  const IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable";
  const VERSIONED_HTML_CACHE_CONTROL = "public, max-age=86400";
  const STRIPPED_HEADERS = new Set(["cache-control", "pragma", "expires", "age"]);

  const DEFAULT_WARMUP_URLS = [
    "https://antigravity.google.com/favicon.ico",
    "https://antigravity.static.usercontent.goog/favicon.ico",
    "https://www.gstatic.com/antigravity/logos/favicon.png"
  ];
  const DEFAULT_KEEPALIVE_URLS = [
    "https://antigravity.google.com/favicon.ico",
    "https://antigravity.static.usercontent.goog/favicon.ico"
  ];
  const DEFAULT_TIMEOUT_MS = 4000;
  const DEFAULT_COOLDOWN_MS = 15000;
  const DEFAULT_KEEPALIVE_INTERVAL_MS = 45000;

  const installedCacheListeners = typeof WeakSet === "function" ? new WeakSet() : null;
  const installedTelemetryListeners = typeof WeakSet === "function" ? new WeakSet() : null;
  const statsCallbacks = new Set();
  const perfStats = {
    cacheRewrites: 0,
    blockedTelemetry: 0
  };

  function getPerfStats() {
    return {
      cacheRewrites: perfStats.cacheRewrites,
      blockedTelemetry: perfStats.blockedTelemetry
    };
  }

  function resetPerfStats() {
    perfStats.cacheRewrites = 0;
    perfStats.blockedTelemetry = 0;
  }

  function registerStatsCallback(cb) {
    if (typeof cb === "function") {
      statsCallbacks.add(cb);
    }
  }

  function notifyStatsChanged() {
    if (statsCallbacks.size === 0) {
      return;
    }
    const snapshot = getPerfStats();
    for (const cb of statsCallbacks) {
      try {
        cb(snapshot);
      } catch (_err) {
        // Ignore callback errors
      }
    }
  }

  function hasSetCookieHeader(responseHeaders) {
    if (!Array.isArray(responseHeaders)) {
      return false;
    }
    for (let i = 0; i < responseHeaders.length; i++) {
      const hdr = responseHeaders[i];
      if (hdr && typeof hdr.name === "string" && hdr.name.trim().toLowerCase() === "set-cookie") {
        return true;
      }
    }
    return false;
  }

  function classifyCachePolicy(url, statusCode, responseHeaders) {
    if (
      (statusCode !== 200 && statusCode !== 304) ||
      typeof url !== "string" ||
      !url.startsWith(STATIC_WEB_PREFIX)
    ) {
      return "passthrough";
    }
    if (hasSetCookieHeader(responseHeaders)) {
      return "passthrough";
    }
    const match = url.match(SEMVER_PREFIX_REGEX);
    if (!match) {
      return "passthrough";
    }
    const remainder = url.slice(match[0].length);
    if (IMMUTABLE_ASSET_SUFFIX_REGEX.test(remainder)) {
      return "immutable_asset";
    }
    if (VERSIONED_HTML_SUFFIX_REGEX.test(remainder)) {
      return "versioned_html";
    }
    return "passthrough";
  }

  function rewriteResponseHeaders(url, statusCode, responseHeaders) {
    const headers = Array.isArray(responseHeaders) ? responseHeaders : [];
    const policy = classifyCachePolicy(url, statusCode, headers);
    if (policy === "passthrough") {
      return {
        changed: false,
        policy: "passthrough",
        responseHeaders: headers
      };
    }

    const targetValue =
      policy === "immutable_asset" ? IMMUTABLE_CACHE_CONTROL : VERSIONED_HTML_CACHE_CONTROL;

    let cacheControlMatches = 0;
    let needsRewrite = false;
    const nextHeaders = [];

    for (let i = 0; i < headers.length; i++) {
      const hdr = headers[i];
      if (!hdr || typeof hdr.name !== "string") {
        continue;
      }
      const lowerName = hdr.name.trim().toLowerCase();
      if (STRIPPED_HEADERS.has(lowerName)) {
        if (lowerName === "cache-control" && String(hdr.value || "").trim() === targetValue) {
          cacheControlMatches++;
        } else {
          needsRewrite = true;
        }
        continue;
      }
      nextHeaders.push({ name: hdr.name, value: hdr.value });
    }

    if (cacheControlMatches !== 1) {
      needsRewrite = true;
    }

    nextHeaders.push({
      name: "Cache-Control",
      value: targetValue
    });

    return {
      changed: needsRewrite,
      policy,
      responseHeaders: needsRewrite ? nextHeaders : headers
    };
  }

  function isBlockedTelemetryUrl(url) {
    if (typeof url !== "string" || !url) {
      return false;
    }
    for (let i = 0; i < BLOCKED_TELEMETRY_PATTERNS.length; i++) {
      if (BLOCKED_TELEMETRY_PATTERNS[i].test(url)) {
        return true;
      }
    }
    return false;
  }

  function installCacheInterceptor(browserObj, options) {
    if (options && typeof options.onStatsChanged === "function") {
      registerStatsCallback(options.onStatsChanged);
    }
    const onHeadersReceived =
      browserObj && browserObj.webRequest && browserObj.webRequest.onHeadersReceived;
    if (!onHeadersReceived || typeof onHeadersReceived.addListener !== "function") {
      return false;
    }
    if (installedCacheListeners && installedCacheListeners.has(onHeadersReceived)) {
      return true;
    }

    const listener = function (details) {
      try {
        if (!details) {
          return undefined;
        }
        const res = rewriteResponseHeaders(details.url, details.statusCode, details.responseHeaders);
        if (res.changed) {
          perfStats.cacheRewrites++;
          notifyStatsChanged();
          return { responseHeaders: res.responseHeaders };
        }
      } catch (_err) {
        // Never block a response if header rewriting fails
      }
      return undefined;
    };

    onHeadersReceived.addListener(
      listener,
      { urls: ["https://antigravity.static.usercontent.goog/web/*"] },
      ["blocking", "responseHeaders"]
    );
    if (installedCacheListeners) {
      installedCacheListeners.add(onHeadersReceived);
    }
    return true;
  }

  function installTelemetryBlocker(browserObj, options) {
    if (options && typeof options.onStatsChanged === "function") {
      registerStatsCallback(options.onStatsChanged);
    }
    const onBeforeRequest =
      browserObj && browserObj.webRequest && browserObj.webRequest.onBeforeRequest;
    if (!onBeforeRequest || typeof onBeforeRequest.addListener !== "function") {
      return false;
    }
    if (installedTelemetryListeners && installedTelemetryListeners.has(onBeforeRequest)) {
      return true;
    }

    const listener = function (details) {
      try {
        if (details && isBlockedTelemetryUrl(details.url)) {
          perfStats.blockedTelemetry++;
          notifyStatsChanged();
          return { cancel: true };
        }
      } catch (_err) {
        // Never block requests on unexpected inspector failure
      }
      return undefined;
    };

    onBeforeRequest.addListener(
      listener,
      { urls: TELEMETRY_URL_FILTER_PATTERNS.slice() },
      ["blocking"]
    );
    if (installedTelemetryListeners) {
      installedTelemetryListeners.add(onBeforeRequest);
    }
    return true;
  }

  function bindScopeMethod(scope, methodName, explicitFn, globalFallback) {
    if (typeof explicitFn === "function") {
      return explicitFn;
    }
    if (scope && typeof scope[methodName] === "function") {
      const fn = scope[methodName];
      return (...args) => fn.apply(scope, args);
    }
    if (typeof globalFallback === "function") {
      return (...args) => globalFallback(...args);
    }
    return null;
  }

  function resolveRuntimeTools(fetchFn, opts) {
    const activeFetch = bindScopeMethod(
      rootScope,
      "fetch",
      fetchFn,
      typeof fetch === "function" ? fetch : null
    );
    const AbortControllerCtor =
      opts.AbortController ||
      (rootScope && rootScope.AbortController) ||
      (typeof AbortController !== "undefined" ? AbortController : null);
    const setTimer = bindScopeMethod(
      rootScope,
      "setTimeout",
      opts.setTimeout,
      typeof setTimeout !== "undefined" ? setTimeout : null
    );
    const clearTimer = bindScopeMethod(
      rootScope,
      "clearTimeout",
      opts.clearTimeout,
      typeof clearTimeout !== "undefined" ? clearTimeout : null
    );
    return { activeFetch, AbortControllerCtor, setTimer, clearTimer };
  }

  function fireParallelProbes(urls, tools, timeoutMs) {
    const { activeFetch, AbortControllerCtor, setTimer, clearTimer } = tools;
    const tasks = urls.map((targetUrl) => {
      const controller = AbortControllerCtor ? new AbortControllerCtor() : null;
      let timerId = null;
      if (controller && typeof setTimer === "function") {
        timerId = setTimer(() => {
          try {
            controller.abort();
          } catch (_err) {
            // Ignore abort errors
          }
        }, timeoutMs);
        if (timerId && typeof timerId.unref === "function") {
          timerId.unref();
        }
      }

      const fetchOpts = {
        mode: "no-cors",
        cache: "no-store",
        credentials: "omit"
      };
      if (controller && controller.signal) {
        fetchOpts.signal = controller.signal;
      }

      const cleanup = () => {
        if (timerId !== null && typeof clearTimer === "function") {
          clearTimer(timerId);
          timerId = null;
        }
      };

      try {
        return Promise.resolve(activeFetch(targetUrl, fetchOpts)).then(
          () => {
            cleanup();
            return true;
          },
          () => {
            cleanup();
            return false;
          }
        );
      } catch (_err) {
        cleanup();
        return Promise.resolve(false);
      }
    });

    return Promise.all(tasks).then((outcomes) => ({
      skipped: false,
      count: outcomes.length,
      succeeded: outcomes.filter(Boolean).length
    }));
  }

  function createOriginWarmer(fetchFn, options) {
    const opts = options && typeof options === "object" ? options : {};
    const tools = resolveRuntimeTools(fetchFn, opts);
    const urls =
      Array.isArray(opts.urls) && opts.urls.length > 0
        ? opts.urls.slice()
        : DEFAULT_WARMUP_URLS.slice();
    const cooldownMs =
      Number.isFinite(Number(opts.cooldownMs)) && Number(opts.cooldownMs) >= 0
        ? Number(opts.cooldownMs)
        : DEFAULT_COOLDOWN_MS;
    const timeoutMs =
      Number.isFinite(Number(opts.timeoutMs)) && Number(opts.timeoutMs) > 0
        ? Number(opts.timeoutMs)
        : DEFAULT_TIMEOUT_MS;
    const nowFn = typeof opts.now === "function" ? opts.now : Date.now;

    let hasWarmed = false;
    let lastWarmupAt = 0;

    function warmup(force) {
      const isForced = force === true || Boolean(force && force.force);
      if (typeof tools.activeFetch !== "function") {
        return Promise.resolve({ skipped: true, reason: "no_fetch", count: 0 });
      }
      const now = nowFn();
      if (!isForced && hasWarmed && now - lastWarmupAt < cooldownMs) {
        return Promise.resolve({ skipped: true, reason: "cooldown", count: 0 });
      }

      hasWarmed = true;
      lastWarmupAt = now;
      return fireParallelProbes(urls, tools, timeoutMs);
    }

    return {
      warmup,
      getLastWarmupAt: () => lastWarmupAt
    };
  }

  function createKeepAlivePinger(fetchFn, options) {
    const opts = options && typeof options === "object" ? options : {};
    const tools = resolveRuntimeTools(fetchFn, opts);
    const urls =
      Array.isArray(opts.urls) && opts.urls.length > 0
        ? opts.urls.slice()
        : DEFAULT_KEEPALIVE_URLS.slice();
    const intervalMs =
      Number.isFinite(Number(opts.intervalMs)) && Number(opts.intervalMs) > 0
        ? Number(opts.intervalMs)
        : DEFAULT_KEEPALIVE_INTERVAL_MS;
    const timeoutMs =
      Number.isFinite(Number(opts.timeoutMs)) && Number(opts.timeoutMs) > 0
        ? Number(opts.timeoutMs)
        : DEFAULT_TIMEOUT_MS;
    const navigatorObj =
      opts.navigator ||
      (rootScope && rootScope.navigator) ||
      (typeof navigator !== "undefined" ? navigator : null);

    let running = false;
    let timerId = null;

    function clearScheduled() {
      const clearTimer = tools.clearTimer;
      if (timerId !== null && typeof clearTimer === "function") {
        clearTimer(timerId);
        timerId = null;
      }
    }

    function pingNow() {
      const activeFetch = tools.activeFetch;
      if (typeof activeFetch !== "function") {
        return Promise.resolve({ skipped: true, reason: "no_fetch", count: 0 });
      }
      if (navigatorObj && navigatorObj.onLine === false) {
        return Promise.resolve({ skipped: true, reason: "offline", count: 0 });
      }
      return fireParallelProbes(urls, tools, timeoutMs);
    }

    function scheduleNext() {
      const setTimer = tools.setTimer;
      if (!running || typeof setTimer !== "function") {
        return;
      }
      clearScheduled();
      timerId = setTimer(() => {
        timerId = null;
        if (!running) {
          return;
        }
        pingNow();
        scheduleNext();
      }, intervalMs);
      if (timerId && typeof timerId.unref === "function") {
        timerId.unref();
      }
    }

    function start() {
      if (running) {
        return true;
      }
      running = true;
      scheduleNext();
      return true;
    }

    function stop() {
      running = false;
      clearScheduled();
      return true;
    }

    return {
      start,
      stop,
      isRunning: () => running,
      pingNow
    };
  }

  const api = {
    classifyCachePolicy,
    rewriteResponseHeaders,
    isBlockedTelemetryUrl,
    installCacheInterceptor,
    installTelemetryBlocker,
    createOriginWarmer,
    createKeepAlivePinger,
    getPerfStats,
    resetPerfStats,
    onStatsChanged: registerStatsCallback
  };

  if (rootScope && typeof rootScope === "object") {
    rootScope.AG_PERF_CACHE = api;
  }
  if (typeof module !== "undefined" && module.exports) {
    module.exports = api;
  }
})(typeof globalThis !== "undefined" ? globalThis : this);
