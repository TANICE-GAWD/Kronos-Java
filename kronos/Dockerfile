FROM eclipse-temurin:21-jdk
WORKDIR /app
ARG VITE_API_URL=http://localhost:8080
ENV VITE_API_URL=$VITE_API_URL
COPY src ./src
RUN javac -d /app/classes $(find src -name '*.java')
EXPOSE 80
CMD ["java", "-cp", "/app/classes", "kronos.ui.Config"]
