FROM node:22-bookworm-slim AS build
WORKDIR /src
COPY package*.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY --from=build /src/dist/ /srv/
RUN chmod -R a+rX /srv \
    && printf '%s\n' \
    '{' '    admin off' '}' \
    ':8080 {' \
    '    root * /srv' \
    '    @pages path / /products/* /merchant' \
    '    handle @pages {' \
    '        try_files {path} /index.html' \
    '        file_server' \
    '    }' \
    '    handle {' \
    '        file_server' \
    '    }' \
    '}' > /etc/caddy/Caddyfile
ENV XDG_CONFIG_HOME=/tmp XDG_DATA_HOME=/tmp
USER 10001:10001
EXPOSE 8080
