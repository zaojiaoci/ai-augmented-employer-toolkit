/**
 * SSE 增量解析器。
 * <p>
 * 把「按行拆包 + 拼接 data 内容 + 识别结构化结果标记」从页面逻辑里抽出来，
 * 便于单测，也避免正文流与追问流各写一遍。
 */
export function createSseParser(resultMarker = '[[RESULT]]') {
    let buffer = '';
    let fullText = '';
    let resultPayload = '';
    let inResult = false;

    function handleLine(rawLine) {
        const line = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine;
        if (!line.startsWith('data:')) {
            return;
        }
        const chunk = line.substring(5);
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

    return {
        feed(text) {
            buffer += text;
            const lines = buffer.split('\n');
            buffer = lines.pop() ?? '';
            lines.forEach(handleLine);
            return { fullText, resultPayload, inResult };
        },
        flush() {
            if (buffer) {
                handleLine(buffer);
                buffer = '';
            }
            return { fullText, resultPayload, inResult };
        }
    };
}
