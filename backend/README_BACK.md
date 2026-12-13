## Backend

The backend is implemented in Java using the Quarkus framework.

### Prerequisites

- Java 21
- Maven

### Running in development mode

```bash
cd backend
mvn quarkus:dev
```

The application is available at http://localhost:8080.

### Building the application

```bash
cd backend
mvn clean package
```

### Running the production build

```bash
java -jar target/quarkus-app/quarkus-run.jar
```