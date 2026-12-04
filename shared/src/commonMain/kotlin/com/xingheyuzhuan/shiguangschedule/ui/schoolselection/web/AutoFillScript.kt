package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

/**
 * 教务系统登录表单自动填充脚本。
 *
 * 设计思路：
 * - 强智、正方、超星、青果等教务系统的登录页结构各不相同，逐校写死选择器维护成本高，
 *   所以这里用「启发式识别」：按常见的账号/密码输入框特征去找。
 * - 找到后写入值，并派发 input/change 事件 —— 很多页面用 Vue/React 绑定，
 *   光设 value 不触发事件的话，提交时会被判为空。
 * - 默认**只填充不提交**，用户看一眼再点登录；可选用 autoSubmit 自动提交。
 *
 * 安全提示：本脚本由 App 在本地页面注入，账号密码只从本机加密存储读取，不经过网络。
 */
object AutoFillScript {

    /**
     * 生成注入用的 JS。
     *
     * @param username 教务账号（学号）
     * @param password 教务密码
     * @param autoSubmit 填完是否自动提交（默认 false）
     */
    internal fun build(
        username: String,
        password: String,
        policy: SchoolWebPolicy,
        pageUrl: String,
        autoSubmit: Boolean = false
    ): String? {
        val origin = policy.allowedOrigin(pageUrl) ?: return null
        val u = escapeJs(username)
        val p = escapeJs(password)
        return """
        (function() {
            try {
                if (window !== window.top || window.__laodaAutoFillDone) return;

                var ALLOWED_HOST = '${policy.initialHost}';
                var SCHOOL_DOMAIN = ${bridgeJson.encodeToString(policy.schoolDomain)};
                function allowedHost(host) {
                    host = host.toLowerCase();
                    return host === ALLOWED_HOST || (SCHOOL_DOMAIN !== null &&
                        (host === SCHOOL_DOMAIN || host.endsWith('.' + SCHOOL_DOMAIN)));
                }
                function allowedTarget(url) {
                    return (url.protocol === 'http:' || url.protocol === 'https:') &&
                        !url.username && !url.password && allowedHost(url.hostname);
                }
                if (window.location.origin !== '${origin.value}' ||
                        !allowedHost(window.location.hostname)) return;

                function formAction(form) {
                    // A control named "action" can shadow the form's native property.
                    var action = Object.getOwnPropertyDescriptor(HTMLFormElement.prototype, 'action').get.call(form);
                    return new URL(action, window.location.href);
                }

                function allowedForm(form) {
                    if (!form) return false;
                    var action = Element.prototype.getAttribute.call(form, 'action') || window.location.href;
                    if (!allowedTarget(new URL(action, window.location.href)) || !allowedTarget(formAction(form))) return false;
                    var overrides = document.querySelectorAll('button[formaction], input[formaction]');
                    return Array.prototype.every.call(overrides, function(el) {
                        return el.form !== form || (el.type !== 'submit' && el.type !== 'image') ||
                            allowedTarget(new URL(el.formAction, window.location.href));
                    });
                }

                var USER = '$u';
                var PASS = '$p';
                var AUTO_SUBMIT = ${policy.allowsAutoSubmit(pageUrl, autoSubmit)} &&
                    window.location.protocol === 'https:';

                function visible(el) {
                    if (!el) return false;
                    if (el.disabled) return false;
                    if (el.type === 'hidden') return false;
                    var rect = el.getBoundingClientRect();
                    return rect.width > 0 && rect.height > 0;
                }

                function fire(el) {
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    el.dispatchEvent(new Event('blur', { bubbles: true }));
                }

                function setValue(el, val) {
                    if (!el) return false;
                    var desc = Object.getOwnPropertyDescriptor(el.constructor.prototype, 'value');
                    if (desc && desc.set) { desc.set.call(el, val); } else { el.value = val; }
                    return el.value === val;
                }

                // 密码框优先作为锚点，再从它的表单里找账号框
                var pwFields = Array.prototype.slice.call(document.querySelectorAll('input[type=password]')).filter(visible);
                if (pwFields.length === 0) {
                    console.log('[劳大课表] 未找到密码输入框，跳过自动填充');
                    return;
                }

                var pw = pwFields[0];
                var form = pw.form;
                if (!allowedForm(form)) return;

                var userSelectors = [
                    'input[name*=user i]', 'input[id*=user i]',
                    'input[name*=account i]', 'input[id*=account i]',
                    'input[name*=login i]', 'input[id*=login i]',
                    'input[name*=xh i]', 'input[id*=xh i]',
                    'input[name*=name i]', 'input[id*=name i]',
                    'input[type=text]', 'input[type=tel]', 'input[type=email]',
                    'input[type=number]', 'input:not([type])'
                ];

                var userField = null;
                for (var i = 0; i < userSelectors.length && !userField; i++) {
                    var list = Array.prototype.slice.call(form.querySelectorAll(userSelectors[i])).filter(function(el) {
                        return el.form === form && /^(text|tel|email|number|search|url)$/.test(el.type) &&
                            !el.readOnly && visible(el);
                    });
                    if (list.length > 0) userField = list[0];
                }

                if (!userField || pw.readOnly || !setValue(userField, USER) || !setValue(pw, PASS)) return;
                fire(userField);
                fire(pw);
                if (userField.value !== USER || pw.value !== PASS || pw.form !== form || userField.form !== form) return;
                window.__laodaAutoFillDone = true;

                if (AUTO_SUBMIT) {
                    setTimeout(function() {
                        try {
                            if (window.location.protocol !== 'https:' || pw.form !== form ||
                                    !allowedForm(form) || formAction(form).protocol !== 'https:') return;
                            var btn = Array.prototype.find.call(form.elements, function(el) {
                                return (el.type === 'submit' || el.type === 'image') && el.form === form && visible(el);
                            });
                            if (btn) {
                                if (btn.hasAttribute('formaction')) {
                                    var target = new URL(btn.formAction, window.location.href);
                                    if (!allowedTarget(target) || target.protocol !== 'https:') return;
                                }
                                btn.click();
                                console.log('[劳大课表] 已自动点击登录');
                            } else {
                                HTMLFormElement.prototype.submit.call(form);
                                console.log('[劳大课表] 已自动提交表单');
                            }
                        } catch (e) {
                            console.error('[劳大课表] 自动提交失败:', e);
                        }
                    }, 600);
                }
            } catch (e) {
                console.error('[劳大课表] 自动填充异常:', e);
            }
        })();
        """.trimIndent()
    }

    /** 转义成可安全嵌入单引号 JS 字符串的形式 */
    private fun escapeJs(raw: String): String = buildString {
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '\'' -> append("\\'")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                '<' -> append("\\x3C")
                '>' -> append("\\x3E")
                '&' -> append("\\x26")
                else -> append(ch)
            }
        }
    }
}
