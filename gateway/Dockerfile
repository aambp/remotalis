FROM node:22-alpine
WORKDIR /app
COPY gateway/package.json gateway/package-lock.json* ./gateway/
RUN cd gateway && (npm ci --omit=dev || npm install --omit=dev)
COPY gateway/server.mjs ./gateway/
COPY web ./web
WORKDIR /app/gateway
USER node
ENV PORT=6080 TARGETS_FILE=/config/targets.json
EXPOSE 6080
CMD ["node", "server.mjs"]
