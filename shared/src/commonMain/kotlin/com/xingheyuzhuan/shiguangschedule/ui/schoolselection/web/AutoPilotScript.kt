package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

/**
 * 教务系统「登录后自动回首页」脚本。
 *
 * 只做一件事：登录成功后自动点一次教务首页入口，之后全部交给用户手动操作。
 * 不做任何屏幕提示 —— 提示统一交给 App 的原生底部 Toast（避免重复弹、弹一堆）。
 *
 * 「怎么找到首页入口」按可靠性从高到低尝试：
 *   1. href 特征 —— 强智首页地址一般是 xsMain.jsp / index.jsp / main.jsp，最稳
 *   2. 菜单文字 —— 「首页 / 主页 / 学生首页」
 *   3. title / onclick 属性里的特征词
 * 都找不到就放弃（不猜、不乱点）。
 *
 * ⚠️ href 特征里**绝对不能放 `framework`** —— 强智几乎每个链接都是
 *    `/jsxsd/framework/xxx`，加上它会命中页面上第一个链接把用户点去别处。
 *
 * 安全约束：
 * - 登录页上绝不点击
 * - 只点一次（sessionStorage 记标记）
 * - 页面加载完（readyState 就绪）即可动手，只做一次极短复查防抖
 */
object AutoPilotScript {

    /** 标记：本次会话已经点过首页 */
    const val STEP_KEY = "laoda_pilot_home_done"

