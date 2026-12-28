import { defineConfig } from 'vite';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const currentDir = dirname(fileURLToPath(import.meta.url));

export default defineConfig({
    // 开发服务器把 /api 与 /actuator 代理到本地 Spring Boot，避免跨域
    server: {
        port: 5173,
        proxy: {
            '/api': 'http://localhost:8089',
            '/actuator': 'http://localhost:8089'
        }
    },
    build: {
        outDir: resolve(currentDir, '../src/main/resources/static'),
        emptyOutDir: true
    }
});
