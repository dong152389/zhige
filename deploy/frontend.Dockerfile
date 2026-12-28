# syntax=docker/dockerfile:1

FROM --platform=$BUILDPLATFORM node:24-alpine AS builder
WORKDIR /build

COPY zhige-ui/package*.json ./
RUN --mount=type=cache,target=/root/.npm \
    npm ci

COPY zhige-ui/ ./
RUN npm run build

FROM nginx:1.27-alpine
COPY deploy/nginx/default.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /build/dist /usr/share/nginx/html

EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
