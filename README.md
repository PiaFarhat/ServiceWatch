# ServiceWatch

**OOP2 Project — Java Desktop Application**

ServiceWatch is a small monitoring system we built in Java. Imagine a shop with separate Sales and Stock programs: when something fails, checking both programs individually is inconvenient. Our solution collects their log messages in one window and checks whether each program is responding.

The system has **three separate desktop processes**: the central ServiceWatch monitor, Sales App, and Stock App. Both demo apps use the **same reusable Java SDK**. This README describes what the system should do and gives enough technical direction to build a functionally similar version.

## Section A — Functional

### A.1 What the user sees

| Screen | Main functions |
| --- | --- |
| **Overview** | Live counts for registered apps, total logs, ERROR logs, and healthy apps; recent activity. |
| **Application Logs** | Log table and details; combined text, application, severity, and time filters; matching counts and refresh. |
| **Health Monitoring** | Current **UP / DOWN / UNKNOWN** status and previous checks, including response times or failure reasons. |
| **Applications** | Register a service with an ID, name, host, and health port; edit its settings and enable/disable checks. Service IDs stay fixed. |

The Swing interface uses a modern FlatLaf style. It refreshes automatically, provides manual refresh, and stays usable when resized: wide layouts can have a sidebar, while compact layouts stack content or allow scrolling.

### A.2 Sales and Stock examples

Both demo apps are small desktop windows with three buttons:

| Application | INFO | WARN | ERROR |
| --- | --- | --- | --- |
| **Sales** | Sale completed | Low stock warning | Payment failed |
| **Stock** | Stock updated | Stock below minimum | Stock update failed |

Each click sends a timestamped log to the monitor. **DEBUG** is also supported by the SDK, even though the demos focus on INFO, WARN, and ERROR. If the monitor is closed, the demo windows must continue working.

A health result means: **UP** = correct reply, **DOWN** = connection failed/timed out or reply was invalid, **UNKNOWN** = no check has completed yet. Closing Stock should change it to DOWN after a check; reopening it should return it to UP. Health checks test the SDK listener, not every business feature of the program.

### A.3 One-minute demonstration

1. Start the monitor, Sales, and Stock as separate programs.
2. Press INFO, WARN, and ERROR buttons in both demos; watch their messages appear in **Application Logs**.
3. Combine the search, application, severity, and time filters. Open a log's full details and check the counts.
4. Show both applications as UP. Close Stock, wait for DOWN, then restart it and show UP again.
5. Restart the monitor to show that earlier logs, registered apps, and health history are still saved.

## Section B — Technical

### B.1 Tools and project structure

Use **Java 21**, **Maven**, **Swing + FlatLaf**, **SQLite + JDBC**, **Gson**, and the JDK's **Socket / ServerSocket** classes. Use threads for networking and scheduled checks, and SwingWorker / the Event Dispatch Thread (EDT) for safe GUI updates. No web server, external database server, or OpenTelemetry library is needed; the idea is *inspired* by OpenTelemetry, but the protocol and SDK are our own.

```text
ServiceWatch/
├── pom.xml                         # Central monitor Maven project
├── src/main/java/com/servicewatch/
│   ├── Main.java                   # Startup and clean shutdown
│   ├── database/                   # DatabaseManager, repositories
│   ├── server/                     # LogCollector
│   ├── health/                     # HealthCheckService
│   └── ui/                         # MonitorFrame, HealthPanel,
│                                    ApplicationPanel, UiStyles
├── src/main/resources/schema.sql   # SQLite setup
├── servicewatch-sdk/pom.xml        # Reusable SDK JAR
├── sales-app/pom.xml               # Independent Sales process
└── stock-app/pom.xml               # Independent Stock process
```

**Important design rule:** build and verify the central monitor first. The monitor must work **without importing SDK classes**. After that, build the SDK JAR and use it from both demo apps. **Only the central monitor accesses SQLite**.

### B.2 Database (minimum required data)

SQLite stores data in `servicewatch.db` in the monitor's working directory. Create the tables in `schema.sql` with primary/foreign keys:

| Table | Required information |
| --- | --- |
| `applications` | Unique, unchangeable `service_id`; `name`, `host`, `health_port`, `monitoring_enabled`. |
| `logs` | Auto-generated `id`; registered `service_id`, event `timestamp`, `severity`, `message`, and database receipt time. |
| `health_checks` | Auto-generated `id`; `service_id`, `checked_at`, `status`, `elapsed_ms`, and `failure_reason` (when applicable). |

