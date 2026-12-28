import { defineConfig } from 'vite';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const currentDir = dirname(fileURLToPath(import.meta.url));

export default defineConfig({
    build: {
        outDir: resolve(currentDir, '../src/main/resources/static'),
        emptyOutDir: true
    }
});
