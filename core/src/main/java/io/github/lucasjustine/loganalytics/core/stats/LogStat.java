package io.github.lucasjustine.loganalytics.core.stats;

import io.github.lucasjustine.loganalytics.core.models.LogEntry;

public interface LogStat<S extends LogStat<S>> {
    public void add(LogEntry entry);

    public void merge(S other);
}
