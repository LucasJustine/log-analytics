package io.github.lucasjustine.loganalytics.core.stats;

import io.github.lucasjustine.loganalytics.core.models.LogEntry;

/**
 * Percentiles du temps de réponse (p50, p95, p99...), calculés avec un histogramme.
 *
 * <p>{@code counts[ms]} est le nombre de requêtes qui ont pris exactement {@code ms} millisecondes.
 * Les durées supérieures ou égales à {@code maxMs} sont rangées dans la dernière case : le résultat est
 * exact tant que le percentile cherché est inférieur à {@code maxMs} (voir {@link #overflow()}).
 *
 * <p>Mémoire : {@code 8 * (maxMs + 1)} octets, quel que soit le nombre de lignes.
 */
public class Percentiles implements LogStat<Percentiles> {

    public static final int DEFAULT_MAX_MS = 10_000;

    private final int maxMs;
    private final long[] counts;
    private long total;

    public Percentiles() {
        this(DEFAULT_MAX_MS);
    }

    /** @param maxMs durée maximale distinguée, en millisecondes (au moins 1) ; au-delà, tout est compté dans la dernière case */
    public Percentiles(int maxMs) {
        if (maxMs < 1) {
            throw new IllegalArgumentException("maxMs doit être >= 1 : " + maxMs);
        }
        this.maxMs = maxMs;
        this.counts = new long[maxMs + 1];
    }

    @Override
    public void add(LogEntry entry) {
        counts[Math.min(entry.responseTimeMs(), maxMs)]++;
        total++;
    }

    @Override
    public void merge(Percentiles other) {
        
        if (this.maxMs != other.maxMs) {
            throw new IllegalArgumentException(
                    "Cannot merge Percentiles with different maxMs: " + maxMs + " and " + other.maxMs);
        }
        for (int i = 0; i < counts.length; i++) {
            this.counts[i] += other.counts[i];
        }
        this.total += other.total;
    }

    /**
     * Plus petite durée (en ms) telle qu'au moins {@code p} des requêtes ont répondu en ce temps ou moins.
     *
     * @param p entre 0 (exclu) et 1 (inclus) : 0.5 pour la médiane, 0.99 pour le p99
     * @return la durée en ms, ou -1 si aucune requête n'a été ajoutée
     */
    public int percentile(double p) {
        if (!(p > 0 && p <= 1)) {
            throw new IllegalArgumentException("p doit être dans ]0, 1] : " + p);
        }
        if (total == 0) {
            return -1;
        }
        long target = (long) Math.ceil(p * total);
        long cumulative = 0;
        for (int ms = 0; ms < counts.length; ms++) {
            cumulative += counts[ms];
            if (cumulative >= target) {
                return ms;
            }
        }
        return maxMs;
    }

    /** Nombre de requêtes de {@code maxMs} ms ou plus : si ce nombre dépasse le reste à couvrir, les hauts percentiles sont tronqués. */
    public long overflow() {
        return counts[maxMs];
    }

    public long getTotal() {
        return total;
    }

    public int getMaxMs() {
        return maxMs;
    }

    /** Copie de l'histogramme : {@code getCounts()[ms]} = nombre de requêtes de {@code ms} ms. */
    public long[] getCounts() {
        return counts.clone();
    }
}
