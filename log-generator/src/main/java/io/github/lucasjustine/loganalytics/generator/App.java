package io.github.lucasjustine.loganalytics.generator;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;


public class App {

    private static final String USAGE = """
            Usage : java -jar log-generator.jar --lines N --out FICHIER [options]

              --lines N          nombre de lignes à générer (obligatoire)
              --out FICHIER      fichier de sortie (obligatoire)
              --error-rate R     proportion de réponses 5xx, entre 0 et 1 (défaut 0.02)
              --corrupt-rate R   proportion de lignes volontairement invalides (défaut 0.001)
              --seed S           graine aléatoire, pour des fichiers reproductibles (défaut 42)
            """;

    public static void main(String[] args) throws IOException {
        Map<String, String> options;
        long lines;
        Path out;
        double errorRate;
        double corruptRate;
        long seed;
        try {
            options = parse(args);
            lines = Long.parseLong(required(options, "lines"));
            out = Path.of(required(options, "out"));
            errorRate = Double.parseDouble(options.getOrDefault("error-rate", "0.02"));
            corruptRate = Double.parseDouble(options.getOrDefault("corrupt-rate", "0.001"));
            seed = Long.parseLong(options.getOrDefault("seed", "42"));
            if (lines < 0) {
                throw new IllegalArgumentException("--lines doit être >= 0");
            }
        } catch (IllegalArgumentException e) {
            System.err.println("Erreur : " + e.getMessage());
            System.err.println(USAGE);
            System.exit(2);
            return;
        }

        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }

        LogGenerator generator = new LogGenerator(seed, errorRate, corruptRate);
        long start = System.nanoTime();
        LogGenerator.Result result;
        try (BufferedWriter writer = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
            result = generator.generate(lines, writer);
        }
        double seconds = (System.nanoTime() - start) / 1e9;

        System.out.printf("%,d lignes écrites dans %s en %.2f s (%,.0f lignes/s)%n",
                result.lines(), out, seconds, seconds > 0 ? result.lines() / seconds : 0);
        System.out.printf("dont %,d erreurs 5xx et %,d lignes corrompues (graine %d)%n",
                result.serverErrors(), result.corruptedLines(), seed);
    }

    private static Map<String, String> parse(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            if (!args[i].startsWith("--")) {
                throw new IllegalArgumentException("argument inattendu : " + args[i]);
            }
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("valeur manquante pour " + args[i]);
            }
            options.put(args[i].substring(2), args[i + 1]);
        }
        return options;
    }

    private static String required(Map<String, String> options, String name) {
        String value = options.get(name);
        if (value == null) {
            throw new IllegalArgumentException("option obligatoire manquante : --" + name);
        }
        return value;
    }
}
