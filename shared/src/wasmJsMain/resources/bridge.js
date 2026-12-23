// Виклики браузера для ЧудоСкан — спільні для версії WebAssembly і запасної JavaScript (старі iPhone).
// Kotlin звертається до них як external fun з @JsName("cw_…"). Згенеровано з колишніх @JsFun.
"use strict";

// main.kt
globalThis.cw_onCoreReady = (then) => globalThis.chudoCoreReady.then(() => then());

// main.kt
globalThis.cw_setPageColor = (argb) => {
        const c = '#' + ((argb >>> 0) & 0xFFFFFF).toString(16).padStart(6, '0');
        document.documentElement.style.background = c;
        document.body.style.background = c;
        const m = document.querySelector('meta[name="theme-color"]');
        if (m) m.setAttribute('content', c);
    };

// ua/chudo/shared/core/NativeCore.web.kt
globalThis.cw_coreCall = (m, a) => globalThis.chudoCore.call(m, a);

// ua/chudo/shared/data/LargeStore.web.kt
globalThis.cw_idbGet = (key, ok, fail) => {
        const db = globalThis.__chudoDb || (globalThis.__chudoDb = new Promise((res, rej) => {
            const r = indexedDB.open('chudoskan', 1);
            r.onupgradeneeded = () => r.result.createObjectStore('kv');
            r.onsuccess = () => res(r.result);
            r.onerror = () => rej(r.error);
        }));
        db.then((d) => {
            const q = d.transaction('kv', 'readonly').objectStore('kv').get(key);
            q.onsuccess = () => q.result == null ? ok(false, '') : ok(true, String(q.result));
            q.onerror = () => fail(String(q.error));
        }).catch((e) => { globalThis.__chudoDb = null; fail(String(e)); });
    };

// ua/chudo/shared/data/LargeStore.web.kt
globalThis.cw_idbPut = (key, has, value, ok, fail) => {
        const db = globalThis.__chudoDb || (globalThis.__chudoDb = new Promise((res, rej) => {
            const r = indexedDB.open('chudoskan', 1);
            r.onupgradeneeded = () => r.result.createObjectStore('kv');
            r.onsuccess = () => res(r.result);
            r.onerror = () => rej(r.error);
        }));
        db.then((d) => {
            const tx = d.transaction('kv', 'readwrite');
            const s = tx.objectStore('kv');
            if (has) s.put(value, key); else s.delete(key);
            tx.oncomplete = () => ok();
            tx.onerror = () => fail(String(tx.error));
        }).catch((e) => { globalThis.__chudoDb = null; fail(String(e)); });
    };

// ua/chudo/shared/data/LargeStore.web.kt
globalThis.cw_navigatorOnline = () => navigator.onLine !== false;

// ua/chudo/shared/Platform.web.kt
globalThis.cw_proxyBase = () => globalThis.CHUDO_PROXY || '';

