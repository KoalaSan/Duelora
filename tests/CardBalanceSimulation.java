package com.buddyapps.duelora;

import java.util.Random;

public final class CardBalanceSimulation {
    public static void main(String[] args) {
        Random random = new Random(0xD0E10A);
        String[] powers = {"ninguno", "doble", "contra", "robo", "azar",
                "reflejo", "anular", "escudo"};
        int firstWins = 0;
        int secondWins = 0;
        int draws = 0;
        final int rounds = 100_000;
        for (int i = 0; i < rounds; i++) {
            CardGameRules.Card first = randomCard(random, powers);
            CardGameRules.Card second = randomCard(random, powers);
            CardGameRules.Result result = CardGameRules.resolve(first, second,
                    random.nextInt(501), random.nextInt(501));
            if (result.firstPoints == 100) {
                firstWins++;
            } else if (result.secondPoints == 100) {
                secondWins++;
            } else {
                draws++;
            }
        }
        double difference = Math.abs(firstWins - secondWins) * 100.0 / rounds;
        if (difference > 1.5 || firstWins + secondWins + draws != rounds) {
            throw new AssertionError("Unexpected player advantage after " + rounds + " duels.");
        }
        System.out.printf("PASS: %,d symmetric duels; P1 %.2f%%, P2 %.2f%%, draws %.2f%%%n",
                rounds, firstWins * 100.0 / rounds, secondWins * 100.0 / rounds,
                draws * 100.0 / rounds);
    }

    private static CardGameRules.Card randomCard(Random random, String[] powers) {
        return new CardGameRules.Card("sample", "Sample", "test",
                random.nextInt(301) + 100, random.nextInt(251) + 50,
                powers[random.nextInt(powers.length)], "", "simulation", "test",
                "", "MIT", "MIT");
    }
}
