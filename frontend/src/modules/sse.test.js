import { describe, expect, it } from 'vitest';
import { createSseParser } from './sse.js';

describe('createSseParser', () => {
    it('accumulates data events into visible text', () => {
        const parser = createSseParser();
        expect(parser.feed('data:你好\n\n').fullText).toBe('你好');
        expect(parser.feed('data:，世界\n\n').fullText).toBe('你好，世界');
    });

    it('keeps a partial line across chunks', () => {
        const parser = createSseParser();
        parser.feed('data:hel');
        expect(parser.feed('lo\n\n').fullText).toBe('hello');
    });

    it('preserves newlines inside a multi-line event', () => {
        const parser = createSseParser();
        const state = parser.feed('data: 第一段\ndata: \ndata: 第二段\n\n');
        expect(state.fullText).toBe('第一段\n\n第二段');
    });

    it('splits visible text and structured payload at the marker', () => {
        const parser = createSseParser();
        const state = parser.feed('data:正文[[RESULT]]{"automationRatio":0.4}\n\n');

        expect(state.fullText).toBe('正文');
        expect(state.resultPayload).toBe('{"automationRatio":0.4}');
        expect(state.inResult).toBe(true);
    });

    it('continues structured payload across events', () => {
        const parser = createSseParser();
        parser.feed('data:[[RESULT]]{"a":\n\n');
        const state = parser.feed('data:1}\n\n');

        expect(state.resultPayload).toBe('{"a":1}');
    });

    it('handles a marker split across chunks', () => {
        const parser = createSseParser();
        parser.feed('data:正文[[RES');
        const state = parser.feed('ULT]]{"ok":true}\n\n');

        expect(state.fullText).toBe('正文');
        expect(state.resultPayload).toBe('{"ok":true}');
    });

    it('flushes a final event without a trailing blank line', () => {
        const parser = createSseParser();
        parser.feed('data:尾巴\n');
        expect(parser.flush().fullText).toBe('尾巴');
    });
});
