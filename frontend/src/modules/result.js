export function isStructuredResult(data) {
    return !!data && typeof data.automationRatio === 'number';
}

export function isInsufficientEvidence(data) {
    return !!data && data.status === 'INSUFFICIENT_EVIDENCE';
}

export function ratioPercent(ratio) {
    return Math.round(Number(ratio) * 100);
}

/**
 * 兼容模型把 JSON 包在 markdown 代码块里的情况。
 */
export function tryParseJson(text) {
    if (typeof text !== 'string') {
        return null;
    }
    try {
        let cleaned = text.trim();
        if (cleaned.startsWith('```json')) {
            cleaned = cleaned.substring(7);
        } else if (cleaned.startsWith('```')) {
            cleaned = cleaned.substring(3);
        }
        if (cleaned.endsWith('```')) {
            cleaned = cleaned.substring(0, cleaned.length - 3);
        }
        return JSON.parse(cleaned.trim());
    } catch (e) {
        return null;
    }
}
