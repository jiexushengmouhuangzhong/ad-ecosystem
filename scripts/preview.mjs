import { createRequire } from 'node:module';
import { resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const [directory, publicPort, apiPort] = process.argv.slice(2);
const root = resolve(directory);
const require = createRequire(resolve(root, 'package.json'));
const { preview } = await import(pathToFileURL(require.resolve('vite')).href);
const backend = `http://127.0.0.1:${apiPort}`;
const server = await preview({
  root,
  plugins: [{
    name: 'private-partner-routes',
    configurePreviewServer({ middlewares }) {
      middlewares.use('/partner', (_request, response) => {
        response.writeHead(404).end();
      });
    },
  }],
  preview: {
    host: '127.0.0.1',
    port: Number(publicPort),
    strictPort: true,
    headers: { 'X-Adlab-Frontend': 'vite-preview' },
    proxy: {
      '^/api(?:/|$)': backend,
      '^/(?:healthz?|actuator/health)(?:\\?|$)': backend,
    },
  },
});
server.printUrls();
