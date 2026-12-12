# ---- 构建阶段 ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# 先复制 pom 并预热依赖，利用 Docker 层缓存
COPY pom.xml .
RUN mvn -B -q -DskipTests dependency:go-offline || true

# 再复制源码并打出 WAR
COPY src ./src
RUN mvn -B -DskipTests clean package

# ---- 运行阶段 ----
FROM tomcat:10.1-jdk21-temurin
RUN rm -rf /usr/local/tomcat/webapps/*
COPY --from=build /app/target/ROOT.war /usr/local/tomcat/webapps/ROOT.war

EXPOSE 8080
CMD ["catalina.sh", "run"]
