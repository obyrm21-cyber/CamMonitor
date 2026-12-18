FROM node:22-alpine
WORKDIR /app
COPY package.json ./package.json
COPY server.mjs ./server.mjs
ENV NODE_ENV=production
EXPOSE 3000
CMD ["npm", "start"]
