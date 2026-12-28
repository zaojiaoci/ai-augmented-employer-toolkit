import { describe, expect, it } from 'vitest';
import { renderMarkdown } from './markdown.js';

const fakeMarked = { parse: (text) => text };

describe('renderMarkdown', () => {
    it('turns knowledge file names into credibility-tagged citations', () => {
        const html = renderMarkdown('参考 (cases.md)', { 'cases.md': 'illustrative' }, fakeMarked);

        expect(html).toContain('source-citation');
        expect(html).toContain('cred-illustrative');
        expect(html).toContain('cases.md');
    });

    it('escapes html when marked is unavailable', () => {
        const html = renderMarkdown('<script>alert(1)</script>', {}, null);

        expect(html).not.toContain('<script>');
        expect(html).toContain('&lt;script&gt;');
    });
});
