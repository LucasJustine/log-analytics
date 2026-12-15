package io.github.lucasjustine.loganalytics.core.parser;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;

import io.github.lucasjustine.loganalytics.core.models.LogEntry;


public final class LogParser {

    private static final byte[] MONTHS = "JanFebMarAprMayJunJulAugSepOctNovDec".getBytes(StandardCharsets.US_ASCII);

    private final byte[] lastTsKey = new byte[26];
    private OffsetDateTime lastTs;

    /**
     * Parse la ligne {@code b[start, end)} (sans le '\n'). Renvoie {@code null} si la ligne est invalide.
     * Aucune exception n'est levée pour une ligne mal formée.
     */
    public LogEntry parse(byte[] b, int start, int end) {
        if (end > start && b[end - 1] == '\r') end--;          // fichiers CRLF

        int sp = indexOf(b, ' ', start, end);                   // fin de l'IP
        if (sp <= start) return null;
        int open = indexOf(b, '[', sp + 1, end);
        if (open < 0) return null;
        int close = indexOf(b, ']', open + 1, end);
        if (close < 0) return null;
        int q1 = indexOf(b, '"', close + 1, end);               // début de la requête
        if (q1 < 0) return null;
        int q2 = indexOf(b, '"', q1 + 1, end);                  // fin de la requête
        if (q2 < 0) return null;

        int m1 = indexOf(b, ' ', q1 + 1, q2);                   // fin de la méthode
        if (m1 < 0) return null;
        int m2 = indexOf(b, ' ', m1 + 1, q2);                   // fin du chemin
        if (m2 < 0) return null;

        int s1 = q2 + 2;                                        // début du statut
        if (s1 >= end || b[q2 + 1] != ' ') return null;
        int s2 = indexOf(b, ' ', s1, end);
        if (s2 < 0) return null;
        int b2 = indexOf(b, ' ', s2 + 1, end);                  // fin de la taille
        if (b2 < 0) return null;

        int r1 = indexOf(b, '"', b2 + 1, end);                  // referer (ignoré)
        if (r1 < 0) return null;
        int r2 = indexOf(b, '"', r1 + 1, end);
        if (r2 < 0) return null;
        int u1 = indexOf(b, '"', r2 + 1, end);                  // user-agent
        if (u1 < 0) return null;
        int u2 = indexOf(b, '"', u1 + 1, end);
        if (u2 < 0) return null;

        int t1 = u2 + 2;                                        // temps de réponse
        if (t1 > end || b[u2 + 1] != ' ') return null;

        long status = parseLong(b, s1, s2);
        if (status < 0 || status > 999) return null;

        long bytes = (b2 - s2 == 2 && b[s2 + 1] == '-') ? 0 : parseLong(b, s2 + 1, b2);   // "-" = 0 octet
        if (bytes < 0) return null;

        long responseTime = parseLong(b, t1, end);
        if (responseTime < 0 || responseTime > Integer.MAX_VALUE) return null;

        OffsetDateTime timestamp = timestamp(b, open + 1, close);
        if (timestamp == null) return null;

        return new LogEntry(
            string(b, start, sp),
            timestamp,
            method(b, q1 + 1, m1),
            string(b, m1 + 1, m2),
            (int) status,
            bytes,
            string(b, u1 + 1, u2),
            (int) responseTime);
    }

    // ---------------------------------------------------------------- date

    private OffsetDateTime timestamp(byte[] b, int from, int to) {
        if (to - from != 26) return null;
        if (lastTs != null && Arrays.equals(b, from, to, lastTsKey, 0, 26)) {
            return lastTs;                                      // même seconde : aucune allocation
        }
        OffsetDateTime ts = parseTimestamp(b, from);
        if (ts != null) {
            System.arraycopy(b, from, lastTsKey, 0, 26);
            lastTs = ts;
        }
        return ts;
    }

