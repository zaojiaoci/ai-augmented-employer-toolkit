export function escapeHtml(text) {
    return String(text ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

/**
 * 渲染回答正文，并把知识库文件名替换成带可信度样式的引用标签。
 */
export function renderMarkdown(text, credibilityMap = {}, markedImpl = globalThis.marked) {
    const withCitations = String(text ?? '').replace(
        /\(([a-zA-Z0-9\u4e00-\u9fff_-]+\.(md|pdf|txt|docx))\)/g,
        (match, fileName) => {
            const cred = credibilityMap[fileName] || '';
            return '<span class="source-citation' + (cred ? ' cred-' + cred : '') + '"'
                + (cred ? ' title="知识库可信度：' + cred + '"' : '')
                + '>' + fileName + '</span>';
        }
    );
    if (markedImpl && typeof markedImpl.parse === 'function') {
        return markedImpl.parse(withCitations);
    }
    return escapeHtml(withCitations).replace(/\n/g, '<br>');
}
