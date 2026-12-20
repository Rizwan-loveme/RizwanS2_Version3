package com.srizwan.whatsapp

/**
 * JavaScript injected into web.whatsapp.com (before the page's own scripts where the WebView supports it, otherwise at page start / finish).
 * Android's WebView has no Web Notifications, so this replaces `Notification` (and the service-worker `showNotification`) with a bridge to
 * real Android notifications, reports "granted" for the notification permission, and saves blob downloads (WhatsApp Web's file, photo and video
 * downloads are `blob:` links) through the bridge. Idempotent: running it twice does nothing.
 */
internal object WaScripts {
    val MAIN: String = """
(function(){
  if (window.__waInstalled) return;
  if (!window.WaAndroid) return;   // the bridge is not there yet: page start / finish injects the script again
  window.__waInstalled = true;
  window.__waN = window.__waN || {};

  function send(t, o, key) {
    try {
      o = o || {};
      var ic = o.icon || '';
      if (typeof ic !== 'string' || ic.indexOf('data:') !== 0) ic = '';
      WaAndroid.showNotification(String(t || ''), String(o.body || ''), String(key || ''), ic);
    } catch (e) {}
  }

  function N(title, opts) {
    opts = opts || {};
    this.title = String(title || '');
    this.body = String(opts.body || '');
    this.tag = String(opts.tag || '');
    this.data = opts.data;
    this.icon = opts.icon || '';
    this.onclick = null; this.onshow = null; this.onclose = null; this.onerror = null;
    this._l = {};
    var key = this.tag || (this.title + '|' + Date.now());
    this._key = key;
    window.__waN[key] = this;
    send(this.title, opts, key);
    var self = this;
    setTimeout(function () { try { self.dispatchEvent(new Event('show')); } catch (e) {} }, 0);
  }
  N.prototype.close = function () { try { WaAndroid.cancel(this._key); } catch (e) {} };
  N.prototype.addEventListener = function (t, f) { (this._l[t] = this._l[t] || []).push(f); };
  N.prototype.removeEventListener = function (t, f) { var a = this._l[t] || []; var i = a.indexOf(f); if (i >= 0) a.splice(i, 1); };
  N.prototype.dispatchEvent = function (ev) {
    var h = this['on' + ev.type];
    if (typeof h === 'function') { try { h.call(this, ev); } catch (e) {} }
    (this._l[ev.type] || []).slice().forEach(function (f) { try { f.call(this, ev); } catch (e) {} }, this);
    return true;
  };
  N.requestPermission = function (cb) {
    if (typeof cb === 'function') { try { cb('granted'); } catch (e) {} }
    return Promise.resolve('granted');
  };
  Object.defineProperty(N, 'permission', { get: function () { return 'granted'; } });
  N.maxActions = 2;
  try { Object.defineProperty(window, 'Notification', { value: N, writable: true, configurable: true }); }
  catch (e) { window.Notification = N; }

  // A tap on the Android notification: run the page's own click handler, which opens that chat.
  window.__waNotifClick = function (key) {
    var n = window.__waN && window.__waN[key];
    if (n) { try { n.dispatchEvent(new Event('click')); } catch (e) {} }
  };

  try {
    if (window.ServiceWorkerRegistration && ServiceWorkerRegistration.prototype) {
      ServiceWorkerRegistration.prototype.showNotification = function (t, o) {
        send(t, o, (o && o.tag) || '');
        return Promise.resolve();
      };
    }
  } catch (e) {}

  try {
    if (navigator.permissions && navigator.permissions.query) {
      var oq = navigator.permissions.query.bind(navigator.permissions);
      navigator.permissions.query = function (d) {
        if (d && d.name === 'notifications') {
          return Promise.resolve({ state: 'granted', name: 'notifications', onchange: null,
            addEventListener: function () {}, removeEventListener: function () {} });
        }
        return oq(d);
      };
    }
  } catch (e) {}

  // Blob downloads, sent to Android in 768 KB slices (a multiple of 3, so every slice is clean base64).
  window.__waSaveBlob = function (url, mime, name) {
    name = name || ('WhatsApp-' + Date.now());
    var x = new XMLHttpRequest();
    x.open('GET', url, true);
    x.responseType = 'blob';
    x.onload = function () {
      var blob = x.response;
      if (!blob) return;
      var id = 'd' + Date.now() + Math.random().toString(36).slice(2, 6);
      if (!WaAndroid.beginDownload(id, name, mime || blob.type || '')) return;
      var size = blob.size, step = 3 * 1024 * 256, off = 0;
      (function next() {
        if (off >= size) { WaAndroid.chunk(id, '', true); return; }
        var end = Math.min(off + step, size), fr = new FileReader();
        fr.onloadend = function () {
          var s = String(fr.result || ''), i = s.indexOf(',');
          WaAndroid.chunk(id, s.substring(i + 1), end >= size);
          off = end;
          if (end < size) next();
        };
        fr.onerror = function () { WaAndroid.abortDownload(id); };
        fr.readAsDataURL(blob.slice(off, end));
      })();
    };
    x.send();
  };
  try {
    var oc = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function () {
      try {
        if (this.hasAttribute('download') && /^blob:/.test(this.href)) {
          window.__waSaveBlob(this.href, '', this.getAttribute('download'));
          return;
        }
      } catch (e) {}
      return oc.apply(this, arguments);
    };
    document.addEventListener('click', function (e) {
      var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
      if (a && /^blob:/.test(a.href)) {
        e.preventDefault(); e.stopPropagation();
        window.__waSaveBlob(a.href, '', a.getAttribute('download'));
      }
    }, true);
  } catch (e) {}
})();
"""
}
