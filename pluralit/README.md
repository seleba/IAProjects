# Pluralit Document Processing

Small Spring Boot application to start/stop document processing tasks, list and inspect results.

## Requirements

- Java 17+ (or configured project Java version)
- Maven 3.6+
- Linux (developer environment)
- Optional: `python3` and `/usr/share/dict/words` for test files generation script

## Build

From the project root:

\`\`\`bash
mvn clean package
\`\`\`

This produces an executable jar in `target/`.

## Run

Run via Maven:

\`\`\`bash
mvn spring-boot:run
\`\`\`

Or run the packaged jar:

\`\`\`bash
java -jar target/*-SNAPSHOT.jar
\`\`\`

Application starts on port `8080` by default.

## API / Endpoints

Base path: `/process`

- `POST /process/start?folder={path}` - start processing text files in folder
- `POST /process/stop/{process_id}` - stop a running process
- `GET  /process/status/{process_id}` - get process status and metadata
- `GET  /process/list` - list all processes
- `GET  /process/results/{process_id}` - retrieve results, top words, summary and logs
- `GET  /process/help` - endpoints map

Swagger UI (if `springdoc` dependency present):
- `http://localhost:8080/swagger-ui/index.html`

Example curl usages:

\`\`\`bash
# start processing
curl -X POST "http://localhost:8080/process/start" -d "folder=/path/to/txt"

# stop
curl -X POST "http://localhost:8080/process/stop/{processId}"

# status
curl "http://localhost:8080/process/status/{processId}"

# results
curl "http://localhost:8080/process/results/{processId}"
\`\`\`

## Tests

Run unit tests:

\`\`\`bash
mvn test
\`\`\`

If JaCoCo is configured, generate coverage report:

\`\`\`bash
mvn jacoco:report
# report typically at target/site/jacoco/index.html
\`\`\`

Tests added under `src/test/java`. Aim for high coverage of service and controller logic.

## Test Data

A helper script `create_test_texts.sh` (project root) can create a `TextFilesForTest` directory with 10 `.txt` files (each \>= 500 distinct words). Usage:

\`\`\`bash
chmod +x create_test_texts.sh
./create_test_texts.sh
\`\`\`

Or place your own test folders and call `POST /process/start?folder={path}` with the folder path.

## Notes

- Processing runs in background threads using a `ThreadPoolTaskExecutor`.
- Intermediate progress is saved to the repository; the service exposes safe stop/cancel behavior.
- Controller returns JSON maps for start/stop/results and standard HTTP status codes for errors.

## License

MIT