FROM eclipse-temurin:17-jdk-alpine
WORKDIR /app
COPY BankAccount.java BankTransaction.java NotificationAlert.java BankingWebApp.java ./
RUN javac BankAccount.java BankTransaction.java NotificationAlert.java BankingWebApp.java
EXPOSE 8080
CMD ["java", "BankingWebApp"]
