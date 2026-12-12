FROM maven:3.10.2-amazoncorretto-21@sha256:0457f3a98bcfd332c72e9beec2abdf9732ff8f9222154f13501d7b0d4afe99c5 AS build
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

FROM amazoncorretto:21.0.13@sha256:3fccf113e37b732aac4f3e9b150eee18619c306da3204114edfa0e663e3a2fa1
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