    /**
     * 生成注入用的脚本。
     *
     * @param maxStep 兼容旧调用：>=1 时才执行「回首页」这一步
     */
    fun build(maxStep: Int = 1): String = """
    (function() {
        var DONE_KEY = '$STEP_KEY';
        var ENABLED = ${if (maxStep >= 1) "true" else "false"};
        var MAX_POLLS = 120;

        // 找到链接后，隔这么久复查一次确认没变（防抖）；确认后立即点击
        var STABLE_GAP_MS = 400;
        // 兜底：至少观察这么久才允许点，防止 DOM 还在重建
        var MIN_OBSERVE_MS = 500;

        function ssGet(k) { try { return sessionStorage.getItem(k); } catch (e) { return null; } }
        function ssSet(k, v) { try { sessionStorage.setItem(k, v); } catch (e) {} }

        if (!ENABLED || window.__laodaAutoPilotStopped || ssGet(DONE_KEY) === '1' ||
                window.__laodaAutoPilotTimer != null) return;

        var startedAt = Date.now();

        function visible(el) {
            if (!el) return false;
            if (el.disabled) return false;
            var st = window.getComputedStyle ? window.getComputedStyle(el) : null;
            if (st && (st.display === 'none' || st.visibility === 'hidden')) return false;
            var r = el.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
        }

        function txt(el) {
            return ((el.innerText || el.textContent || el.value || '') + '').replace(/\s+/g, '').trim();
        }

        /** 是否还在登录页（有可见密码框） */
        function isLoginPage() {
            var pw = document.querySelector('input[type=password]');
            return !!pw && visible(pw);
        }

        /** 收集所有同源文档（强智常用 frameset，菜单可能在 frame 里） */
        function allDocs() {
            var docs = [document];
            var frames = document.querySelectorAll('iframe,frame');
            for (var i = 0; i < frames.length; i++) {
                try { if (frames[i].contentDocument) docs.push(frames[i].contentDocument); } catch (e) {}
            }
            return docs;
        }

        /** 向上找真正可点击的元素 */
        function clickable(el) {
            var cur = el;
            for (var d = 0; d < 4 && cur; d++) {
                var tag = (cur.tagName || '').toLowerCase();
                if (tag === 'a' || tag === 'button' || cur.onclick) return cur;
                cur = cur.parentElement;
            }
            return el;
        }

        // 首页地址特征（注意：不要放 framework）
        var HREF_KEYS = ['xsmain', 'index.jsp', 'main.jsp'];
        var TEXT_KEYS = ['首页', '主页', '学生首页'];

        function findHome() {
            var docs = allDocs();

            // 策略 1：href 特征
            for (var d = 0; d < docs.length; d++) {
                var links;
                try { links = docs[d].querySelectorAll('a[href]'); } catch (e) { continue; }
                for (var i = 0; i < links.length; i++) {
                    var el = links[i];
                    if (!visible(el)) continue;
                    var href = (el.getAttribute('href') || '').toLowerCase();
                    for (var k = 0; k < HREF_KEYS.length; k++) {
                        if (href.indexOf(HREF_KEYS[k]) !== -1) return el;
                    }
                }
            }

            // 策略 2：菜单文字（取文字最短的，避免点到外层容器）
            var best = null;
            for (var d2 = 0; d2 < docs.length; d2++) {
                var list;
                try { list = docs[d2].querySelectorAll('a,button,li,span,td'); } catch (e) { continue; }
                for (var j = 0; j < list.length; j++) {
                    var e2 = list[j];
                    if (!visible(e2)) continue;
                    var t = txt(e2);
                    if (!t || t.length > 30) continue;
                    for (var k2 = 0; k2 < TEXT_KEYS.length; k2++) {
                        if (t.indexOf(TEXT_KEYS[k2]) !== -1) {
                            if (!best || t.length < best.len) best = { el: e2, len: t.length };
                        }
                    }
                }
            }
            if (best) return clickable(best.el);

            // 策略 3：title / onclick 属性
            for (var d3 = 0; d3 < docs.length; d3++) {
                var all;
                try { all = docs[d3].querySelectorAll('[title],[onclick]'); } catch (e) { continue; }
                for (var m = 0; m < all.length; m++) {
                    var e3 = all[m];
                    if (!visible(e3)) continue;
                    var sig = ((e3.getAttribute('title') || '') + ' ' + (e3.getAttribute('onclick') || '')).toLowerCase();
                    for (var k3 = 0; k3 < HREF_KEYS.length; k3++) {
                        if (sig.indexOf(HREF_KEYS[k3]) !== -1) return clickable(e3);
                    }
                }
            }

            return null;
        }

        function doClick(el) {
            try { el.click(); return true; }
            catch (e) {
                try {
                    var ev = document.createEvent('MouseEvents');
                    ev.initEvent('click', true, true);
                    el.dispatchEvent(ev);
                    return true;
                } catch (e2) { return false; }
            }
        }

        var lastEl = null;
        var lastSeenAt = 0;
        var polls = 0;

        function stop() {
            clearInterval(window.__laodaAutoPilotTimer);
            delete window.__laodaAutoPilotTimer;
            window.__laodaAutoPilotStopped = true;
            window.removeEventListener('pagehide', stop);
            window.removeEventListener('beforeunload', stop);
        }

        function tick() {
            if (ssGet(DONE_KEY) === '1') { stop(); return; }

            // 页面还没解析完就等（比死等更快也更准）
            if (document.readyState === 'loading') return;

            if (isLoginPage()) { lastEl = null; return; }

            var el = findHome();
            if (!el) { lastEl = null; return; }

            var now = Date.now();

            // 第一次看到：只记下，不动手
            if (el !== lastEl) {
                lastEl = el;
                lastSeenAt = now;
                return;
            }

            // 同一个元素，观察够久 + 两次间隔够 → 立即点
            if ((now - startedAt) < MIN_OBSERVE_MS) return;
            if ((now - lastSeenAt) < STABLE_GAP_MS) return;

            if (doClick(el)) {
                ssSet(DONE_KEY, '1');
                stop();
            }
        }

        window.__laodaAutoPilotTimer = setInterval(function() {
            try { tick(); } catch (e) {}
            if (++polls >= MAX_POLLS) stop();
        }, 250);

        window.addEventListener('pagehide', stop);
        window.addEventListener('beforeunload', stop);
    })();
    """.trimIndent()

    /**
     * 查询是否已经点过首页（App 据此决定要不要弹操作引导）。
     */
    fun buildQueryClicked(): String =
        "(function(){try{return sessionStorage.getItem('$STEP_KEY')==='1'?'1':'0';}catch(e){return '0';}})()"

    /** 重置标记（重新登录时用） */
    fun buildReset(): String =
        "(function(){try{sessionStorage.removeItem('$STEP_KEY');}catch(e){}})()"
}
