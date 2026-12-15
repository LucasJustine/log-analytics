package io.github.lucasjustine.loganalytics.core.models;

import java.time.OffsetDateTime;

public record LogEntry(
    String ip,
    OffsetDateTime timestamp,
    String method,
    String path,
    int status,
    long bytes,
    String userAgent,
    int responseTimeMs) {}