FROM node:20-alpine
RUN apk add --no-cache git ca-certificates
WORKDIR /app
COPY package*.json ./
RUN npm install --omit=dev
COPY server.js ./
ENV NODE_ENV=production
EXPOSE 8080
CMD ["npm", "start"]