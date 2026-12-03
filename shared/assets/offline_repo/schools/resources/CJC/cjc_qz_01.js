// 昌吉学院 强智教务系统 (jsxsd) 拾光课程表适配脚本
// 适配页面：http://jwgl.cjc.edu.cn/jsxsd/xskb/xskb_list.do （学期理论课表）
// 基线：shiguang_warehouse/resources/BUPT/bupt_01.js（同为强智 jsxsd，已验证可用）
// 说明：本脚本只解析当前已加载的课表页面，不主动发起任何网络请求。

(function () {
    function toast(message) {
        if (window.shiguangBridge && window.shiguangBridge.showToast) {
            window.shiguangBridge.showToast(message);
        } else {
            console.log(message);
        }
    }

    async function alertUser(title, message) {
        if (window.shiguangBridgePromise && window.shiguangBridgePromise.showAlert) {
            return await window.shiguangBridgePromise.showAlert(title, message, "确定");
        }
        alert(title + "\n" + message);
        return true;
    }

    function normalizeText(text) {
        return String(text || "")
            .replace(/\u00a0/g, " ")
            .replace(/&nbsp;/gi, " ")
            .replace(/[０-９]/g, function (ch) {
                return String.fromCharCode(ch.charCodeAt(0) - 0xFEE0);
            })
            .replace(/[，、]/g, ",")
            .replace(/[－–—~～至到]/g, "-")
            .replace(/[（）]/g, function (ch) {
                return ch === "（" ? "(" : ")";
            })
            .replace(/\s+/g, " ")
            .trim();
    }

    // 强智课表容器在不同版本里 id/class 可能是 kbtable / kbdiv / table
    function findTableRoot(doc) {
        const candidates = [
            "#kbtable",
            "#kbdiv",
            "table#kbtable",
            ".kbtable",
            "#timetable",
            "table[id*='kb']",
            "div[id*='kb'] table"
        ];
        for (let i = 0; i < candidates.length; i++) {
            const node = doc.querySelector(candidates[i]);
            if (node) return node;
        }
        return null;
    }

    // 课表可能直接渲染在当前文档，也可能在 iframe 内
    function findScheduleDocument() {
        if (findTableRoot(document)) return document;

        const frames = Array.from(document.querySelectorAll("iframe"));
        for (const frame of frames) {
            try {
                const frameDoc = frame.contentDocument || frame.contentWindow.document;
                if (frameDoc && findTableRoot(frameDoc)) return frameDoc;
            } catch (e) {
                // 跨域 iframe 直接跳过
            }
        }
        return null;
    }

    function getTitleText(container, title) {
        const node = container.querySelector(
            `font[title="${title}"], span[title="${title}"], div[title="${title}"], td[title="${title}"]`
        );
        return normalizeText(node ? node.textContent : "");
    }

    /**
     * 折叠「同一段子串连续重复」的脏文本。
     * 强智部分页面会把同一位老师/同一个课程名在单元格里重复输出很多遍，
     * 例如「都红梅都红梅都红梅…」（9 遍）或「大学体育1大学体育1」。
     * 这里找出最短的重复前缀并只保留一份，避免超长文本把课程名挤掉。
     */
    function collapseRepeats(text) {
        var s = normalizeText(text);
        if (!s) return s;

        var n = s.length;
        var best = null;
        for (var k = 1; k <= Math.floor(n / 2); k++) {
            if (n % k !== 0) continue;
            var unit = s.substring(0, k);
            var repeated = true;
            for (var i = k; i < n; i += k) {
                if (s.substring(i, i + k) !== unit) { repeated = false; break; }
            }
            if (repeated) { best = unit; break; }
        }
        return best !== null ? best : s;
    }

    // 判断某一行文本是不是周次说明，如「5-18(全部)」「1-16周(单)」「3-4周」「7-10」
    // 注意必须严格匹配，否则会把地点名（如「南1118」）误判成周次
    function isWeekInfoLine(line) {
        var t = normalizeText(line);
        if (!t) return true;
        // 必须成对出现，且数字在 1..30 的合理范围内
        var m = t.match(/^(\d{1,2})-(\d{1,2})(?:\([^)]*\)|周)?/);
        if (!m) return false;
        var a = parseInt(m[1], 10);
        var b = parseInt(m[2], 10);
        return a >= 1 && a <= 30 && b >= a && b <= 30;
    }

    // 判断某一行是不是教室/地点（如「南6116」「南图书馆1101阶梯教室」「南操场」）
    // 匹配楼号/场地格式，不能把「南疆文化」等真实课程仅因以「南」开头就排除。
    function isLocationLine(line) {
        var t = normalizeText(line);
        return /^[东南西北中]\s*\d[\u4e00-\u9fa5A-Za-z0-9]*$/.test(t) ||
            /^[东南西北中]?(图书馆|综合楼|物理楼)(?:\d.*)?$/.test(t) ||
            /^[东南西北中]?(校区|操场|体育馆|体育场)$/.test(t);
    }

    // title 也可能只是「(讲课:8,课程实践:4,线上:31)」等学时提示，并不保证是课名。
    function cleanCourseName(value, teacherName) {
        var text = collapseRepeats(normalizeText(value)).replace(/[●★○◇◆]/g, "").trim();
        var hourField = /(?:讲课|课程实践|实践|实验|线上|线下|理论|总学时|周学时|学时|课时|学分)\s*[:：]\s*\d/;
        // 只去掉带「字段:数字」的学时括注，保留课名本身及普通课程名称中的括号。
        text = text.replace(/\([^()]*\)/g, function (part) { return hourField.test(part) ? "" : part; }).trim();
        text = text.replace(/^(?:课程名称|课程名)\s*[:：]\s*/, "");
        // 通用「字段：编号」说明不是课名，不依赖某一种编号字段的具体叫法。
        if (/^[^:：]{1,32}[:：]\s*[\d\s,，.\-/()]+$/.test(text)) return "";
        if (!text || text === teacherName || hourField.test(text) || isWeekInfoLine(text) || isLocationLine(text)) return "";
        if (/^(?:课程|课程名称|课程名|课程信息|学时说明|学时分配|查看详情|点击查看详情|展开|收起)$/.test(text)) return "";
        if (/^[\s\d\-:：.,，()\/]+$/.test(text)) return "";
        return text;
    }

    // 课名从实际课程正文或明确的课程名称字段读取，通用 tooltip 不作为课名来源。
    function extractCourseName(courseDiv, teacherName) {
        var namedFields = Array.from(courseDiv.querySelectorAll("[title]"));
        for (var field of namedFields) {
            if (/^(课程名称|课程名)$/.test(normalizeText(field.getAttribute("title")))) {
                var named = cleanCourseName(field.textContent, teacherName);
                if (named) return named;
            }
        }
        var clone = courseDiv.cloneNode(true);

        // 页面在每门课后附带隐藏的二维码、通知单、网课、班级、备注和学时。
        // 这些节点即使被页面的「显示通知单编号」开关显示出来，也不属于课程名称。
        Array.from(clone.querySelectorAll(".item-box,script,style,[name='tzdbh'],[name='wkxx'],[name='ktmcstr'],[name='bzstr'],[name='xsks'],[name='jxlmc']")).forEach(function (node) { node.remove(); });
        Array.from(clone.querySelectorAll("[hidden],[aria-hidden='true'],[style]")).forEach(function (node) {
            if (node.hidden || node.getAttribute("aria-hidden") === "true" || node.style.display === "none" || node.style.visibility === "hidden") node.remove();
        });

        Array.from(clone.querySelectorAll("font[title], span[title], div[title], td[title]")).forEach(function (node) {
            // 只移除已知元数据；不能把带课名或学时 tooltip 的真实课程文本一并删除。
            var label = normalizeText(node.getAttribute("title")).replace(/\s/g, "");
            if (/^(老师|教师|授课教师|周次|周次\(节次\)|教室|地点|教学楼|通知单编号|课程代码|课程编号|课程属性|课程类别|课程性质|学时|总学时|学分|教学班|行政班|班级|备注|考核方式)$/.test(label)) node.remove();
        });
        Array.from(clone.querySelectorAll("span")).forEach(function (node) {
            const text = normalizeText(node.textContent);
            if (/^[A-Z]$/.test(text) || /^[●★○◇◆]+$/.test(text)) node.remove();
        });

        const holder = document.createElement("div");
        holder.innerHTML = clone.innerHTML.replace(/<br\s*\/?>/gi, "\n").replace(/<\/(div|p|li)>/gi, "$&\n");
        const lines = holder.textContent
            .split(/\n+/)
            .map(normalizeText)
            .filter(function (line) {
                return line && line !== "-" && !/^\(\d+\)$/.test(line);
            });

        // 逐行提取有效课名候选；不会把低优先级噪声当成兜底课名保存。
        var cleaned = lines
            .map(function (line) { return cleanCourseName(line, teacherName); })
            .filter(function (line) { return !!line; });
        return cleaned[0] || "";
    }

    // 强智课程 div 的 id 形如 "kbcontent1-3-5"，中间数字是星期
    function parseDay(courseDiv, fallbackDay) {
        const id = courseDiv.getAttribute("id") || "";
        let match = id.match(/kbcontent\d*-(\d)-\d+$/i);
        if (match) return parseInt(match[1], 10);
        match = id.match(/-(\d)-\d+$/);
        if (match) return parseInt(match[1], 10);
        return fallbackDay || 0;
    }

    function parseWeeks(weekText) {
        const text = normalizeText(weekText)
            .replace(/\[[^\]]*\]/g, "")
            .replace(/\(周\)/g, "")
            .replace(/周/g, "")
            .replace(/\s/g, "");

        const weeks = new Set();
        text.split(/[;,；]/).forEach(function (part) {
            if (!part) return;
            const isOdd = /单/.test(part);
            const isEven = /双/.test(part);
            const ranges = part.match(/\d+(?:-\d+)?/g) || [];

            ranges.forEach(function (rangeText) {
                const range = rangeText.split("-").map(function (value) {
                    return parseInt(value, 10);
                });
                const start = range[0];
                const end = range.length > 1 ? range[1] : start;
                if (!start || !end || start > end) return;

                for (let week = start; week <= end; week++) {
                    if (isOdd && week % 2 === 0) continue;
                    if (isEven && week % 2 !== 0) continue;
                    weeks.add(week);
                }
            });
        });

        return Array.from(weeks).sort(function (a, b) { return a - b; });
    }

    // 昌吉学院按「大节」排课：第一大节(01,02小节) … 第五大节(09,10小节)。
    // 每个大节内部是连续的一段（小节之间不休息），所以课表就建 5 行，与大节一一对应。
    // 若学校后续调整作息，只需改这里的 startTime / endTime。
    // 2026-2027 学年第一学期「错峰上课」作息时间表。
    //
    // 学校按楼宇错峰：同一个大节，不同楼宇的上下课时间差 30 分钟。
    // 所以不能只用一张作息表 —— 要按每门课教室所在的楼宇取对应那一组时间，
    // 并把结果写进课程的自定义时间（App 会按真实时间做比例渲染）。
    //
    //   大节       A 组（1/3/4 号楼、体育馆）      B 组（2/5/6/7 号楼、图书馆、园丁校区）
    //   1-2 节     09:30 - 11:10                  10:00 - 11:40
    //   3-4 节     11:30 - 13:10                  12:00 - 13:40
    //   5-6 节     15:30 - 17:10                  16:00 - 17:40
    //   7-8 节     17:30 - 19:10                  18:00 - 19:40
    //   9-10 节    20:30 - 22:10                  20:30 - 22:10
    var CJC_TIME_GROUPS = {
        A: {
            label: "A 组（1/3/4 号楼、体育馆）",
            buildings: [1, 3, 4],
            slots: [
                { number: 1, startTime: "09:30", endTime: "11:10" },
                { number: 2, startTime: "11:30", endTime: "13:10" },
                { number: 3, startTime: "15:30", endTime: "17:10" },
                { number: 4, startTime: "17:30", endTime: "19:10" },
                { number: 5, startTime: "20:30", endTime: "22:10" }
            ]
        },
        B: {
            label: "B 组（2/5/6/7 号楼、图书馆、园丁校区）",
            buildings: [2, 5, 6, 7],
            slots: [
                { number: 1, startTime: "10:00", endTime: "11:40" },
                { number: 2, startTime: "12:00", endTime: "13:40" },
                { number: 3, startTime: "16:00", endTime: "17:40" },
                { number: 4, startTime: "18:00", endTime: "19:40" },
                { number: 5, startTime: "20:30", endTime: "22:10" }
            ]
        }
    };

    // 兜底作息（B 组）：识别不出楼宇时用它
    var CJC_TIME_SLOTS = CJC_TIME_GROUPS.B.slots;

    // 从教室名判断属于哪一组错峰时间。
    //
    //   南7410             → 7 号楼   → B 组
    //   南1304             → 1 号楼   → A 组
    //   南4304无机化学实验室 → 4 号楼   → A 组
    //   南图书馆1101阶梯教室 → 图书馆   → B 组
    //   南操场 / 体育馆      → 体育馆   → A 组
    //   综合楼 / 物理楼      → 园丁校区  → B 组
    //
    // 规则：方向字（东南西北中）后面紧跟的第一个数字就是楼号。
    function cjcGroupOfPosition(position) {
        var p = String(position || "");

        if (/体育馆|操场|体育场/.test(p)) return "A";     // 体育馆在 A 组
        if (/图书馆|综合楼|物理楼/.test(p)) return "B";    // 图书馆与园丁校区在 B 组

        var num = null;
        var m = p.match(/^[东南西北中]\s*(\d)/);           // 南7410 → 7
        if (m) {
            num = parseInt(m[1], 10);
        } else {
            m = p.match(/^(\d)/);                          // 7410 → 7
            if (m) num = parseInt(m[1], 10);
        }

        if (num !== null) {
            if (CJC_TIME_GROUPS.A.buildings.indexOf(num) >= 0) return "A";
            if (CJC_TIME_GROUPS.B.buildings.indexOf(num) >= 0) return "B";
        }
        return "B";   // 识别不出就按 B 组
    }

    // 取某一组里第 n 个大节的起止时间
    function cjcSlotOf(group, number) {
        var slots = CJC_TIME_GROUPS[group].slots;
        for (var i = 0; i < slots.length; i++) {
            if (slots[i].number === number) return slots[i];
        }
        return null;
    }

    // 按楼宇给每门课写入真实上下课时间（自定义时间），
    // 返回各组的课程数，用来挑「主用哪一组」当作课表的时间列。
    function applyStaggeredTimes(courses) {
        var stat = { A: 0, B: 0 };

        courses.forEach(function (course) {
            // 体育课按「体育馆」那一组（A 组）算时间，
            // 但**不改动地点文字**，原来写「南操场」就还是「南操场」。
            var group = /体育/.test(course.name) ? "A" : cjcGroupOfPosition(course.position);

            var startSlot = cjcSlotOf(group, course.startSection);
            var endSlot = cjcSlotOf(group, course.endSection) || startSlot;

            if (startSlot) {
                course.isCustomTime = true;
                course.customStartTime = startSlot.startTime;
                course.customEndTime = endSlot.endTime;
                stat[group] += 1;
            }
        });

        return stat;
    }

    var CN_NUM = { "一": 1, "二": 2, "三": 3, "四": 4, "五": 5, "六": 6, "七": 7, "八": 8, "九": 9, "十": 10 };

    // 把课表每行表头里的「第一大节」解析成 1
    function parseBigSectionFromHeader(text) {
        var t = normalizeText(text);
        var m = t.match(/第\s*([一二三四五六七八九十\d]+)\s*大节/);
        if (m) {
            var raw = m[1];
            if (/\d/.test(raw)) return parseInt(raw, 10);
            return CN_NUM[raw] || 0;
        }
        return 0;
    }

    // 把「小节号」折算成大节号：01,02 → 1；03,04 → 2；… 09,10 → 5
    function smallToBigSection(section) {
        return Math.ceil(section / 2);
    }

    // 解析课程所在的大节区间
    function parseBigSections(weekText, headerText) {
        var fromHeader = parseBigSectionFromHeader(headerText);
        if (fromHeader > 0) return [fromHeader, fromHeader];

        var smalls = parseSmallSections(weekText);
        if (smalls.length === 0) return [];
        return [smallToBigSection(smalls[0]), smallToBigSection(smalls[smalls.length - 1])];
    }

    // 从「周次(节次)」里取出小节号，例如 [01-02节] → [1,2]
    function parseSmallSections(weekText) {
        const text = normalizeText(weekText).replace(/\s/g, "");
        const match = text.match(/\[([^\]]+)\]/);
        if (!match) return [];

        const numbers = match[1].match(/\d+/g) || [];
        if (numbers.length === 0) return [];

        const start = parseInt(numbers[0], 10);
        const end = parseInt(numbers[numbers.length - 1], 10);
        if (!start || !end || start > end) return [];

        const sections = [];
        for (let section = start; section <= end; section++) {
            sections.push(section);
        }
        return sections;
    }

    function parseCourseDiv(courseDiv, fallbackDay, headerText) {
        const rawText = normalizeText(courseDiv.textContent);
        if (!rawText || rawText === "&nbsp;" || rawText.length < 2) return null;

        // 先拿到老师名（并折叠重复），再据此提取课程名，避免把老师名当成课程名
        const rawTeacher = getTitleText(courseDiv, "老师") || getTitleText(courseDiv, "教师") || getTitleText(courseDiv, "授课教师");
        const teacher = collapseRepeats(rawTeacher);
        const name = extractCourseName(courseDiv, teacher);
        const weekText = getTitleText(courseDiv, "周次(节次)") || getTitleText(courseDiv, "周次");
        const position = getTitleText(courseDiv, "教室") || getTitleText(courseDiv, "地点") || "未知地点";
        const weeks = parseWeeks(weekText);
        const bigSections = parseBigSections(weekText, headerText);
        const day = parseDay(courseDiv, fallbackDay);

        if (!name && day && weeks.length > 0 && bigSections.length > 0) {
            throw new Error("未能识别真实课程名称，已停止导入，原有课表未更改。请反馈该课表页面。");
        }
        if (!name || !day || weeks.length === 0 || bigSections.length === 0) return null;

        return {
            name: name,
            teacher: (teacher && teacher !== name) ? teacher : "未知教师",
            position: position,
            day: day,
            startSection: bigSections[0],
            endSection: bigSections[bigSections.length - 1],
            weeks: weeks
        };
    }

    function mergeCourses(courses) {
        const map = new Map();

        courses.forEach(function (course) {
            const key = [
                course.name,
                course.teacher,
                course.position,
                course.day,
                course.startSection,
                course.endSection
            ].join("|");

            if (!map.has(key)) {
                map.set(key, {
                    name: course.name,
                    teacher: course.teacher,
                    position: course.position,
                    day: course.day,
                    startSection: course.startSection,
                    endSection: course.endSection,
                    weeks: course.weeks.slice()
                });
                return;
            }

            const existing = map.get(key);
            existing.weeks = Array.from(new Set(existing.weeks.concat(course.weeks)));
        });

        return Array.from(map.values())
            .map(function (course) {
                course.weeks = course.weeks.sort(function (a, b) { return a - b; });
                return course;
            })
            .sort(function (a, b) {
                return a.day - b.day ||
                    a.startSection - b.startSection ||
                    a.name.localeCompare(b.name);
            });
    }

    // 强智可能把多门分周课程放进同一个 kbcontent，不能只取第一组教师/周次/教室。
    // 用 DOM Range 保留各段原有标签；第一门课以外不继承容器上第一门课的 title。
    function splitCourseRecords(courseDiv) {
        const fields = Array.from(courseDiv.querySelectorAll("font[title],span[title],div[title],td[title]"));
        function role(node) { return normalizeText(node.getAttribute("title")).replace(/\s/g, ""); }
        const weekNodes = fields.filter(function (node) {
            return /^(周次|周次\(节次\))$/.test(role(node));
        });
        if (weekNodes.length <= 1) return [courseDiv];

        const doc = courseDiv.ownerDocument;
        const separators = Array.from(courseDiv.querySelectorAll("hr"));
        // 真实页面用文本「---------------------」分课；边界应在整门课的尾部说明之后。
        const textWalker = doc.createTreeWalker(courseDiv, 4);
        let textNode;
        while ((textNode = textWalker.nextNode())) {
            if (/^-{3,}$/.test(normalizeText(textNode.textContent))) separators.push(textNode);
        }
        separators.sort(function (a, b) { return before(a, b) ? -1 : before(b, a) ? 1 : 0; });
        const locations = fields.filter(function (node) { return /^(教室|地点)$/.test(role(node)); });
        function before(a, b) { return !!(a.compareDocumentPosition(b) & 4); }
        const records = [];
        let previousEnd = null;
        for (let index = 0; index < weekNodes.length; index++) {
            const nextWeek = weekNodes[index + 1];
            let boundary = null;
            if (nextWeek) {
                boundary = separators.find(function (node) {
                    return before(weekNodes[index], node) && before(node, nextWeek);
                }) || locations.find(function (node) {
                    return before(weekNodes[index], node) && before(node, nextWeek);
                });
                if (!boundary) {
                    throw new Error("同一时段有多门课程，但课程分隔信息不完整。已停止导入，请反馈该课表页面。");
                }
            }
            const range = doc.createRange();
            range.selectNodeContents(courseDiv);
            if (previousEnd) range.setStartAfter(previousEnd);
            if (boundary) {
                if (boundary.nodeType === 3 || boundary.tagName.toLowerCase() === "hr") range.setEndBefore(boundary);
                else range.setEndAfter(boundary);
            }
            const record = courseDiv.cloneNode(false);
            if (index > 0) record.removeAttribute("title");
            record.appendChild(range.cloneContents());
            records.push(record);
            previousEnd = boundary;
        }
        return records;
    }

    function parseCourses(doc) {
        const table = findTableRoot(doc);
        if (!table) return [];

        const courses = [];
        Array.from(table.querySelectorAll("tr")).forEach(function (row) {
            // 行首单元格通常是「第一大节 (01,02小节) 10:00-11:40」，用它判定大节号
            const headerCell = row.querySelector("th") || row.querySelector("td");
            const headerText = normalizeText(headerCell ? headerCell.textContent : "");

            const cells = Array.from(row.querySelectorAll("td"));
            cells.forEach(function (cell, index) {
                const fallbackDay = index + 1;
                Array.from(cell.querySelectorAll("div.kbcontent")).forEach(function (courseDiv) {
                    // 嵌套容器只处理最内层；淡化/隐藏的后续周次课程也要按实际周次导入。
                    // 重复的完整记录统一交给 mergeCourses 去重，不依据页面样式丢课。
                    if (courseDiv.querySelector("div.kbcontent")) return;
                    const records = splitCourseRecords(courseDiv);
                    records.forEach(function (record) {
                        const course = parseCourseDiv(record, fallbackDay, headerText);
                        if (!course && records.length > 1) {
                            throw new Error("同一时段的课程未能全部解析，已停止导入，请反馈该课表页面。");
                        }
                        if (course) courses.push(course);
                    });
                });
            });
        });

        return mergeCourses(courses);
    }

    // 昌吉学院作息为固定值，不再从页面表头解析（页面格式各异，容易解析失败）。
    // 传入组名（"A" / "B"）取对应那一组错峰时间；不传则用兜底的 B 组。
    function parseTimeSlots(doc, group) {
        var slots = CJC_TIME_GROUPS[group] ? CJC_TIME_GROUPS[group].slots : CJC_TIME_SLOTS;
        return slots.map(function (slot) {
            return {
                number: slot.number,
                startTime: slot.startTime,
                endTime: slot.endTime
            };
        });
    }

    /**
     * 推算开学日期。
     *
     * 优先读页面上明确写出的「当前周次」（见 detectCurrentWeek），
     * 读不到才回退到旧逻辑 —— 假设导入时课表里最早的周次就是「当前周」。
     * 旧假设在「课表最早只排到第 5 周、而实际已是第 7 周」时会晚算两周，
     * 所以页面上的当前周永远优先。
     *
     * 若推算结果与今天相差过大（超过 30 周，说明周次口径异常），则回退到当年 9 月 1 日。
     */
    /**
     * 【临时】老板指定：开学日期一律按 2026-09-01 算。
     *
     * 教务页面的「学年学期」下拉里列着多个学期（含未来学期），自动判断容易踩坑
     * （实测曾把 2027-2028-2 当成当前学期 → 算出 2028-02-20）。
     * 所以先写死；将来要做「每学期自动切换」时，把下面的自动逻辑接回来即可。
     */
    var DEFAULT_SEMESTER_START = "2026-09-01";

    function deriveSemesterStartDate(courses) {
        return DEFAULT_SEMESTER_START;

        // ---- 以下自动判断逻辑暂时不执行，保留备用 ----
        var today = new Date();
        today.setHours(0, 0, 0, 0);

        var allWeeks = courses.flatMap(function (course) { return course.weeks; });
        if (!allWeeks.length) return null;

        // 页面读不到开课时间时的默认开学日：
        //   上学期（秋季）→ 当年 9 月 1 日
        //   下学期（春季）→ 次年 2 月 20 日
        // 学期判断见 detectSemesterTerm()。
        function defaultSemesterStart() {
            var info = detectSemesterTerm(today);

            if (info.term === 2) {
                // 下学期：学年的第二个年份的 2 月
                return new Date(info.startYear + 1, 1, SPRING_START_DAY);
            }
            // 上学期：学年的第一个年份的 9 月 1 日
            return new Date(info.startYear, 8, 1);
        }

        // 唯一可靠的来源：页面上**真的写出来**的「当前周次」。
        //
        // ⚠️ 必须判 source === "page"：resolveCurrentWeek 在页面读不到时，
        //    会把「课表最早周次」塞进 week 返回（那是回退值，不是事实）。
        //    只判 isFinite(week) 会让它冒充当前周 —— 实测后果就是
        //    「前 4 周没课」时把第 5 周当成当前周，开学日算晚两周。
        var resolved = resolveCurrentWeek(courses);
        var currentWeek = resolved.week;

        if (resolved.source === "page" && isFinite(currentWeek) && currentWeek >= 1) {
            var d = new Date(today.getTime());
            d.setDate(d.getDate() - (currentWeek - 1) * 7);

            var diffDays = Math.abs((today.getTime() - d.getTime()) / 86400000);
            if (diffDays <= 210) {
                return formatDate(d);
            }
        }

        // 页面没写开课时间 → 用默认开学日（上学期 9/1、下学期 2/20）。
        // 实测确认：昌吉强智的课表页**不输出当前周**（周次下拉默认「(全部)」、
        // 无 selected 标记、无 currentWeek 变量），所以这里就是常态路径。
        return formatDate(defaultSemesterStart());
    }

    /** 下学期（春季）默认开学日：2 月 20 日。若学校实际日期不同，改这一个数即可。 */
    var SPRING_START_DAY = 20;

    /**
     * 判断当前是上学期还是下学期，并取出「学年起始年」。
     *
     * 页面上的「学年学期」形如 `2026-2027-1`：
     *   末位 1 = 上学期（当年 9 月开学）、2 = 下学期（次年 2 月开学）。
     *
     * ⚠️ 不能取「第一个匹配」：教务的学年学期下拉里**列着一串学期（含未来学期）**，
     *    例如同时存在 2026-2027-1 / 2026-2027-2 / 2027-2028-1 / 2027-2028-2。
     *    早期实现取第一个匹配，撞上未来的 2027-2028-2 → 算出 2028-02-20 的错误开学日。
     *
     * 正确做法：把所有候选的「开学日」都算出来，选**不晚于今天、且最贴近今天**的那个；
     * 若候选全在未来（异常情况），取最早的那个。
     */
    function detectSemesterTerm(today) {
        var docs = [];
        try {
            docs = collectAccessibleDocs() || [];
        } catch (e) {
            docs = [];
        }

        var candidates = [];
        var re = /(\d{4})\s*[-–—~]\s*(\d{4})\s*[-–—]\s*([12])/g;

        for (var i = 0; i < docs.length; i++) {
            var text = "";
            try {
                text = (docs[i].body ? docs[i].body.innerText : "") || "";
            } catch (e) {
                text = "";
            }

            re.lastIndex = 0;
            var m;
            while ((m = re.exec(text)) !== null) {
                var startYear = Number(m[1]);
                var termNo = Number(m[3]);
                if (!isFinite(startYear) || !isFinite(termNo)) continue;
                candidates.push({
                    startYear: startYear,
                    term: termNo,
                    date: semesterStartDateOf(startYear, termNo)
                });
            }
        }

        if (candidates.length) {
            var best = null;
            for (var j = 0; j < candidates.length; j++) {
                // 只考虑「已经开学了」的学期
                if (candidates[j].date.getTime() > today.getTime()) continue;
                if (!best || candidates[j].date.getTime() > best.date.getTime()) {
                    best = candidates[j];
                }
            }
            // 全都在未来（页面只列了未来学期）：退而取最早的那个
            if (!best) {
                for (var k = 0; k < candidates.length; k++) {
                    if (!best || candidates[k].date.getTime() < best.date.getTime()) {
                        best = candidates[k];
                    }
                }
            }
            if (best) return { term: best.term, startYear: best.startYear };
        }

        // 页面拿不到「学年学期」：按月份粗略判断（春季学期一般在 2~7 月）
        var month = today.getMonth() + 1;
        var term = (month >= 2 && month <= 7) ? 2 : 1;
        return { term: term, startYear: today.getFullYear() };
    }

    /** 由「学年起始年 + 学期号」算出该学期的开学日：上学期 9/1、下学期次年 2/20 */
    function semesterStartDateOf(startYear, term) {
        if (term === 2) {
            return new Date(startYear + 1, 1, SPRING_START_DAY);
        }
        return new Date(startYear, 8, 1);
    }

    /** 记录本次导入的周次判定结果，供导入完成提示使用。 */
    var lastWeekResolution = null;

    function formatDate(date) {
        var y = date.getFullYear();
        var m = String(date.getMonth() + 1).padStart(2, "0");
        var day = String(date.getDate()).padStart(2, "0");
        return y + "-" + m + "-" + day;
    }

    /** 周次合法范围：强智一学期最多 30 周。 */
    var MIN_VALID_WEEK = 1;
    var MAX_VALID_WEEK = 30;

    /** 把任意值解析成合法周次，失败返回 null（「全部」「0」「--」等一律视为无效）。 */
    function toWeekNumber(raw) {
        if (raw === null || raw === undefined) return null;
        var m = String(raw).match(/(\d{1,2})/);
        if (!m) return null;
        var n = parseInt(m[1], 10);
        if (!isFinite(n) || n < MIN_VALID_WEEK || n > MAX_VALID_WEEK) return null;
        return n;
    }

    /**
     * 判断一条文本是不是「周次范围」而不是「当前第 N 周」。
     * 例如课表右上角的「本学期共20周」、单元格里的「1-16周」「5-18(全部)」都要跳过，
     * 否则会把学期总周数或课程周次当成当前周。
     */
    function isWeekRangeText(text) {
        var t = normalizeText(text);
        if (!t) return true;
        if (/\d\s*[-~至到]\s*\d/.test(t)) return true;      // 5-18 / 1~16 / 第1至16周
        if (/(共|总|合计)\s*\d{1,2}\s*周/.test(t)) return true; // 本学期共20周
        if (/周\s*数/.test(t)) return true;                   // 周数：20
        return false;
    }

    /** 从一条文本里抽「第 N 周」中的 N，跳过周次范围与总周数说明。 */
    function extractCurrentWeekFromText(text) {
        var t = normalizeText(text);
        if (!t || isWeekRangeText(t)) return null;
        var m = t.match(/第\s*(\d{1,2})\s*周/);
        if (!m) return null;
        return toWeekNumber(m[1]);
    }

    /**
     * 收集「当前可访问的全部文档」：顶层文档 + 所有同源 iframe。
     *
     * 强智 jsxsd 的课表在 iframe 里，而「周次」下拉框在上一层框架的查询条上，
     * 只查课表所在的那个 document 会一个 select 都找不到（实测就是如此），
     * 所以「当前周」必须在所有框架里找。跨域 iframe 直接跳过。
     */
    function collectAccessibleDocs() {
        var docs = [document];
        var seen = [];
        function walk(win, depth) {
            if (!win || depth > 3) return;
            var frames;
            try {
                frames = Array.from(win.document.querySelectorAll("iframe,frame"));
            } catch (e) {
                return;
            }
            frames.forEach(function (frame) {
                var frameDoc = null;
                try {
                    frameDoc = frame.contentDocument || (frame.contentWindow && frame.contentWindow.document);
                } catch (e) {
                    frameDoc = null; // 跨域 iframe 跳过
                }
                if (!frameDoc || seen.indexOf(frameDoc) >= 0) return;
                seen.push(frameDoc);
                docs.push(frameDoc);
                try {
                    walk(frame.contentWindow, depth + 1);
                } catch (e) {
                    // 拿不到 contentWindow 就算了
                }
            });
        }
        try {
            walk(window, 0);
        } catch (e) {
            // 顶层就异常的话，至少返回顶层文档
        }
        return docs;
    }

    /** 去掉 script/style，避免把页面里内联脚本的数字当成可见文本。 */
    function visibleText(node) {
        if (!node) return "";
        var clone;
        try {
            clone = node.cloneNode(true);
        } catch (e) {
            return "";
        }
        Array.from(clone.querySelectorAll("script,style,noscript")).forEach(function (n) {
            if (n.parentNode) n.parentNode.removeChild(n);
        });
        return normalizeText(clone.textContent || "");
    }

    /** 显式写着「周」的文本，用它防止把学年学期（2026-2027-1）误当成周次。 */
    function looksLikeWeekText(text) {
        var t = normalizeText(text);
        if (!t) return false;
        return /周/.test(t) || /week/i.test(t);
    }

    /** 判一条「值」能不能当周次：必须是纯 1~2 位数字（2026-2027-1 这类一律拒绝）。 */
    function toPlainWeek(raw) {
        if (raw === null || raw === undefined) return null;
        var t = String(raw).trim();
        if (!/^\d{1,2}$/.test(t)) return null;
        return toWeekNumber(t);
    }

    /**
     * 从一条 option 里读「当前周」，读不到返回 null。
     *
     * 强智的周次下拉里第一项是「(全部)」（value 为空），选项文本前后带大量换行缩进，
     * 还有「第N周」这种纯周次标签——它们只是筛选器的候选项，并不代表「当前周」，
     * 所以必须严进：只有 value 是纯数字、且文本能对上这个数字时才认。
     */
    function readSelectWeekOption(opt) {
        if (!opt) return null;
        var value = toPlainWeek(opt.value);
        if (value === null) return null;                 // (全部) / 0 / 空 / 学年学期 一律不算
        var text = normalizeText(opt.textContent);
        if (!text) return null;                          // 文本对不上，宁可当没读到
        var fromText = extractCurrentWeekFromText(text);
        if (fromText !== null) return fromText === value ? value : null;
        return /^\d{1,2}$/.test(text) && parseInt(text, 10) === value ? value : null;
    }

    /**
     * 检测值是否离谱（脚本里写死的 week=1 之类）。
     * 与课表周次区间比较：落在 [1, maxWeek+1] 之外就不采信。
     */
    function isPlausibleWeek(week, minWeek, maxWeek) {
        if (week === null || !isFinite(week)) return false;
        if (minWeek !== null && week < minWeek) return false;
        if (maxWeek !== null && week > maxWeek + 1) return false;
        return true;
    }

    /**
     * 收集页面上所有「可能是当前周」的候选值，按可靠程度从高到低排列。
     *
     * 注意：必须遍历所有同源框架 —— 实测课表在 iframe 里，而「周次」下拉框
     * 在上一层框架的查询条上，只看课表那个 document 是找不到的。
     * 返回数组，元素形如 { week, rule, raw }；是否可信交给 detectCurrentWeek 校验。
     */
    function collectWeekCandidates() {
        var docs = collectAccessibleDocs();
        var cands = [];

        // ---- 1) 周次下拉框（select）的选中项：排除「全部 / 0 / 学年学期」这类干扰项 ----
        for (var f = 0; f < docs.length; f++) {
            var selList = Array.from(docs[f].querySelectorAll("select"));
            for (var i = 0; i < selList.length; i++) {
                var sel = selList[i];
                var opt = sel.options && sel.selectedIndex >= 0 ? sel.options[sel.selectedIndex] : null;
                var week = readSelectWeekOption(opt);
                if (week === null) continue;
                if (isWeekRangeText(opt.textContent)) continue;
                cands.push({
                    week: week,
                    rule: "select#" + (sel.id || sel.name || i) + " 的选中项",
                    raw: "value=" + normalizeText(opt.value) + " text=" + normalizeText(opt.textContent)
                });
            }
        }

        // ---- 2) 显式标记：option[selected] / input[name*=week] / [data-week] ----
        for (var f2 = 0; f2 < docs.length; f2++) {
            Array.from(docs[f2].querySelectorAll("option[selected]")).forEach(function (marked) {
                var w2 = extractCurrentWeekFromText(marked.textContent);
                if (w2 === null && looksLikeWeekText(marked.textContent)) w2 = toPlainWeek(marked.value);
                if (w2 === null) return;
                cands.push({
                    week: w2,
                    rule: "option[selected]",
                    raw: "value=" + normalizeText(marked.value) + " text=" + normalizeText(marked.textContent)
                });
            });
        }

        for (var f3 = 0; f3 < docs.length; f3++) {
            Array.from(docs[f3].querySelectorAll(
                "input[name*='week' i],input[id*='week' i],input[data-week]"
            )).forEach(function (input) {
                var w3 = toPlainWeek(input.value)
                    || toWeekNumber(input.getAttribute("data-week"))
                    || extractCurrentWeekFromText(input.getAttribute("title"))
                    || extractCurrentWeekFromText(input.getAttribute("placeholder"));
                if (w3 === null) return;
                cands.push({
                    week: w3,
                    rule: "input[name/id*=week]=" + (input.name || input.id || "?"),
                    raw: "value=" + normalizeText(input.value)
                });
            });
        }

        for (var f4 = 0; f4 < docs.length; f4++) {
            Array.from(docs[f4].querySelectorAll("[data-current-week],[data-week]")).forEach(function (node) {
                var attrName = node.getAttribute("data-current-week") !== null ? "data-current-week" : "data-week";
                var w4 = toWeekNumber(node.getAttribute("data-current-week"))
                    || toWeekNumber(node.getAttribute("data-week"))
                    || extractCurrentWeekFromText(node.textContent);
                if (w4 === null) return;
                cands.push({
                    week: w4,
                    rule: "[" + attrName + "]",
                    raw: "el=" + node.tagName.toLowerCase() + " text=" + normalizeText(node.textContent).slice(0, 40)
                });
            });
        }

        // ---- 3) 页面可见文本里的「第 N 周」：取最后一个（通常是「当前第N周」）----
        for (var f5 = 0; f5 < docs.length; f5++) {
            var bodyText = visibleText(docs[f5].body || docs[f5].documentElement);
            var re = /第\s*\d{1,2}\s*周/g;
            var last = null;
            var hit;
            while ((hit = re.exec(bodyText)) !== null) {
                var snippet = bodyText.slice(Math.max(0, hit.index - 10), Math.min(bodyText.length, hit.index + hit[0].length + 10));
                if (isWeekRangeText(snippet)) continue;
                var w5 = toWeekNumber(hit[0]);
                if (w5 !== null) last = { week: w5, raw: snippet };
            }
            if (last) {
                cands.push({
                    week: last.week,
                    rule: "页面文本「第N周」(最后一个)",
                    raw: last.raw
                });
            }
        }

        // ---- 4) 页面内联脚本里的 week = N / currentWeek = N ----
        var scriptRe = /(?:currentWeek|curWeek|nowWeek|week)\s*[:=]\s*['"]?(\d{1,2})\b/gi;
        for (var f6 = 0; f6 < docs.length; f6++) {
            Array.from(docs[f6].querySelectorAll("script")).forEach(function (s) {
                var code = s.textContent || "";
                if (!code || code.length > 200000) return;
                scriptRe.lastIndex = 0;
                var m4 = scriptRe.exec(code);
                if (!m4) return;
                var w6 = toWeekNumber(m4[1]);
                if (w6 === null) return;
                cands.push({
                    week: w6,
                    rule: "内联脚本变量",
                    raw: normalizeText(code.slice(Math.max(0, m4.index - 20), m4.index + m4[0].length + 20))
                });
            });
        }

        return cands;
    }

    /**
     * 从所有「候选来源」里挑出可信的当前周。
     * 按可靠程度依次校验，第一个通过合理性检查的胜出。
     */
    function detectCurrentWeek(minWeek, maxWeek) {
        var cands = collectWeekCandidates();
        for (var i = 0; i < cands.length; i++) {
            if (isPlausibleWeek(cands[i].week, minWeek, maxWeek)) return cands[i];
        }
        return null;
    }

    /**
     * 真正的当前周来源：优先页面，读不到再回退。
     * 返回 { week, source, rule, raw }，source 为 "page" 或 "fallback"。
     */
    function resolveCurrentWeek(courses) {
        var allWeeks = courses.flatMap(function (course) { return course.weeks; });
        var minWeek = allWeeks.length ? Math.min.apply(null, allWeeks) : null;
        var maxWeek = allWeeks.length ? Math.max.apply(null, allWeeks) : null;

        // 页面上的当前周必须落在课表周次区间内才采信：
        // 小于最早周次说明课表还没开始，大于最晚周次一周以上说明读到的不是「当前周」。
        var detected = detectCurrentWeek(minWeek, maxWeek);
        if (detected) {
            return {
                week: detected.week,
                source: "page",
                rule: detected.rule,
                raw: detected.raw
            };
        }

        return {
            week: minWeek,
            source: "fallback",
            rule: "页面未读到可信的当前周（或在 " + minWeek + "~" + maxWeek + " 周区间之外），回退到课表最早周次",
            raw: ""
        };
    }

    async function saveToApp(courses, timeSlots) {
        const allWeeks = courses.flatMap(function (course) { return course.weeks; });
        const maxWeek = allWeeks.length ? Math.max.apply(null, allWeeks) : 0;
        // 记下「当前周」是怎么判定的，导入完成的提示里要说明来源
        lastWeekResolution = resolveCurrentWeek(courses);
        const startDate = deriveSemesterStartDate(courses);
        const config = {
            // 开学日期优先按页面上的当前周推算，页面上读不到才回退到课表最早周次
            semesterStartDate: startDate,
            semesterTotalWeeks: Number.isFinite(maxWeek) && maxWeek > 0 ? maxWeek : 20,
            firstDayOfWeek: 1,
            defaultClassDuration: 45,
            defaultBreakDuration: 10
        };

        console.log("CJC week detection: " + JSON.stringify({
            source: lastWeekResolution.source,
            week: lastWeekResolution.week,
            rule: lastWeekResolution.rule,
            raw: lastWeekResolution.raw,
            semesterStartDate: startDate,
            minWeek: allWeeks.length ? Math.min.apply(null, allWeeks) : null,
            maxWeek: maxWeek
        }));

        if (window.shiguangBridgePromise && window.shiguangBridgePromise.saveCourseConfig) {
            await window.shiguangBridgePromise.saveCourseConfig(JSON.stringify(config));
        }
        if (timeSlots.length > 0 && window.shiguangBridgePromise && window.shiguangBridgePromise.savePresetTimeSlots) {
            await window.shiguangBridgePromise.savePresetTimeSlots(JSON.stringify(timeSlots));
        }

        if (window.shiguangBridgePromise && window.shiguangBridgePromise.saveImportedCourses) {
            return await window.shiguangBridgePromise.saveImportedCourses(JSON.stringify(courses));
        }

        console.log("CJC parsed courses:", JSON.stringify(courses, null, 2));
        console.log("CJC parsed time slots:", JSON.stringify(timeSlots, null, 2));
        return true;
    }

    async function runImportFlow() {
        try {
            const doc = findScheduleDocument();
            if (!doc) {
                await alertUser(
                    "未找到课表",
                    "请不要在教务系统主页直接导入。\n请先登录并进入「学期理论课表」页面，等课表完全显示出来后，再点击「执行导入」。"
                );
                return;
            }

            const confirmed = await alertUser(
                "昌吉学院课表导入",
                "将解析当前页面显示的课表。\n请确认：1) 已进入「学期理论课表」页面；2) 学期选择正确；3) 课表已加载完成。"
            );
            if (!confirmed) return;

            const courses = parseCourses(doc);
            // 按楼宇把每门课的真实上下课时间写进去（错峰作息）
            const groupStat = applyStaggeredTimes(courses);

            // 课表的时间列用「课最多」的那一组，少数派课程靠自定义时间自己摆正
            const mainGroup = groupStat.A > groupStat.B ? "A" : "B";
            const timeSlots = parseTimeSlots(doc, mainGroup);

            if (courses.length === 0) {
                await alertUser(
                    "未解析到课程",
                    "当前页面没有解析到有效课程。\n请确认已进入「学期理论课表」且课表可见。若仍失败，请把课表页面的部分 HTML 反馈给开发者以微调解析规则。"
                );
                return;
            }

            const saved = await saveToApp(courses, timeSlots);
            if (!saved) {
                toast("课程保存失败，请重试");
                return;
            }

            var weekInfo = lastWeekResolution || { week: 0, source: "fallback", rule: "" };
            var weekText = weekInfo.source === "page"
                ? "页面显示第 " + weekInfo.week + " 周"
                : "请确认开学日期";

            toast(
                `导入成功：${courses.length} 个课程时段` +
                `，${weekText}` +
                `，作息按 ${CJC_TIME_GROUPS[mainGroup].label}` +
                `（A 组 ${groupStat.A} 门 / B 组 ${groupStat.B} 门）`
            );
            if (window.shiguangBridge && window.shiguangBridge.notifyTaskCompletion) {
                window.shiguangBridge.notifyTaskCompletion();
            }
        } catch (error) {
            console.error("CJC import failed:", error);
            await alertUser("导入失败", error && error.message ? error.message : String(error));
        }
    }

    runImportFlow();
})();
