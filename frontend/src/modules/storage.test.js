import { beforeEach, describe, expect, it } from 'vitest';
import { saveSessionToken, sessionHeaders } from './storage.js';

describe('session token storage', () => {
    beforeEach(() => {
        const store = new Map();
        globalThis.localStorage = {
            getItem: (key) => (store.has(key) ? store.get(key) : null),
            setItem: (key, value) => store.set(key, String(value)),
            removeItem: (key) => store.delete(key)
        };
    });

    it('stores and reads a token per session', () => {
        saveSessionToken('s1', 'token-1');

        expect(sessionHeaders('s1')).toEqual({ 'X-Session-Token': 'token-1' });
        expect(sessionHeaders('s2')).toEqual({});
    });

    it('ignores missing values', () => {
        saveSessionToken(null, 'token');
        saveSessionToken('s1', '');

        expect(sessionHeaders('s1')).toEqual({});
    });
});