Use JDBC `PreparedStatement` and `ResultSet`; close connections and statements properly. Store timestamps consistently (for example, ISO 8601). Keep the data between restarts and use database queries for filters and summary counts. Register **sales** and **stock** before sending their logs.

### B.3 TCP protocol and health checks

Communicate over **localhost** using **one UTF-8 JSON object per line**. Each connection contains **one request and one reply**, then closes. Default ports: **9000** for logs, **9001** for Sales health, **9002** for Stock health.

```json
{"type":"LOG","serviceId":"sales","timestamp":"2026-11-21T10:00:00Z","severity":"INFO","message":"Sale completed"}
```

For a valid log, the collector checks required fields, severity (`DEBUG`, `INFO`, `WARN`, `ERROR`), and whether the service is registered. **Save it before replying** `{"type":"ACK"}`. For invalid data or database failure, reply `{"type":"ERROR","message":"reason"}`. Keep accepting other clients after any bad request.

For health checks, the monitor sends `{"type":"PING"}` to a registered application's health port. The SDK listener answers `{"type":"PONG","serviceId":"sales"}` (or `stock`). The service ID must match. Record each check's result, elapsed time, and any failure reason; use connection/read timeouts and a configurable check interval.

### B.4 SDK and threading rules

Provide a reusable `com.servicewatch.sdk.ServiceWatchClient`, configured with **service ID, collector host/port, and local health port**. Example:

```java
ServiceWatchClient monitor =
    new ServiceWatchClient("sales", "localhost", 9000, 9001);
monitor.info("Sale completed");
monitor.warn("Low stock");
monitor.error("Payment failed");
```

The `debug`, `info`, `warn`, and `error` methods should quickly create a log and enqueue it rather than block the GUI. Use a **bounded thread-safe queue (1,000 messages in our implementation)** and a background sender thread. The sender serializes logs with Gson, opens a socket with connect/read timeouts, writes one JSON line, reads ACK/ERROR, then closes it. Log methods indicate whether enqueueing succeeded; a queue-full condition must be reported.

Run the health listener on its own background thread. The central collector accepts clients in the background, while a separate scheduled worker performs health checks. Database loading must not freeze Swing; update components on the EDT. Stop workers, listeners, and sockets cleanly when each program closes.

**Failure policy:** the demo apps must not crash if port 9000 is unavailable. Report the send failure; **no automatic retry or guaranteed delivery** is provided. Failed logs may be lost, and unsent queued logs may be discarded at shutdown. A timeout after sending can leave delivery uncertain.

### B.5 Build and run

Install **JDK 21** and **Maven**, then open the root folder in IntelliJ. From the root directory, run:

```powershell
mvn -f .\servicewatch-sdk\pom.xml clean install
mvn -f .\pom.xml clean compile
mvn -f .\sales-app\pom.xml clean compile
mvn -f .\stock-app\pom.xml clean compile
```

The SDK JAR is built in `servicewatch-sdk/target/` (in our project: `servicewatch-sdk-1.0.0.jar`). Run these main classes separately: `com.servicewatch.Main`, `com.servicewatch.sales.SalesApp`, and `com.servicewatch.stock.StockApp`. Start the monitor first. Keep its working directory at the root of ServiceWatch so it uses the expected database file. Close any older test processes occupying ports 9000–9002.

### B.6 What a finished implementation must pass

| Test | Expected result |
| --- | --- |
| **Central monitor alone** | A temporary socket sender gets ACK for a valid log and ERROR for an invalid log, without the SDK. |
| **Logs and filters** | Both apps' messages are saved; combined filters, details, and counts work correctly. |
| **Health and recovery** | Stop a demo → DOWN; restart it → UP; history is recorded. |
| **Concurrency** | Logs arrive while health checks and UI refresh continue without freezing. |
| **Persistence** | Restart monitor → applications, logs, and check history remain. |
| **Monitor outage** | Sales/Stock stay open, report delivery failures, and send new logs after the monitor returns. |
| **Window resizing** | Main UI and both demo windows keep controls accessible with responsive layout/scrolling. |

The system is a **Java desktop monitoring project**, not a full observability platform. It does not implement distributed tracing or guaranteed message delivery. The goal is to demonstrate OOP, reusable libraries, JDBC, JSON, sockets, threads, and GUI design in one working project.
