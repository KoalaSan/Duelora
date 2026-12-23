package com.buddyapps.duelora;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

final class CardGameRules {
    static final class Hand {
        final List<Card> held = new ArrayList<>();
        private final List<Card> remaining = new ArrayList<>();
        private final List<Card> discarded = new ArrayList<>();

        void reset(List<Card> shuffled) {
            held.clear();
            remaining.clear();
            discarded.clear();
            remaining.addAll(shuffled);
        }

        void refill(Random random) {
            while (held.size() < 5) {
                if (remaining.isEmpty()) {
                    if (discarded.isEmpty()) return;
                    Collections.shuffle(discarded, random);
                    remaining.addAll(discarded);
                    discarded.clear();
                }
                held.add(remaining.remove(remaining.size()-1));
            }
        }

        Card play(int slot) {
            if (slot < 0 || slot >= held.size()) return null;
            Card card = held.remove(slot);
            discarded.add(card);
            return card;
        }
    }

    static boolean recordCrown(int[] crowns, Result result) {
        if (!result.draw) crowns[result.firstPoints > result.secondPoints ? 0 : 1]++;
        return crowns[0] >= 3 || crowns[1] >= 3;
    }

    static final class Card {
        final String id;
        final String name;
        final String rarity;
        final int attack;
        final int defense;
        final String power;
        final String art;
        final String pack;
        final String franchise;
        final String sourceUrl;
        final String metadataLicense;
        final String imageLicense;

        Card(String id, String name, String rarity, int attack, int defense,
             String power, String art, String pack, String franchise, String sourceUrl,
             String metadataLicense, String imageLicense) {
            this.id = id;
            this.name = name;
            this.rarity = rarity;
            this.attack = attack;
            this.defense = defense;
            this.power = power;
            this.art = art;
            this.pack = pack;
            this.franchise = franchise;
            this.sourceUrl = sourceUrl;
            this.metadataLicense = metadataLicense;
            this.imageLicense = imageLicense;
        }
    }

    static final class Result {
        final int firstScore;
        final int secondScore;
        final int firstPoints;
        final int secondPoints;
        final boolean draw;

        Result(int firstScore, int secondScore, int firstPoints, int secondPoints,
               boolean draw) {
            this.firstScore = firstScore;
            this.secondScore = secondScore;
            this.firstPoints = firstPoints;
            this.secondPoints = secondPoints;
            this.draw = draw;
        }
    }

    private CardGameRules() {
    }

    static Result resolve(Card first, Card second, int firstLuck, int secondLuck) {
        boolean firstCancelled = "anular".equals(second.power)
                || "escudo".equals(second.power);
        boolean secondCancelled = "anular".equals(first.power)
                || "escudo".equals(first.power);
        int firstAttack = poweredAttack(first, second, firstCancelled, firstLuck);
        int secondAttack = poweredAttack(second, first, secondCancelled, secondLuck);
        if (!firstCancelled && "robo".equals(first.power)) {
            secondAttack -= 150;
        }
        if (!secondCancelled && "robo".equals(second.power)) {
            firstAttack -= 150;
        }
        int firstScore = Math.max(0, firstAttack - second.defense);
        int secondScore = Math.max(0, secondAttack - first.defense);
        if (firstScore == secondScore) {
            return new Result(firstScore, secondScore, 50, 50, true);
        }
        return firstScore > secondScore
                ? new Result(firstScore, secondScore, 100, 0, false)
                : new Result(firstScore, secondScore, 0, 100, false);
    }

    private static int poweredAttack(Card card, Card opponent, boolean cancelled, int luck) {
        int attack = card.attack;
        if (cancelled) {
            return attack;
        }
        switch (card.power) {
            case "doble":
                attack *= 2;
                break;
            case "contra":
                if (opponent.attack > card.attack) {
                    attack += 400;
                }
                break;
            case "robo":
                attack += 150;
                break;
            case "azar":
                attack += Math.max(0, Math.min(500, luck));
                break;
            case "reflejo":
                attack += opponent.attack / 2;
                break;
            default:
                break;
        }
        return attack;
    }
}
