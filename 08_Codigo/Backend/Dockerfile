FROM node:22-alpine

WORKDIR /app

COPY package*.json ./

RUN npm ci --omit=dev

COPY src ./src

RUN find /app/src -type d -exec chmod 755 {} \; \
    && find /app/src -type f -name '*.js' -exec chmod 644 {} \; \
    && mkdir -p /app/uploads/.tmp \
    && chown -R node:node /app/uploads

USER node

EXPOSE 3000

CMD ["node", "src/server.js"]
