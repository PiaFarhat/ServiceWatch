
CREATE TABLE IF NOT EXISTS applications (
                                            service_id TEXT PRIMARY KEY,
                                            name TEXT NOT NULL,
                                            host TEXT NOT NULL,
                                            health_port INTEGER NOT NULL,
                                            monitoring_enabled INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS logs (
                                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                                    service_id TEXT NOT NULL,
                                    timestamp TEXT NOT NULL,
                                    received_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                    severity TEXT NOT NULL
                                    CHECK (severity IN ('DEBUG', 'INFO', 'WARN', 'ERROR')),
    message TEXT NOT NULL,
    FOREIGN KEY (service_id)
    REFERENCES applications(service_id)
    );

CREATE TABLE IF NOT EXISTS health_checks (
                                             id INTEGER PRIMARY KEY AUTOINCREMENT,
                                             service_id TEXT NOT NULL,
                                             checked_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                             status TEXT NOT NULL
                                             CHECK (status IN ('UNKNOWN', 'UP', 'DOWN')),
    elapsed_ms INTEGER,
    failure_reason TEXT,
    FOREIGN KEY (service_id)
    REFERENCES applications(service_id)
    );
