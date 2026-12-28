import { describe, expect, it } from 'vitest';
import { isInsufficientEvidence, isStructuredResult, ratioPercent, tryParseJson } from './result.js';

describe('result helpers', () => {
    it('detects structured results only when ratio is numeric', () => {
        expect(isStructuredResult({ automationRatio: 0.4 })).toBe(true);
        expect(isStructuredResult({ automationRatio: null })).toBe(false);
        expect(isStructuredResult(null)).toBe(false);
    });

    it('detects insufficient evidence state', () => {
        expect(isInsufficientEvidence({ status: 'INSUFFICIENT_EVIDENCE' })).toBe(true);
        expect(isInsufficientEvidence({ status: 'OK' })).toBe(false);
    });

    it('formats ratio as percent', () => {
        expect(ratioPercent(0.456)).toBe(46);
    });

    it('parses json wrapped in markdown fences', () => {
        expect(tryParseJson('```json\n{"a":1}\n```')).toEqual({ a: 1 });
        expect(tryParseJson('not json')).toBeNull();
    });
});
