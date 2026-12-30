# syntax=docker/dockerfile:1
# Stage 1: turn the React code into plain HTML, CSS and JavaScript files.
FROM node:22-alpine AS build
WORKDIR /build
# Packages first: this step is reused until package.json or package-lock.json changes.
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# Stage 2: a small web server with only those files. Node.js is not needed any more.
# "unprivileged" means it runs as a normal user, so it listens on 8080 instead of 80.
FROM nginxinc/nginx-unprivileged:1.30-alpine
# Tells the image registry which repository this image belongs to.
LABEL org.opencontainers.image.source="https://github.com/LenkaRevanthNaidu/FinEdge-Intelligent-Digital-Banking-Platform."
ENV BACKEND_ADDRESS=backend:8080
# Lets the start script find Docker's own name server and put it in the template below.
ENV NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
COPY nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /build/dist /usr/share/nginx/html
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=3s --start-period=10s --retries=6 \
    CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:8080/healthz"]
