FROM node:20-alpine

WORKDIR /app

# Install server dependencies (esbuild is a devDependency, used for the bundle)
COPY server/package*.json ./server/
RUN cd server && npm ci

# Copy server source
COPY server/src/ ./server/src/

# Copy engine + utils (esbuild bundles them from source into a single file)
COPY src/engine/ ./src/engine/
COPY src/utils/ ./src/utils/

# Bundle server + engine + utils into dist/index.js — a single self-contained
# ESM file that runs under plain `node` (no extension/path issues).
RUN cd server && npm run build

EXPOSE 3001
CMD ["node", "server/dist/index.js"]
