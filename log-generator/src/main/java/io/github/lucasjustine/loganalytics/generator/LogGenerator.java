package io.github.lucasjustine.loganalytics.generator;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Génère des lignes de log d'accès web au format Apache « combined », avec le temps de réponse
 * (en millisecondes) ajouté en dernier champ :
 *
 * <pre>
 * 192.168.1.20 - - [01/Jan/2026:10:15:32 +0100] "GET /api/products/42 HTTP/1.1" 200 1534 "-" "Mozilla/5.0" 87
 * </pre>
 *
 * Pour une même graine et les mêmes paramètres, la sortie est identique (aucune dépendance à
 * l'heure courante), ce qui rend les benchmarks comparables.
 */
public final class LogGenerator {

    /** Résumé d'une génération. */
    public record Result(long lines, long corruptedLines, long serverErrors) {}

    private static final ZoneOffset ZONE = ZoneOffset.ofHours(1);
    private static final long START_EPOCH_MS = Instant.parse("2025-12-31T23:00:00Z").toEpochMilli(); // 01/01/2026 00:00 +01:00
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("dd/MMM/yyyy:HH:mm:ss Z", Locale.ENGLISH).withZone(ZONE);

    private static final String[] PATHS = {
        "/", "/api/products", "/api/products/42", "/api/login", "/api/logout", "/api/cart", "/api/cart/items",
        "/api/orders", "/api/orders/1001", "/api/users/me", "/api/search?q=shoes", "/api/search?q=timeout",
        "/static/app.js", "/static/style.css", "/static/logo.png", "/health", "/api/payments",
        "/api/categories", "/api/recommendations", "/api/reviews", "/favicon.ico", "/robots.txt",
        "/admin", "/admin/users", "/api/stats", "/api/notifications", "/api/settings", "/api/export",
        "/docs", "/about"
    };
    private static final String[] METHODS = {"GET", "GET", "GET", "GET", "GET", "GET", "POST", "POST", "PUT", "DELETE", "PATCH"};
    private static final int[] SERVER_ERRORS = {500, 500, 500, 502, 503, 504};
    private static final int[] CLIENT_ERRORS = {400, 401, 403, 404, 404, 404, 429};

    private static final WeightedPicker<Integer> OK_STATUS =
            new WeightedPicker<>(List.of(200, 304, 301, 201, 204), new double[] {85, 8, 3, 2, 2});
    private static final WeightedPicker<String> PATH_PICKER = WeightedPicker.zipf(List.of(PATHS));
    
    private static final String[] USER_AGENTS = {
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_2) AppleWebKit/605.1.15 Safari/17.2",
        "Mozilla/5.0 (X11; Linux x86_64; rv:121.0) Gecko/20100101 Firefox/121.0",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_2 like Mac OS X) Mobile/15E148",
        "curl/8.4.0",
        "Googlebot/2.1 (+http://www.google.com/bot.html)"
    };
    private static final int IP_POOL_SIZE = 5_000;

    private final Random random;
    private final double errorRate;
    private final double corruptRate;
    private final String[] ipPool;

    /**
     * @param seed        graine du générateur aléatoire
     * @param errorRate   proportion de réponses 5xx, entre 0 et 1
     * @param corruptRate proportion de lignes volontairement invalides, entre 0 et 1
     */
    public LogGenerator(long seed, double errorRate, double corruptRate) {
        requireRate(errorRate, "errorRate");
        requireRate(corruptRate, "corruptRate");
        this.random = new Random(seed);
        this.errorRate = errorRate;
        this.corruptRate = corruptRate;
        this.ipPool = new String[IP_POOL_SIZE];
        for (int i = 0; i < IP_POOL_SIZE; i++) {
            ipPool[i] = random.nextInt(1, 224) + "." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
        }
    }

    /** Écrit {@code lines} lignes dans {@code out}, sans fermer le flux. */
    public Result generate(long lines, Writer out) throws IOException {
        if (lines < 0) {
            throw new IllegalArgumentException("lines doit être >= 0");
        }
        StringBuilder sb = new StringBuilder(256);
        long epochMs = START_EPOCH_MS;
        long cachedSecond = Long.MIN_VALUE;
        String cachedTimestamp = null;
        long corrupted = 0;
        long serverErrors = 0;

        for (long i = 0; i < lines; i++) {
            epochMs += random.nextInt(20); // 0 à 19 ms entre deux requêtes
            long second = epochMs / 1000;
            if (second != cachedSecond) {
                cachedSecond = second;
                cachedTimestamp = TIMESTAMP.format(Instant.ofEpochMilli(epochMs));
            }

            int status = pickStatus();
            if (status >= 500) {
                serverErrors++;
            }

            sb.setLength(0);
            sb.append(ipPool[random.nextInt(IP_POOL_SIZE)]).append(" - - [").append(cachedTimestamp).append("] \"")
                    .append(METHODS[random.nextInt(METHODS.length)]).append(' ').append(PATH_PICKER.pick(random)).append(" HTTP/1.1\" ")
                    .append(status).append(' ').append(responseSize(status)).append(" \"-\" \"")
                    .append(USER_AGENTS[random.nextInt(USER_AGENTS.length)]).append("\" ").append(responseTime(status));

            if (corruptRate > 0 && random.nextDouble() < corruptRate) {
                corrupt(sb);
                corrupted++;
            }
            out.append(sb).append('\n');
        }
        out.flush();
        return new Result(lines, corrupted, serverErrors);
    }

    private int pickStatus() {
        double r = random.nextDouble();
        if (r < errorRate) {
            return SERVER_ERRORS[random.nextInt(SERVER_ERRORS.length)];
        }
        if (r < errorRate + 0.03) { // environ 3 % d'erreurs client
            return CLIENT_ERRORS[random.nextInt(CLIENT_ERRORS.length)];
        }
        return OK_STATUS.pick(random);
    }

    private int responseSize(int status) {
        if (status == 204 || status == 304) {
            return 0;
        }
        return 200 + random.nextInt(20_000);
    }

    /** Temps de réponse en ms : majoritairement rapide, queue lente, plus lent en cas d'erreur serveur. */
    private int responseTime(int status) {
        int base = 5 + (int) (-Math.log(1 - random.nextDouble()) * 60);
        if (status >= 500) {
            base += 200 + random.nextInt(1500);
        }
        return base;
    }

    /** Rend la ligne invalide de l'une des trois façons ; aucune ne correspond au format attendu. */
    private void corrupt(StringBuilder line) {
        switch (random.nextInt(3)) {
            case 0 -> {
                line.setLength(0);
                line.append("#### ligne corrompue ").append(random.nextInt(1_000_000));
            }
            case 1 -> line.setLength(line.indexOf("\"") + 5); // tronquée dans la requête, guillemet fermant absent
            default -> {
                int statusStart = line.indexOf("HTTP/1.1\" ") + "HTTP/1.1\" ".length();
                line.replace(statusStart, statusStart + 3, "abc"); // code de statut non numérique
            }
        }
    }

    private static void requireRate(double value, String name) {
        if (value < 0 || value > 1) {
            throw new IllegalArgumentException(name + " doit être entre 0 et 1 : " + value);
        }
    }
}
