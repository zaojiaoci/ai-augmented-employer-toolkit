const KEY_PREFIX = 'sessionToken:';

/**
 * 保存服务端下发的会话凭证。管理员 token 永远不会进入前端。
 */
export function saveSessionToken(sessionId, token) {
    if (!sessionId || !token) {
        return;
    }
    try {
        globalThis.localStorage?.setItem(KEY_PREFIX + sessionId, token);
    } catch (e) {
        // 隐私模式下 localStorage 可能不可用，凭证只影响历史回看，不影响分析主流程
    }
}

/**
 * 读取历史消息时需要带回的请求头。
 */
export function sessionHeaders(sessionId) {
    try {
        const token = globalThis.localStorage?.getItem(KEY_PREFIX + sessionId);
        return token ? { 'X-Session-Token': token } : {};
    } catch (e) {
        return {};
    }
}
