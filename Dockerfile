# Railway 배포용 이미지. 화면(React)과 API(Spring Boot)를 jar 하나로 만든다. 절차는 docs/deploy_railway.md
# 비밀 값(DB 비밀번호 등)은 여기에 적지 않는다. 실행할 때 환경 변수로 받는다.

# ───── 빌드 단계: JDK 17 + Node ─────
FROM node:24-bookworm-slim AS node

FROM eclipse-temurin:17-jdk-jammy AS build
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules /usr/local/lib/node_modules
RUN ln -s ../lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm

WORKDIR /app
COPY backendWork backendWork
COPY frontendWork frontendWork

# -PwithFrontend: npm ci → npm run build → verifyFrontendBundle(mock 검사) → bootJar → verifyBootJar(비밀 검사)
# 단위 테스트는 커밋 전에 따로 실행한다
WORKDIR /app/backendWork
RUN ./gradlew build -PwithFrontend -x test --no-daemon

# ───── 실행 단계: JRE 17만 ─────
FROM eclipse-temurin:17-jre-jammy
ENV TZ=Asia/Seoul
WORKDIR /app
# jar 태스크를 껐으므로 libs에는 bootJar 하나만 있다
COPY --from=build /app/backendWork/build/libs/*.jar app.jar

# 포트는 PORT 환경 변수 (application-prod.yml)
ENTRYPOINT ["java", "-Xmx300m", "-XX:MaxMetaspaceSize=128m", "-Dspring.profiles.active=prod", "-jar", "app.jar"]
