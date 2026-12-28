/**
 * SSE 增量解析器。
 * <p>
 * 把「按事件拆包 + 拼接 data 内容 + 识别结构化结果标记」从页面逻辑里抽出来，
 * 便于单测，也避免正文流与追问流各写一遍。
 * <p>
 * SSE 规范里，一个事件可以有多条 {@code data:} 行，它们之间用换行符连接。
 * 模型输出里的多段文字会被服务端编码成这种多行事件，所以必须先按事件收集再拼接，
 * 否则段与段之间的换行会被吞掉，整段回答挤成一行。
 */
export function createSseParser(resultMarker = '[[RESULT]]') {
    let buffer = '';
    let fullText = '';
    let resultPayload = '';
    let inResult = false;
    let dataLines = [];

    function snapshot() {
        return { fullText, resultPayload, inResult };
    }

    function handlePayload(chunk) {
        if (inResult) {
            resultPayload += chunk;
            return;
        }
        const at = chunk.indexOf(resultMarker);
        if (at >= 0) {
            fullText += chunk.substring(0, at);
            inResult = true;
            resultPayload += chunk.substring(at + resultMarker.length);
            return;
        }
        fullText += chunk;
    }

    function endEvent() {
        if (dataLines.length === 0) {
            return;
        }
        handlePayload(dataLines.join('\n'));
        dataLines = [];
    }

    function handleLine(rawLine) {
        const line = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine;
        if (line === '') {
            endEvent();
            return;
        }
        if (!line.startsWith('data:')) {
            return;
        }
        // 兼容 "data: xxx" 与 "data:xxx" 两种写法
        dataLines.push(line.startsWith('data: ') ? line.slice(6) : line.slice(5));
    }

    return {
        feed(text) {
            buffer += text;
            const lines = buffer.split('\n');
            buffer = lines.pop() ?? '';
            lines.forEach(handleLine);
            return snapshot();
        },
        flush() {
            if (buffer) {
                handleLine(buffer);
                buffer = '';
            }
            endEvent();
            return snapshot();
        }
    };
}
