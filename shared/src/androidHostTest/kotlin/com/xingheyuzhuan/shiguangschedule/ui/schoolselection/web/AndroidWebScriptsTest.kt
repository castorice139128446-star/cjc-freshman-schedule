package com.xingheyuzhuan.shiguangschedule.ui.schoolselection.web

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class AndroidWebScriptsTest {
    private val login = "https://ids.cjc.edu.cn/login"
    private val entry = "http://jwgl.cjc.edu.cn/jsxsd/xskb/xskb_list.do"
    private val policy = assertNotNull(SchoolWebPolicy.fromInitialUrl(entry))

    @Test
    fun clicksCasAnchorAfterFillingCredentials() {
        assertLoginClick("login_submit", """
            new Element('a', {id: 'login_submit'}, '登录')
        """)
    }

    @Test
    fun prefersExactLabelOnButtonOverLongerLoginText() {
        assertLoginClick("cas-button", """
            new Element('a', {id: 'long-label', href: '#'}, '使用校园统一身份认证登录'),
            new Element('button', {id: 'cas-button', type: 'button'}, '登 录')
        """)
    }

    @Test
    fun prioritizesVisibleImageSubmitterAndSkipsDisabledSubmitter() {
        assertLoginClick("image-submit", """
            new Element('button', {id: 'disabled', type: 'submit', disabled: ''}, '登录'),
            new Element('button', {id: 'hidden', type: 'submit', visibility: 'hidden'}, '登录'),
            new Element('button', {id: 'cas-button', type: 'button'}, '登录'),
            new Element('input', {id: 'image-submit', type: 'image'})
        """)
    }

    @Test
    fun findsAssociatedControlOutsideFormWithoutClickingUnrelatedControl() {
        assertLoginClick("associated", """
            new Element('a', {id: 'unrelated', outside: true, href: '#'}, '登录'),
            new Element('input', {id: 'associated', outside: true, form: 'login-form', type: 'button', value: 'Login'})
        """)
    }

    @Test
    fun skipsAlternateActionsAndUntrustedTargetsWithoutDirectSubmission() {
        assertLoginClick("", """
            new Element('a', {id: 'forgot', href: '#'}, '忘记密码 / 登录'),
            new Element('a', {id: 'activate', href: '#'}, '账号激活 / 登录'),
            new Element('a', {id: 'remember', href: '#'}, '7天免登录'),
            new Element('button', {id: 'qr', type: 'submit'}, '扫码登录'),
            new Element('a', {id: 'external', href: 'https://example.test/login'}, '登录'),
            new Element('a', {id: 'http-target', href: 'http://jwgl.cjc.edu.cn/login'}, '登录'),
            new Element('button', {id: 'override', type: 'button', formaction: 'https://example.test/'}, '登录')
        """)
    }

    @Test
    fun fillsButDoesNotClickLoginOnHttp() {
        assertLoginClick("", "new Element('button', {id: 'submit', type: 'submit'}, '登录')", entry)
    }

    @Test
    fun guardedImportWithBridgeInitializationReturnsTrueAndSendsTheSessionToken() {
        val origin = assertNotNull(policy.allowedOrigin(entry))
        val importScript = buildImportScript(
            "import-token", "target-table", origin,
            "window.shiguangBridge.showToast(window.currentTableId);"
        )
        val guardedScript = buildAndroidEvaluationScript(importScript, origin.value)
        assertEquals(
            """{"result":"true","messages":[{"action":"showToast","callbackId":null,"payload":"{\"message\":\"target-table\"}","importToken":"import-token"}]}""",
            evaluateImport(guardedScript, origin.value)
        )
        assertEquals("""{"result":"null","messages":[]}""", evaluateImport(guardedScript, "https://example.test"))
        assertEquals("""{"result":"null","messages":[]}""", evaluateImport(guardedScript, origin.value, inFrame = true))
        assertEquals(
            """{"result":"\"bridge-unavailable\"","messages":[]}""",
            evaluateImport(guardedScript, origin.value, hasBridge = false)
        )
    }

    @Test
    fun guardedImportReturnsAnExplicitErrorWhenAdapterThrowsOnStartup() {
        val origin = assertNotNull(policy.allowedOrigin(entry))
        val importScript = buildImportScript("import-token", "target-table", origin, "throw new Error('adapter failure');")
        assertEquals(
            """{"result":"\"script-error\"","messages":[]}""",
            evaluateImport(buildAndroidEvaluationScript(importScript, origin.value), origin.value)
        )
    }

    private fun assertLoginClick(expected: String, controls: String, url: String = login) {
        val script = assertNotNull(AutoFillScript.build("test-user", "test-password", policy, url, autoSubmit = true))
        val result = runInV8(script, """
            const location = new URL(${bridgeJson.encodeToString(url)});
            const clicked = [];
            class Element {
                constructor(tag, attributes, label = '') {
                    this.tag = tag;
                    this.attributes = attributes;
                    this.type = attributes.type;
                    this.textContent = label;
                    this.value = attributes.value || '';
                }
                hasAttribute(name) { return Object.hasOwn(this.attributes, name); }
                getAttribute(name) { return this.hasAttribute(name) ? this.attributes[name] : null; }
                getBoundingClientRect() { return {width: 10, height: 10}; }
                dispatchEvent() {}
                matches(selector) {
                    return selector.split(', ').some(part => {
                        if (part === ':disabled') return this.hasAttribute('disabled');
                        if (part === 'input[name*=user i]') return this.attributes.name === 'username';
                        const [tag, attribute] = part.replace(/["\]]/g, '').split('[');
                        if (tag && tag !== this.tag) return false;
                        if (!attribute) return true;
                        const [key, value] = attribute.split('=');
                        return value === undefined ? this.hasAttribute(key) : this.getAttribute(key) === value;
                    });
                }
                click() {
                    assert.equal(user.value, 'test-user');
                    assert.equal(password.value, 'test-password');
                    clicked.push(this.attributes.id);
                }
            }
            class Form extends Element {
                get action() { return location.href; }
                get elements() { return fields.filter(el => el.form === this && el.type !== 'image'); }
                querySelectorAll(selector) {
                    return fields.filter(el => !el.attributes.outside && el.matches(selector));
                }
                submit() { assert.fail('direct form submission'); }
                requestSubmit() { assert.fail('synthetic form submission'); }
            }
            const form = new Form('form', {});
            form.id = 'login-form';
            const user = new Element('input', {type: 'text', name: 'username'});
            const password = new Element('input', {type: 'password'});
            const fields = [user, password, $controls];
            for (const field of fields) {
                if (field.tag !== 'a' && (!field.attributes.outside || field.attributes.form === form.id)) {
                    field.form = form;
                }
            }
            const document = {
                baseURI: location.href,
                querySelectorAll: selector => fields.filter(el => el.matches(selector))
            };
            const window = {
                location, getComputedStyle: el => ({visibility: el.attributes.visibility || 'visible'})
            };
            window.top = window;
            const timers = [];
            const console = {log() {}, error(...args) { assert.fail(args.join(' ')); }};
            vm.runInNewContext(script, {
                window, document, console, Element, HTMLFormElement: Form, URL, Event,
                setTimeout: callback => timers.push(callback)
            }, {timeout: 2000});
            for (const callback of timers) callback();
            assert.equal(user.value, 'test-user');
            assert.equal(password.value, 'test-password');
            assert.equal(window.__laodaAutoFillDone, true);
            process.stdout.write(clicked.join(','));
        """.trimIndent())
        assertEquals(expected, result)
    }

    private fun evaluateImport(script: String, origin: String, inFrame: Boolean = false, hasBridge: Boolean = true): String =
        runInV8(script, """
            const messages = [];
            const window = {location: {origin: ${bridgeJson.encodeToString(origin)}}};
            window.top = ${if (inFrame) "{}" else "window"};
            if ($hasBridge) window._shiguangNativeBridge = {postMessage: msg => messages.push(JSON.parse(msg))};
            const value = vm.runInNewContext(script, {window}, {timeout: 2000});
            process.stdout.write(JSON.stringify({result: JSON.stringify(value) ?? 'null', messages}));
        """.trimIndent())

    private fun runInV8(script: String, harness: String): String {
        val process = ProcessBuilder("node", "-e", """
            const [script, harness] = JSON.parse(require('node:fs').readFileSync(0, 'utf8'));
            new Function('script', 'assert', 'vm', harness)(script, require('node:assert/strict'), require('node:vm'));
        """.trimIndent()).redirectErrorStream(true).start()
        process.outputStream.bufferedWriter(Charsets.UTF_8).use {
            it.write(bridgeJson.encodeToString(listOf(script, harness)))
        }
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        assertEquals(0, process.waitFor(), output)
        return output
    }
}
