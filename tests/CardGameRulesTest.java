package com.buddyapps.duelora;

public final class CardGameRulesTest {
    private static CardGameRules.Card card(String id, int attack, int defense, String power) {
        return new CardGameRules.Card(id, id, "comun", attack, defense, power,
                "", "test", "Test", "", "MIT", "MIT");
    }

    private static void equal(int expected, int actual, String message) {
        if (expected != actual) {
            throw new AssertionError(message + ": expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        CardGameRules.Result normal = CardGameRules.resolve(
                card("a", 300, 20, "ninguno"), card("b", 250, 40, "ninguno"), 0, 0);
        equal(260, normal.firstScore, "normal attack after defence");
        equal(0, normal.secondPoints, "normal winner points");

        CardGameRules.Result doubleCancelled = CardGameRules.resolve(
                card("double", 200, 0, "doble"), card("shield", 200, 0, "escudo"), 0, 0);
        equal(200, doubleCancelled.firstScore, "shield cancels double");
        equal(200, doubleCancelled.secondScore, "shield has no attack bonus");
        equal(50, doubleCancelled.firstPoints, "cancelled powers draw");

        int[] crowns = {0, 0};
        for(int i=0;i<6;i++) {
            if(CardGameRules.recordCrown(crowns,doubleCancelled))
                throw new AssertionError("Draws cannot finish a crown match");
        }
        equal(0,crowns[0]+crowns[1],"Draws grant no crowns");
        for(int i=1;i<=3;i++) {
            if(CardGameRules.recordCrown(crowns,normal)!=(i==3))
                throw new AssertionError("The third victory must finish the match");
        }
        equal(3,crowns[0],"Crown winner");
        equal(0,crowns[1],"Crown loser");

        CardGameRules.Result steal = CardGameRules.resolve(
                card("steal", 200, 0, "robo"), card("plain", 250, 0, "ninguno"), 0, 0);
        equal(350, steal.firstScore, "steal bonus");
        equal(100, steal.secondScore, "steal subtracts from rival");

        CardGameRules.Result counter = CardGameRules.resolve(
                card("counter", 100, 0, "contra"), card("strong", 200, 0, "ninguno"), 0, 0);
        equal(500, counter.firstScore, "counter uses base attack comparison");

        CardGameRules.Result reflection = CardGameRules.resolve(
                card("reflect", 100, 0, "reflejo"), card("enemy", 300, 0, "ninguno"), 0, 0);
        equal(250, reflection.firstScore, "reflection adds half base enemy attack");

        CardGameRules.Result luck = CardGameRules.resolve(
                card("luck", 100, 0, "azar"), card("plain", 100, 0, "ninguno"), 500, 0);
        equal(600, luck.firstScore, "server luck bonus");
        CardGameRules.Result cappedLuck = CardGameRules.resolve(
                card("luck", 100, 0, "azar"), card("plain", 100, 0, "ninguno"), 900, 0);
        equal(600, cappedLuck.firstScore, "luck is capped");

        CardGameRules.Result tie = CardGameRules.resolve(
                card("low-a", 5, 20, "ninguno"), card("low-b", 10, 30, "ninguno"), 0, 0);
        equal(50, tie.firstPoints, "clamped scores award draw points");
        equal(50, tie.secondPoints, "draw awards both players");

        System.out.println("PASS: 8 authoritative card rule assertions");
    }
}
