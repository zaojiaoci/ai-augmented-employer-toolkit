import { createSseParser } from './modules/sse.js';
import { isInsufficientEvidence, isStructuredResult, tryParseJson } from './modules/result.js';
import { saveSessionToken, sessionHeaders } from './modules/storage.js';
import { escapeHtml, renderMarkdown } from './modules/markdown.js';

// Configure marked.js
        if (typeof marked !== 'undefined') {
            marked.setOptions({ breaks: true, gfm: true });
        }

        var sessionId = (crypto.randomUUID ? crypto.randomUUID() : 'sess-' + Date.now());

        // 服务端在流式正文之后，用一个带该前缀的事件单独下发结构化结果，
        // 这样打字机阶段只展示自然语言正文，不会把 JSON 源码滚给用户看。
        var RESULT_MARKER = '[[RESULT]]';

        function toggleCaseBar() {
            document.getElementById('caseBar').classList.toggle('expanded');
        }

        async function analyze() {
            var input = document.getElementById('jobInput').value.trim();
            var btn = document.getElementById('analyzeBtn');
            var errorBox = document.getElementById('errorBox');
            var resultArea = document.getElementById('resultArea');
            var streamingCard = document.getElementById('streamingCard');
            var chatSection = document.getElementById('chatSection');

            errorBox.classList.remove('visible');
            resultArea.classList.remove('visible');
            chatSection.classList.remove('visible');
            streamingCard.classList.remove('visible');

            if (!input) {
                showError('请先输入一段岗位描述');
                return;
            }

            btn.classList.add('loading');
            btn.disabled = true;

            streamingCard.classList.add('visible');
            var streamingText = document.getElementById('streamingText');
            streamingText.innerHTML = '<span class="streaming-cursor"></span>';
            document.getElementById('streamingLabel').textContent = 'AI 正在分析中...';

            var fullText = '';
            var resultPayload = '';

            try {
                var res = await fetch('/api/analyze/stream?sessionId=' + encodeURIComponent(sessionId), {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ jobDescription: input })
                });

                if (!res.ok) throw new Error('服务器返回 ' + res.status + '，请稍后重试');

                saveSessionToken(sessionId, res.headers.get('X-Session-Token'));
                var reader = res.body.getReader();
                var decoder = new TextDecoder();
                var parser = createSseParser(RESULT_MARKER);

                while (true) {
                    var result = await reader.read();
                    if (result.done) break;

                    var state = parser.feed(decoder.decode(result.value, { stream: true }));
                    fullText = state.fullText;
                    resultPayload = state.resultPayload;

                    streamingText.innerHTML = renderMarkdown(fullText, sourceCredibility) + '<span class="streaming-cursor"></span>';
                    streamingText.scrollTop = streamingText.scrollHeight;
                }
                // 冲刷解码器，避免最后一个多字节字符因流式解码被丢弃
                parser.feed(decoder.decode());
                var finalState = parser.flush();
                fullText = finalState.fullText;
                resultPayload = finalState.resultPayload;

                streamingText.innerHTML = renderMarkdown(fullText, sourceCredibility);
                document.getElementById('streamingLabel').textContent = '分析完成';

                // 优先使用服务端单独下发的结构化结果；模型未遵守约定时退化为解析整段文本
                var data = resultPayload ? tryParseJson(resultPayload) : tryParseJson(fullText);
                if (isStructuredResult(data)) {
                    streamingCard.classList.remove('visible');
                    showResult(data);
                } else if (isInsufficientEvidence(data)) {
                    streamingCard.classList.remove('visible');
                    showInsufficientEvidence(data);
                }

                chatSection.classList.add('visible');

            } catch (err) {
                streamingCard.classList.remove('visible');
                showError(err.message || '网络请求失败，请检查服务是否已启动');
            } finally {
                btn.classList.remove('loading');
                btn.disabled = false;
            }
        }

        async function askFollowup() {
            var input = document.getElementById('chatInput').value.trim();
            var btn = document.getElementById('chatSendBtn');
            var messages = document.getElementById('chatMessages');

            if (!input) return;

            // Add user bubble
            var userBubble = document.createElement('div');
            userBubble.className = 'chat-bubble user';
            userBubble.textContent = input;
            messages.appendChild(userBubble);

            // Add assistant placeholder bubble
            var aiBubble = document.createElement('div');
            aiBubble.className = 'chat-bubble assistant md-content';
            aiBubble.innerHTML = '<span class="streaming-cursor"></span>';
            messages.appendChild(aiBubble);

            messages.scrollTop = messages.scrollHeight;

            btn.disabled = true;
            document.getElementById('chatInput').value = '';

            var fullText = '';

            try {
                var res = await fetch('/api/analyze/stream?sessionId=' + encodeURIComponent(sessionId), {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ jobDescription: input })
                });

                if (!res.ok) throw new Error('服务器返回 ' + res.status);

                saveSessionToken(sessionId, res.headers.get('X-Session-Token'));
                var reader = res.body.getReader();
                var decoder = new TextDecoder();
                var parser = createSseParser(RESULT_MARKER);

                while (true) {
                    var result = await reader.read();
                    if (result.done) break;

                    fullText = parser.feed(decoder.decode(result.value, { stream: true })).fullText;
                    aiBubble.innerHTML = renderMarkdown(fullText, sourceCredibility) + '<span class="streaming-cursor"></span>';
                    messages.scrollTop = messages.scrollHeight;
                }
                parser.feed(decoder.decode());
                fullText = parser.flush().fullText;

                aiBubble.innerHTML = renderMarkdown(fullText, sourceCredibility);

            } catch (err) {
                aiBubble.textContent = '请求失败: ' + err.message;
            } finally {
                btn.disabled = false;
                document.getElementById('chatInput').focus();
            }
        }

        function showResult(data) {
            var ratio = data.automationRatio;
            var pct = Math.round(ratio * 100);
            var gaugeValue = document.getElementById('gaugeValue');
            var gauge = document.getElementById('gauge');
            var riskTag = document.getElementById('riskTag');
            var resultArea = document.getElementById('resultArea');

            document.getElementById('taskCard').style.display = '';
            gaugeValue.textContent = pct + '%';

            var color, riskClass, riskLabel;
            if (ratio <= 0.35) {
                color = '#059669'; riskClass = 'risk-low'; riskLabel = '低风险 - AI 更适合辅助';
            } else if (ratio <= 0.65) {
                color = '#d97706'; riskClass = 'risk-medium'; riskLabel = '中等 - 人机协作空间大';
            } else {
                color = '#dc2626'; riskClass = 'risk-high'; riskLabel = '高风险 - 建议尽早规划转岗';
            }

            var deg = ratio * 360;
            gauge.style.background = 'conic-gradient(' + color + ' 0deg, ' + color + ' ' + deg + 'deg, #e5e7eb ' + deg + 'deg)';
            gaugeValue.style.color = color;
            riskTag.className = 'risk-tag ' + riskClass;
            riskTag.textContent = riskLabel;

            document.getElementById('summaryText').textContent = data.summary;

            renderTaskBreakdown(data.taskBreakdown, data.ratioBasis, data.ratioDisclaimer);

            var tp = data.transitionPath;
            if (tp) {
                document.getElementById('suggestedRole').textContent = tp.suggestedRole || '待评估';

                var tagsContainer = document.getElementById('skillTags');
                tagsContainer.innerHTML = '';
                (tp.transferableSkills || []).forEach(function(skill) {
                    var tag = document.createElement('span');
                    tag.className = 'skill-tag';
                    tag.textContent = skill;
                    tagsContainer.appendChild(tag);
                });

                document.getElementById('skillGap').textContent = tp.skillGap || '待评估';
                document.getElementById('encouragement').textContent = tp.encouragement || '';
                document.getElementById('transitionCard').style.display = 'block';
            } else {
                document.getElementById('transitionCard').style.display = 'none';
            }

            resultArea.classList.add('visible');
        }

        function showInsufficientEvidence(data) {
            var resultArea = document.getElementById('resultArea');
            var gauge = document.getElementById('gauge');
            var riskTag = document.getElementById('riskTag');

            document.getElementById('gaugeValue').textContent = '--';
            gauge.style.background = '#e5e7eb';
            riskTag.className = 'risk-tag risk-medium';
            riskTag.textContent = '证据不足';
            document.getElementById('summaryText').textContent = data.summary
                || '这份岗位描述的信息不足以支撑可靠的任务拆解，因此本次不给出自动化比例。';
            document.getElementById('taskCard').style.display = 'none';
            document.getElementById('transitionCard').style.display = 'none';
            resultArea.classList.add('visible');
        }

        function renderTaskBreakdown(breakdown, basis, disclaimer) {
            var card = document.getElementById('taskCard');
            if (!breakdown) {
                card.style.display = 'none';
                return;
            }
            card.style.display = 'block';

            document.getElementById('ratioBasis').textContent = basis || '';

            fillTaskList('listAutomatable', 'countAutomatable', breakdown.automatable);
            fillTaskList('listAugmentable', 'countAugmentable', breakdown.augmentable);
            fillTaskList('listHumanOnly', 'countHumanOnly', breakdown.humanOnly);

            var disclaimerBox = document.getElementById('ratioDisclaimer');
            disclaimerBox.textContent = disclaimer || '该比率指「可自动化任务」占全部任务的比重，不等于人员缩减比例。';
        }

        function fillTaskList(listId, countId, items) {
            var list = document.getElementById(listId);
            var count = document.getElementById(countId);
            list.innerHTML = '';

            var values = (items || []).filter(function(item) {
                return typeof item === 'string' && item.trim();
            });

            count.textContent = values.length ? values.length + ' 项' : '';

            if (!values.length) {
                var empty = document.createElement('li');
                empty.className = 'task-empty';
                empty.textContent = '未识别到该类任务';
                list.appendChild(empty);
                return;
            }

            values.forEach(function(item) {
                var li = document.createElement('li');
                li.textContent = item.trim();
                list.appendChild(li);
            });
        }

        // 可信度等级 → 引用标签样式。启动时从 /api/knowledge/sources 拉取，
        // 示意数据用虚线灰标，让读者一眼看出这不是事实。
        var sourceCredibility = {};

        async function loadSourceCredibility() {
            try {
                var res = await fetch('/api/knowledge/sources');
                if (res.ok) sourceCredibility = await res.json();
            } catch (e) {
                /* 拉不到就退化为统一样式，不影响主流程 */
            }
        }

        function showError(msg) {
            var errorBox = document.getElementById('errorBox');
            errorBox.textContent = msg;
            errorBox.classList.add('visible');
        }

        document.getElementById('jobInput').addEventListener('keydown', function(e) {
            if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) analyze();
        });

        loadSourceCredibility();

        document.getElementById('chatInput').addEventListener('keydown', function(e) {
            if (e.key === 'Enter' && !e.shiftKey) {
                e.preventDefault();
                askFollowup();
            }
        });

        // 兼容 HTML 里现有的 inline onclick；模块作用域不会自动挂到 window。
        Object.assign(window, { analyze, askFollowup, toggleCaseBar, toggleMemoryPanel });

        async function toggleMemoryPanel() {
            var panel = document.getElementById('memoryPanel');
            if (!panel.classList.contains('visible')) {
                panel.classList.add('visible');
                await refreshMemoryView();
            } else {
                panel.classList.remove('visible');
            }
        }

        async function refreshMemoryView() {
            var container = document.getElementById('memoryEntries');
            container.innerHTML = '<div class="memory-empty">加载中...</div>';

            try {
                var res = await fetch('/api/memory/' + encodeURIComponent(sessionId), {
                    headers: sessionHeaders(sessionId)
                });
                if (res.status === 401) {
                    container.innerHTML = '<div class="memory-empty">会话凭证已失效，请重新分析一次后再查看历史。</div>';
                    return;
                }
                if (!res.ok) throw new Error('HTTP ' + res.status);
                var data = await res.json();

                if (!data.entries || data.entries.length === 0) {
                    container.innerHTML = '<div class="memory-empty">当前会话还没有历史消息。滑动窗口上限 ' + data.totalMessages + ' 条（user + assistant 成对）。</div>';
                    return;
                }

                container.innerHTML = '';
                data.entries.forEach(function(entry) {
                    var row = document.createElement('div');
                    row.className = 'memory-entry';
                    row.innerHTML = '<span class="memory-role ' + entry.role + '">' + entry.role + '</span>'
                        + '<span class="memory-text">' + escapeHtml(entry.text) + '</span>';
                    container.appendChild(row);
                });
            } catch (err) {
                container.innerHTML = '<div class="memory-empty">加载失败：' + (err.message || '未知错误') + '</div>';
            }
        }
