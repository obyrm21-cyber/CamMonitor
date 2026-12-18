FROM node:22-alpine
WORKDIR /app
COPY turn-manager/package.json ./package.json
COPY turn-manager/server.mjs ./server.mjs
ENV NODE_ENV=production
EXPOSE 3000
CMD ["npm", "start"]