// ua/chudo/shared/Platform.web.kt
globalThis.cw_browserShare = (text) => { if (navigator.share) navigator.share({ text: text }).catch(() => {}); else if (navigator.clipboard) navigator.clipboard.writeText(text); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_userAgent = () => String(globalThis.navigator && navigator.userAgent || '');

// ua/chudo/shared/Platform.web.kt
globalThis.cw_screenWidth = () => (globalThis.screen && screen.width) | 0;

// ua/chudo/shared/Platform.web.kt
globalThis.cw_screenHeight = () => (globalThis.screen && screen.height) | 0;

// ua/chudo/shared/Platform.web.kt
globalThis.cw_pixelRatio = () => Number(globalThis.devicePixelRatio || 1);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_scanPhoto = (onCode, onError) => globalThis.chudoScan.photo()
        .then((code) => code ? onCode(code) : onError(''))
        .catch((e) => onError(String(e && e.message || e)));

// ua/chudo/shared/Platform.web.kt
globalThis.cw_liveStart = (onCode, onError, onCaps, onAuto) => globalThis.chudoScan.live.start(onCode, onError, onCaps, onAuto);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_liveZoom = (z) => globalThis.chudoScan.live.setZoom(z);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_liveTorch = (on) => globalThis.chudoScan.live.setTorch(on);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_livePlace = (x, y, w, h) => globalThis.chudoScan.live.place(x, y, w, h);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_liveStop = () => globalThis.chudoScan.live.stop();

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsFormatDateTime = (ms) => { const d = new Date(ms); const p = (n) => String(n).padStart(2, '0');
        return p(d.getDate()) + '.' + p(d.getMonth() + 1) + ' о ' + p(d.getHours()) + ':' + p(d.getMinutes()); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsOffsetMinutes = () => -new Date().getTimezoneOffset();

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsTodayYmd = () => { const d = new Date(); return d.getFullYear() * 10000 + (d.getMonth() + 1) * 100 + d.getDate(); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsScanSignal = (sound, vibrate) => {
        if (vibrate && navigator.vibrate) { try { navigator.vibrate(90); } catch (e) {} }
        if (!sound) return;
        try {
            const Ctx = window.AudioContext || window.webkitAudioContext;
            if (!Ctx) return;
            window.__chudoAudio = window.__chudoAudio || new Ctx();
            const ctx = window.__chudoAudio;
            if (ctx.state === 'suspended') ctx.resume();
            const osc = ctx.createOscillator();
            const gain = ctx.createGain();
            osc.type = 'sine';
            osc.frequency.value = 1800;
            const t = ctx.currentTime;
            gain.gain.setValueAtTime(0, t);
            gain.gain.linearRampToValueAtTime(1, t + 0.008);
            gain.gain.setValueAtTime(1, t + 0.122);
            gain.gain.linearRampToValueAtTime(0, t + 0.13);
            osc.connect(gain).connect(ctx.destination);
            osc.start(t);
            osc.stop(t + 0.14);
        } catch (e) {}
    };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsKeepAwake = (on) => {
        try {
            if (!on) { if (window.__chudoWake) window.__chudoWake.release(); window.__chudoWake = null; return; }
            if (!navigator.wakeLock) return;
            navigator.wakeLock.request('screen').then((l) => { window.__chudoWake = l; }).catch(() => {});
        } catch (e) {}
    };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsReloadFresh = () => {
        const go = () => location.reload();
        if (!globalThis.caches) return go();
        caches.keys()
            .then((keys) => Promise.all(keys.filter((k) => k.startsWith('chudoskan-shell')).map((k) => caches.delete(k))))
            .then(go, go);
    };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsOnPopState = (onPop) => window.addEventListener('popstate', () => onPop());

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsPushGuard = () => history.pushState({ chudo: 1 }, '');

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsHistoryBack = () => history.back();

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNow = () => Date.now();

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsLater = (ms, fn) => setTimeout(() => fn(), ms);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsStandalone = () => navigator.standalone === true || (!!window.matchMedia && window.matchMedia('(display-mode: standalone)').matches);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsIos = () => !!(globalThis.chudoKeyboard && globalThis.chudoKeyboard.ios);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsKeyboardTargetSet = (id, x, y, w, h) => { const k = globalThis.chudoKeyboard; if (k) k.targets.set(id, [x, y, w, h]); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsKeyboardTargetRemove = (id) => { const k = globalThis.chudoKeyboard; if (k) k.targets.delete(id); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsCopySet = (id, text, x, y, w, h) => { const k = globalThis.chudoKeyboard; if (k && k.copies) k.copies.set(id, { text, r: [x, y, w, h] }); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsCopyRemove = (id) => { const k = globalThis.chudoKeyboard; if (k && k.copies) k.copies.delete(id); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsPrintSet = (id, x, y, w, h) => { const k = globalThis.chudoKeyboard; if (k && k.prints) k.prints.set(id, { text: "print", r: [x, y, w, h] }); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsPrintRemove = (id) => { const k = globalThis.chudoKeyboard; if (k && k.prints) k.prints.delete(id); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativeCreate = (id, onValue, onFocus, onEnter) => globalThis.chudoKeyboard.nativeCreate(id, onValue, onFocus, onEnter);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativeSet = (id, value, kind, enabled, hint, color, caret) => globalThis.chudoKeyboard.nativeSet(id, value, kind, enabled, hint, color, caret);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativePlace = (id, x, y, w, h) => globalThis.chudoKeyboard.nativePlace(id, x, y, w, h);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativeFont = (id, px, mono) => globalThis.chudoKeyboard.nativeFont(id, px, mono);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativeFocus = (id) => globalThis.chudoKeyboard.nativeFocus(id);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativeRemove = (id) => globalThis.chudoKeyboard.nativeRemove(id);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsNativeReady = () => !!(globalThis.chudoKeyboard && globalThis.chudoKeyboard.nativeCreate);

// ua/chudo/shared/Platform.web.kt
globalThis.cw_passkeyPageHost = () => (globalThis.PublicKeyCredential && globalThis.navigator && navigator.credentials && globalThis.location) ? String(location.hostname || '') : '';

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsPasskeyCreate = (rpId, userId, name, challenge, onDone, onError) => {
        const b = (s) => { s = s.replace(/-/g, '+').replace(/_/g, '/'); while (s.length % 4) s += '='; return Uint8Array.from(atob(s), (c) => c.charCodeAt(0)); };
        const u = (buf) => { let s = ''; for (const x of new Uint8Array(buf)) s += String.fromCharCode(x); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
        navigator.credentials.create({ publicKey: {
            rp: { id: rpId, name: 'ЧудоСкан' },
            user: { id: b(userId), name: name, displayName: name },
            challenge: b(challenge),
            pubKeyCredParams: [{ type: 'public-key', alg: -7 }],
            authenticatorSelection: { authenticatorAttachment: 'platform', residentKey: 'preferred', userVerification: 'required' },
            attestation: 'none',
            timeout: 120000,
        } }).then((c) => onDone(u(c.response.clientDataJSON), u(c.response.attestationObject)))
          .catch((e) => onError(e && (e.name === 'NotAllowedError' || e.name === 'AbortError') ? 'cancel' : String(e && e.message || e)));
    };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsPasskeyGet = (rpId, credentialId, challenge, onDone, onError) => {
        const b = (s) => { s = s.replace(/-/g, '+').replace(/_/g, '/'); while (s.length % 4) s += '='; return Uint8Array.from(atob(s), (c) => c.charCodeAt(0)); };
        const u = (buf) => { let s = ''; for (const x of new Uint8Array(buf)) s += String.fromCharCode(x); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); };
        navigator.credentials.get({ publicKey: {
            rpId: rpId,
            challenge: b(challenge),
            allowCredentials: [{ type: 'public-key', id: b(credentialId) }],
            userVerification: 'required',
            timeout: 120000,
        } }).then((c) => onDone(u(c.response.clientDataJSON), u(c.response.authenticatorData), u(c.response.signature)))
          .catch((e) => onError(e && (e.name === 'NotAllowedError' || e.name === 'AbortError') ? 'cancel' : String(e && e.message || e)));
    };

// ua/chudo/shared/print/Send.web.kt
globalThis.cw_jsPreparePrint = (joined) => {
        if (!document.getElementById('chudo-print-style')) {
            const s = document.createElement('style');
            s.id = 'chudo-print-style';
            s.textContent = '#chudo-print{display:none}' +
                '@media print{@page{size:A4 portrait;margin:0}html,body{margin:0;padding:0;background:#fff}' +
                'body>*:not(#chudo-print){display:none!important}#chudo-print{display:block!important}' +
                '#chudo-print img{width:210mm;height:297mm;display:block;break-after:page;page-break-after:always}}';
            document.head.appendChild(s);
        }
        const old = document.getElementById('chudo-print');
        if (old) old.remove();
        const box = document.createElement('div');
        box.id = 'chudo-print';
        box.innerHTML = joined.split(',').map((p) => '<img alt="" src="data:image/png;base64,' + p + '">').join('');
        document.body.appendChild(box);
    };

// ua/chudo/shared/print/Send.web.kt
globalThis.cw_jsOpenPrint = () => { window.print(); };

// ua/chudo/shared/Platform.web.kt
globalThis.cw_jsInstallHint = () => { if (globalThis.chudoInstallHint) globalThis.chudoInstallHint(); };
