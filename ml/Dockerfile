FROM eclipse-temurin:21-jdk
WORKDIR /app
COPY src ./src
RUN javac -d /app/classes $(find src -name '*.java')
EXPOSE 8000
ENV PORT=8000
CMD ["java", "-cp", "/app/classes", "kronos.ml.Service"]
