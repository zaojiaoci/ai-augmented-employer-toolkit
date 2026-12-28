import { describe, expect, it } from 'vitest';
import { createSseParser } from './sse.js';

describe('createSseParser', () => {
    it('accumulates data lines into visible text', () => {
        const parser = createSseParser();
        expect(parser.feed('data:你好\n').fullText).toBe('你好');
        expect(parser.feed('data:，世界\n').fullText).toBe('你好，世界');
    });

    it('keeps a partial line across chunks', () => {
        const parser = createSseParser();
        parser.feed('data:hel');
        expect(parser.feed('lo\n').fullText).toBe('hello');
    });

    it('splits visible text and structured payload at the marker', () => {
        const parser = createSseParser();
        const state = parser.feed('data:正文[[RESULT]]{"automationRatio":0.4}\n');

        expect(state.fullText).toBe('正文');
        expect(state.resultPayload).toBe('{"automationRatio":0.4}');
        expect(state.inResult).toBe(true);
    });

    it('continues structured payload across data lines', () => {
        const parser = createSseParser();
        parser.feed('data:[[RESULT]]{"a":\n');
        const state = parser.feed('data:1}\n');

        expect(state.resultPayload).toBe('{"a":1}');
    });

    it('handles a marker split across chunks', () => {
        const parser = createSseParser();
        parser.feed('data:正文[[RES');
        const state = parser.feed('ULT]]{"ok":true}\n');

        expect(state.fullText).toBe('正文');
        expect(state.resultPayload).toBe('{"ok":true}');
    });

    it('flushes a final line without newline', () => {
        const parser = createSseParser();
        parser.feed('data:尾巴');
        expect(parser.flush().fullText).toBe('尾巴');
    });
});
