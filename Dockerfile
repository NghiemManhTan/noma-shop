FROM eclipse-temurin:21-jdk-alpine

WORKDIR /app

COPY src ./src
COPY lib ./lib

RUN mkdir -p out && \
    find src -name "*.java" > sources.txt && \
    javac -encoding UTF-8 -d out @sources.txt

EXPOSE 8080

CMD ["java", "-cp", "out:lib/*", "vn.noma.shop.Main"]