# Imagen de la app de Home Assistant: el servidor y Postgres juntos. Se construye desde la raíz del repositorio:
#   docker build -f home-assistant/systauto/Dockerfile -t systauto-ha .

FROM node:22-bookworm-slim AS web
WORKDIR /src
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

FROM rust:1.97-slim-bookworm AS compilar
WORKDIR /src
# Primero solo las dependencias, para que Docker las guarde en caché mientras no cambie Cargo.lock.
COPY servidor/Cargo.toml servidor/Cargo.lock ./
RUN mkdir src && echo 'fn main() {}' > src/main.rs && touch src/lib.rs \
    && cargo build --release --locked && rm -rf src
COPY servidor/src ./src
COPY servidor/migrations ./migrations
RUN touch src/main.rs src/lib.rs && cargo build --release --locked

# La versión mayor de Postgres no se cambia sin preparar antes el paso de los datos (iniciar.sh lo comprueba).
FROM postgres:17-bookworm
# Números fijos: los archivos de /data guardan el número del dueño, también dentro de las copias de seguridad.
RUN groupadd --gid 1500 systauto \
    && useradd --uid 1500 --gid 1500 --no-create-home --shell /usr/sbin/nologin systauto
COPY --from=compilar /src/target/release/systauto /usr/local/bin/systauto
COPY --from=web /src/build/index.html /usr/local/share/systauto/index.html
COPY home-assistant/systauto/pg_hba.conf /etc/systauto/pg_hba.conf
COPY --chmod=755 home-assistant/systauto/iniciar.sh /usr/local/bin/iniciar.sh
# iniciar.sh arranca como root solo para repartir permisos; el servidor y Postgres corren cada uno con su usuario.
ENV SYSTAUTO_ADDRESS=0.0.0.0:8080
EXPOSE 8080 8099
STOPSIGNAL SIGTERM
HEALTHCHECK --interval=30s --timeout=6s --start-period=120s --retries=3 CMD ["/usr/local/bin/systauto", "comprobar-salud"]
ENTRYPOINT []
CMD ["/usr/local/bin/iniciar.sh"]
ARG BUILD_VERSION=dev
ARG BUILD_ARCH=amd64
LABEL io.hass.type="app" \
      io.hass.version="${BUILD_VERSION}" \
      io.hass.arch="${BUILD_ARCH}" \
      org.opencontainers.image.source="https://github.com/Javtolt/systauto" \
      org.opencontainers.image.licenses="AGPL-3.0-only"
