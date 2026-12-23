# Image du serveur de Jeux à 2. Contexte = racine du dépôt.
FROM node:22-alpine
WORKDIR /app
COPY server/package*.json ./
RUN npm ci --omit=dev --no-audit --no-fund
COPY server/ .
ENV PORT=47310 DATA_DIR=/data
EXPOSE 47310
CMD ["node", "server.js"]