    /**
     * Lit une date du format {@code 01/Jan/2026:10:15:32 +0100}.
     *
     * <pre>
     * 01/Jan/2026:10:15:32 +0100
     * 0         1         2
     * 01234567890123456789012345
     * </pre>
     */
    private static OffsetDateTime parseTimestamp(byte[] b, int from) {
        if (b[from + 2] != '/' || b[from + 6] != '/'
                || b[from + 11] != ':' || b[from + 14] != ':' || b[from + 17] != ':'
                || b[from + 20] != ' ') {
            return null;
        }
        int day = digits(b, from, 2);
        int year = digits(b, from + 7, 4);
        int hour = digits(b, from + 12, 2);
        int minute = digits(b, from + 15, 2);
        int second = digits(b, from + 18, 2);
        int offsetHours = digits(b, from + 22, 2);
        int offsetMinutes = digits(b, from + 24, 2);

        int month = 0;
        for (int m = 0; m < 12; m++) {
            int k = m * 3;
            if (MONTHS[k] == b[from + 3] && MONTHS[k + 1] == b[from + 4] && MONTHS[k + 2] == b[from + 5]) {
                month = m + 1;
                break;
            }
        }

        byte sign = b[from + 21];
        if ((day | year | hour | minute | second | offsetHours | offsetMinutes) < 0
                || month == 0 || (sign != '+' && sign != '-')) {
            return null;
        }

        int offsetSeconds = (offsetHours * 3600 + offsetMinutes * 60) * (sign == '-' ? -1 : 1);
        try {
            return OffsetDateTime.of(year, month, day, hour, minute, second, 0,
                    ZoneOffset.ofTotalSeconds(offsetSeconds));
        } catch (DateTimeException e) {                         // 31 février, 25 h... : rare
            return null;
        }
    }

    // ---------------------------------------------------------------- méthode HTTP

    private static String method(byte[] b, int from, int to) {
        switch (to - from) {
            case 3:
                if (b[from] == 'G' && b[from + 1] == 'E' && b[from + 2] == 'T') return "GET";
                if (b[from] == 'P' && b[from + 1] == 'U' && b[from + 2] == 'T') return "PUT";
                break;
            case 4:
                if (b[from] == 'P' && b[from + 1] == 'O' && b[from + 2] == 'S' && b[from + 3] == 'T') return "POST";
                if (b[from] == 'H' && b[from + 1] == 'E' && b[from + 2] == 'A' && b[from + 3] == 'D') return "HEAD";
                break;
            case 5:
                if (b[from] == 'P' && b[from + 1] == 'A' && b[from + 2] == 'T'
                        && b[from + 3] == 'C' && b[from + 4] == 'H') return "PATCH";
                break;
            case 6:
                if (b[from] == 'D' && b[from + 1] == 'E' && b[from + 2] == 'L'
                        && b[from + 3] == 'E' && b[from + 4] == 'T' && b[from + 5] == 'E') return "DELETE";
                break;
            case 7:
                if (b[from] == 'O' && b[from + 1] == 'P' && b[from + 2] == 'T' && b[from + 3] == 'I'
                        && b[from + 4] == 'O' && b[from + 5] == 'N' && b[from + 6] == 'S') return "OPTIONS";
                break;
        }
        return new String(b, from, to - from, StandardCharsets.ISO_8859_1);
    }

    // ---------------------------------------------------------------- utilitaires

    private static String string(byte[] b, int from, int to) {
        return new String(b, from, to - from, StandardCharsets.UTF_8);
    }

    private static int indexOf(byte[] b, char c, int from, int end) {
        for (int i = from; i < end; i++) {
            if (b[i] == c) return i;
        }
        return -1;
    }

    private static long parseLong(byte[] b, int from, int to) {
        int len = to - from;
        if (len <= 0 || len > 18) return -1;
        long v = 0;
        for (int i = from; i < to; i++) {
            int d = b[i] - '0';
            if (d < 0 || d > 9) return -1;
            v = v * 10 + d;
        }
        return v;
    }

    /** Lit {@code count} chiffres à partir de {@code from}. Renvoie -1 si l'un n'est pas un chiffre. */
    private static int digits(byte[] b, int from, int count) {
        int value = 0;
        for (int i = from; i < from + count; i++) {
            int d = b[i] - '0';
            if (d < 0 || d > 9) return -1;
            value = value * 10 + d;
        }
        return value;
    }
}