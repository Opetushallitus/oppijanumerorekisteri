FROM maven:3.10.2-amazoncorretto-21@sha256:f5159bcb06d72ae2a2c49ec803c23724706f5626e9b7d50d3c04bd69692bfbac AS build
WORKDIR /app
SHELL ["/bin/bash", "-o", "pipefail", "-c"]

ENV NVM_DIR=/opt/nvm

COPY .nvmrc /app/.nvmrc
COPY scripts/lib/nvm.sh ${NVM_DIR}/nvm.sh

RUN source "$NVM_DIR/nvm.sh" --no-use \
  && nvm install

COPY henkilo-ui/ .

WORKDIR /app/src/main/static
ARG CAS_LOGOUT_ENABLED=false
RUN source "$NVM_DIR/nvm.sh" --no-use \
  && nvm use \
  && corepack enable \
  && pnpm ci \
  && pnpm run build

WORKDIR /app
RUN mvn --batch-mode clean package -s codebuild-mvn-settings.xml -DskipTests

FROM amazoncorretto:21.0.13@sha256:c828710ac1e3cb53e190151e63cc93edc82a6b2e0cd0f204d80f6fbeaf445bda
WORKDIR /app

COPY --from=build /app/target/henkiloui.jar henkiloui.jar
COPY --chmod=755 <<"EOF" /app/entrypoint.sh
#!/usr/bin/env bash
set -o errexit -o nounset -o pipefail

exec java \
  -Dspring.config.additional-location=classpath:/config/$ENV.yml \
  -jar henkiloui.jar
EOF

ENTRYPOINT [ "/app/entrypoint.sh" ]
