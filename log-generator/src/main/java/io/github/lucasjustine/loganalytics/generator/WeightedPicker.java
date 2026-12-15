package io.github.lucasjustine.loganalytics.generator;

import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Tire un élément au hasard, avec une probabilité proportionnelle à son poids.
 *
 * <p>Les poids sont stockés <b>cumulés</b> : pour les poids {85, 8, 3, 2, 2} on garde
 * {85, 93, 96, 98, 100}. Un tirage entre 0 et 100 tombe dans la tranche d'un élément, et une
 * recherche dichotomique retrouve laquelle.
 */
final class WeightedPicker<T> {

    private final List<T> items;
    private final double[] cumulativeWeights;

    WeightedPicker(List<T> items, double[] weights) {
        if (items.isEmpty() || items.size() != weights.length) {
            throw new IllegalArgumentException("il faut autant de poids que d'éléments, et au moins un");
        }
        this.items = List.copyOf(items);
        this.cumulativeWeights = new double[weights.length];
        double sum = 0;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] <= 0) {
                throw new IllegalArgumentException("les poids doivent être > 0");
            }
            sum += weights[i];
            cumulativeWeights[i] = sum;
        }
    }

    /** Loi de Zipf : l'élément de rang k a un poids 1/k (le premier de la liste est le plus fréquent). */
    static <T> WeightedPicker<T> zipf(List<T> items) {
        double[] weights = new double[items.size()];
        for (int rank = 1; rank <= weights.length; rank++) {
            weights[rank - 1] = 1.0 / rank;
        }
        return new WeightedPicker<>(items, weights);
    }

    T pick(Random random) {
        double target = random.nextDouble() * cumulativeWeights[cumulativeWeights.length - 1];
        int index = Arrays.binarySearch(cumulativeWeights, target);
        if (index < 0) {
            index = -index - 1; // point d'insertion = première tranche dont le cumul dépasse le tirage
        }
        return items.get(Math.min(index, items.size() - 1));
    }
}
