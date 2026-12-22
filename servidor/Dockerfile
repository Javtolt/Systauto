# Imagen del servidor de Systauto. Se construye desde la carpeta servidor/:
#   docker build -t systauto servidor
# Fase 1: compilar. Fase 2: solo el binario sobre una base mínima, sin compilador ni shell de más.

FROM rust:1.97-slim-bookworm AS compilar
WORKDIR /src
# La versión de Rust la fija la imagen de arriba (rust-toolchain.toml no se copia, para no descargar otra).
# Primero solo las dependencias, para que Docker las guarde en caché mientras no cambie Cargo.lock.
COPY Cargo.toml Cargo.lock ./
RUN mkdir src && echo 'fn main() {}' > src/main.rs && touch src/lib.rs \
    && cargo build --release --locked && rm -rf src
COPY src ./src
COPY migrations ./migrations
RUN touch src/main.rs src/lib.rs && cargo build --release --locked
# Carpeta vacía para el almacén de fotos y documentos (la imagen final no tiene shell para crearla).
RUN mkdir /datos

FROM gcr.io/distroless/cc-debian12:nonroot
COPY --from=compilar /src/target/release/systauto /usr/local/bin/systauto
# Del usuario sin privilegios, para que un volumen nuevo montado aquí se cree con ese dueño.
COPY --from=compilar --chown=nonroot:nonroot /datos /datos
# Dentro del contenedor se escucha en todas las interfaces; qué puerto se publica lo decide docker compose.
ENV SYSTAUTO_ADDRESS=0.0.0.0:8080
# Fotos y documentos. Monta un volumen aquí para no perderlos al cambiar de contenedor.
ENV SYSTAUTO_ALMACEN=/datos
VOLUME /datos
EXPOSE 8080
# Usuario sin privilegios (65532), nunca root.
USER nonroot
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 CMD ["/usr/local/bin/systauto", "comprobar-salud"]
ENTRYPOINT ["/usr/local/bin/systauto"]
