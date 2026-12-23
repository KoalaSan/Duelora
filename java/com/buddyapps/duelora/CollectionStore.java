package com.buddyapps.duelora;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.security.SecureRandom;
import java.util.Base64;

final class CollectionStore extends SQLiteOpenHelper {
    private static final String DB_NAME = "duelora-collection.db";
    private static final int DB_VERSION = 1;
    private final SecureRandom variantRandom = new SecureRandom();

    CollectionStore(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE profiles (player_id TEXT PRIMARY KEY, coins INTEGER NOT NULL, "
                + "dust INTEGER NOT NULL, xp INTEGER NOT NULL, daily_claim TEXT NOT NULL, "
                + "pity INTEGER NOT NULL, matches INTEGER NOT NULL, wins INTEGER NOT NULL, "
                + "auth_token TEXT NOT NULL)");
        db.execSQL("CREATE TABLE inventory (player_id TEXT NOT NULL, card_id TEXT NOT NULL, "
                + "quantity INTEGER NOT NULL, favorite INTEGER NOT NULL, variant TEXT NOT NULL, "
                + "obtained_at INTEGER NOT NULL, PRIMARY KEY(player_id, card_id), "
                + "FOREIGN KEY(player_id) REFERENCES profiles(player_id) ON DELETE CASCADE)");
        db.execSQL("CREATE TABLE decks (player_id TEXT NOT NULL, deck_id TEXT NOT NULL, "
                + "name TEXT NOT NULL, cards_json TEXT NOT NULL, cover TEXT NOT NULL, "
                + "updated_at INTEGER NOT NULL, PRIMARY KEY(player_id, deck_id), "
                + "FOREIGN KEY(player_id) REFERENCES profiles(player_id) ON DELETE CASCADE)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("Unsupported collection database upgrade.");
    }

    synchronized boolean hasProfile(String playerId) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT 1 FROM profiles WHERE player_id=?", new String[]{playerId})) {
            return cursor.moveToFirst();
        }
    }

    synchronized void createProfile(String playerId, List<CardGameRules.Card> catalog,
                                    SecureRandom random) {
        if (hasProfile(playerId)) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues profile = new ContentValues();
            profile.put("player_id", playerId);
            profile.put("coins", 300);
            profile.put("dust", 0);
            profile.put("xp", 0);
            profile.put("daily_claim", "");
            profile.put("pity", 0);
            profile.put("matches", 0);
            profile.put("wins", 0);
            byte[] tokenBytes = new byte[24];
            variantRandom.nextBytes(tokenBytes);
            profile.put("auth_token", Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(tokenBytes));
            db.insertOrThrow("profiles", null, profile);

            List<CardGameRules.Card> starter = new ArrayList<>(catalog);
            Collections.shuffle(starter, random);
            int count = Math.min(30, starter.size());
            for (int i = 0; i < count; i++) {
                addCard(db, playerId, starter.get(i), 1);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    synchronized boolean authenticate(String playerId, String token) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT auth_token FROM profiles WHERE player_id=?",
                new String[]{playerId})) {
            if (!cursor.moveToFirst()) return false;
            byte[] stored = cursor.getString(0).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            byte[] provided = (token == null ? "" : token)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return java.security.MessageDigest.isEqual(stored, provided);
        }
    }

    synchronized String profileToken(String playerId) {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT auth_token FROM profiles WHERE player_id=?",
                new String[]{playerId})) {
            return cursor.moveToFirst() ? cursor.getString(0) : "";
        }
    }

    synchronized JSONObject profile(String playerId, int catalogSize) throws JSONException {
        SQLiteDatabase db = getReadableDatabase();
        JSONObject result = new JSONObject();
        try (Cursor cursor = db.rawQuery(
                "SELECT coins,dust,xp,daily_claim,pity,matches,wins FROM profiles WHERE player_id=?",
                new String[]{playerId})) {
            if (!cursor.moveToFirst()) return result;
            result.put("playerId", playerId);
            result.put("coins", cursor.getInt(0));
            result.put("dust", cursor.getInt(1));
            result.put("xp", cursor.getInt(2));
            result.put("level", 1 + cursor.getInt(2) / 500);
            result.put("dailyClaim", cursor.getString(3));
            result.put("dailyAvailable", !new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    .format(new Date()).equals(cursor.getString(3)));
            result.put("pity", cursor.getInt(4));
            result.put("matches", cursor.getInt(5));
            result.put("wins", cursor.getInt(6));
        }
        try (Cursor cursor = db.rawQuery(
                "SELECT COUNT(*),COALESCE(SUM(quantity),0) FROM inventory WHERE player_id=?",
                new String[]{playerId})) {
            if (cursor.moveToFirst()) {
                result.put("uniqueCards", cursor.getInt(0));
                result.put("totalCards", cursor.getInt(1));
            }
        }
        result.put("catalogSize", catalogSize);
        result.put("completion", catalogSize == 0 ? 0
                : Math.min(100, result.optInt("uniqueCards") * 100 / catalogSize));
        return result;
    }

    synchronized Map<String, InventoryItem> inventory(String playerId) {
        Map<String, InventoryItem> result = new HashMap<>();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT card_id,quantity,favorite,variant,obtained_at FROM inventory WHERE player_id=?",
                new String[]{playerId})) {
            while (cursor.moveToNext()) {
                result.put(cursor.getString(0), new InventoryItem(cursor.getInt(1),
                        cursor.getInt(2) != 0, cursor.getString(3), cursor.getLong(4)));
            }
        }
        return result;
    }

    synchronized boolean claimDaily(String playerId, String date, List<CardGameRules.Card> rewards)
            throws JSONException {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor cursor = db.rawQuery(
                    "SELECT daily_claim FROM profiles WHERE player_id=?",
                    new String[]{playerId})) {
                if (!cursor.moveToFirst() || date.equals(cursor.getString(0))) return false;
            }
            db.execSQL("UPDATE profiles SET daily_claim=?,coins=coins+150,xp=xp+50 WHERE player_id=?",
                    new Object[]{date, playerId});
            for (CardGameRules.Card card : rewards) addCard(db, playerId, card, 1);
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    synchronized boolean purchasePack(String playerId, int cost,
                                      List<CardGameRules.Card> cards)
            throws JSONException {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            int coins;
            int pity;
            try (Cursor cursor = db.rawQuery(
                    "SELECT coins,pity FROM profiles WHERE player_id=?",
                    new String[]{playerId})) {
                if (!cursor.moveToFirst()) return false;
                coins = cursor.getInt(0);
                pity = cursor.getInt(1);
            }
            if (coins < cost || cards.isEmpty()) return false;
            int nextPity = pity;
            for (CardGameRules.Card card : cards) {
                if (rarityRank(card.rarity) >= rarityRank("epica")) nextPity = 0;
                else nextPity++;
                addCard(db, playerId, card, 1);
            }
            db.execSQL("UPDATE profiles SET coins=coins-?,pity=? WHERE player_id=?",
                    new Object[]{cost, nextPity, playerId});
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    synchronized void awardMatch(String playerId, int coins, int xp, boolean won) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("UPDATE profiles SET coins=coins+?,xp=xp+?,matches=matches+1,"
                        + "wins=wins+? WHERE player_id=?",
                new Object[]{coins, xp, won ? 1 : 0, playerId});
    }

    synchronized boolean craft(String playerId, CardGameRules.Card card, int amount)
            throws JSONException {
        if (amount < 1 || amount > 10) return false;
        int cost = craftCost(card.rarity) * amount;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            try (Cursor cursor = db.rawQuery(
                    "SELECT dust FROM profiles WHERE player_id=?", new String[]{playerId})) {
                if (!cursor.moveToFirst() || cursor.getInt(0) < cost) return false;
            }
            db.execSQL("UPDATE profiles SET dust=dust-? WHERE player_id=?",
                    new Object[]{cost, playerId});
            addCard(db, playerId, card, amount);
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    synchronized boolean setFavorite(String playerId, String cardId, boolean favorite) {
        ContentValues values = new ContentValues();
        values.put("favorite", favorite ? 1 : 0);
        return getWritableDatabase().update("inventory", values,
                "player_id=? AND card_id=?", new String[]{playerId, cardId}) > 0;
    }

    synchronized void saveDeck(String playerId, String deckId, String name,
                               JSONArray cardIds, String cover, int maxDuplicates,
                               Map<String, CardGameRules.Card> catalog)
            throws JSONException {
        if (!deckId.matches("[A-Za-z0-9_-]{1,48}") || name.trim().isEmpty()
                || name.length() > 32 || cardIds.length() < 10 || cardIds.length() > 40
                || !isDeckSize(cardIds.length())) {
            throw new IllegalArgumentException("Invalid deck name, ID, or size.");
        }
        Map<String, Integer> requested = new HashMap<>();
        int premiumCopies = 0;
        int mythicCopies = 0;
        for (int i = 0; i < cardIds.length(); i++) {
            String id = cardIds.getString(i);
            CardGameRules.Card card = catalog.get(id);
            if (card == null) throw new IllegalArgumentException("Deck contains an unknown card.");
            int quantity = requested.containsKey(id) ? requested.get(id) + 1 : 1;
            if (quantity > maxDuplicates) {
                throw new IllegalArgumentException("Too many copies of " + id);
            }
            requested.put(id, quantity);
            if (rarityRank(card.rarity) >= rarityRank("legendaria")) premiumCopies++;
            if ("mitica".equals(card.rarity)) mythicCopies++;
        }
        if (premiumCopies > cardIds.length() / 3
                || mythicCopies > Math.max(1, cardIds.length() / 10)) {
            throw new IllegalArgumentException(
                    "Mazo desequilibrado: máximo 1/3 de cartas legendarias o míticas y 1/10 míticas.");
        }
        Map<String, InventoryItem> owned = inventory(playerId);
        for (Map.Entry<String, Integer> entry : requested.entrySet()) {
            InventoryItem item = owned.get(entry.getKey());
            if (item == null || item.quantity < entry.getValue()) {
                throw new IllegalArgumentException("Deck contains a card not owned.");
            }
        }
        ContentValues values = new ContentValues();
        values.put("player_id", playerId);
        values.put("deck_id", deckId);
        values.put("name", name.trim());
        values.put("cards_json", cardIds.toString());
        values.put("cover", cover == null ? "" : cover);
        values.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("decks", null, values,
                SQLiteDatabase.CONFLICT_REPLACE);
    }

    synchronized JSONArray decks(String playerId) throws JSONException {
        JSONArray result = new JSONArray();
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT deck_id,name,cards_json,cover,updated_at FROM decks "
                        + "WHERE player_id=? ORDER BY updated_at DESC",
                new String[]{playerId})) {
            while (cursor.moveToNext()) {
                result.put(new JSONObject().put("id", cursor.getString(0))
                        .put("name", cursor.getString(1))
                        .put("cards", new JSONArray(cursor.getString(2)))
                        .put("cover", cursor.getString(3))
                        .put("updatedAt", cursor.getLong(4)));
            }
        }
        return result;
    }

    synchronized JSONArray deckCards(String playerId, String deckId) throws JSONException {
        try (Cursor cursor = getReadableDatabase().rawQuery(
                "SELECT cards_json FROM decks WHERE player_id=? AND deck_id=?",
                new String[]{playerId, deckId})) {
            return cursor.moveToFirst() ? new JSONArray(cursor.getString(0)) : new JSONArray();
        }
    }

    synchronized boolean deleteDeck(String playerId, String deckId) {
        return getWritableDatabase().delete("decks", "player_id=? AND deck_id=?",
                new String[]{playerId, deckId}) > 0;
    }

    synchronized JSONObject exportProfile(String playerId) throws JSONException {
        JSONObject result = profile(playerId, 0);
        JSONArray owned = new JSONArray();
        Map<String, InventoryItem> inventory = inventory(playerId);
        for (Map.Entry<String, InventoryItem> entry : inventory.entrySet()) {
            InventoryItem item = entry.getValue();
            owned.put(new JSONObject().put("id", entry.getKey())
                    .put("quantity", item.quantity).put("favorite", item.favorite)
                    .put("variant", item.variant).put("obtainedAt", item.obtainedAt));
        }
        result.put("inventory", owned);
        result.put("decks", decks(playerId));
        result.put("format", "duelora-profile-v1");
        return result;
    }

    synchronized void importProfile(String playerId, JSONObject backup,
                                    Map<String, CardGameRules.Card> catalog)
            throws JSONException {
        if (!"duelora-profile-v1".equals(backup.optString("format", ""))) {
            throw new IllegalArgumentException("Unsupported profile backup.");
        }
        JSONArray inventory = backup.optJSONArray("inventory");
        if (inventory == null || inventory.length() > 10000) {
            throw new IllegalArgumentException("Invalid backup inventory.");
        }
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("inventory", "player_id=?", new String[]{playerId});
            db.delete("decks", "player_id=?", new String[]{playerId});
            for (int i = 0; i < inventory.length(); i++) {
                JSONObject entry = inventory.getJSONObject(i);
                CardGameRules.Card card = catalog.get(entry.getString("id"));
                int quantity = entry.optInt("quantity", 0);
                if (card == null || quantity < 1 || quantity > 99) {
                    throw new IllegalArgumentException("Invalid card or quantity in backup.");
                }
                ContentValues values = new ContentValues();
                values.put("player_id", playerId);
                values.put("card_id", card.id);
                values.put("quantity", quantity);
                values.put("favorite", entry.optBoolean("favorite") ? 1 : 0);
                String variant = entry.optString("variant", "normal");
                if (!isVariant(variant)) {
                    throw new IllegalArgumentException("Invalid card variant in backup.");
                }
                values.put("variant", variant);
                values.put("obtained_at", entry.optLong("obtainedAt", System.currentTimeMillis()));
                db.insertOrThrow("inventory", null, values);
            }
            JSONArray deckRows = backup.optJSONArray("decks");
            if (deckRows != null) {
                for (int i = 0; i < Math.min(deckRows.length(), 100); i++) {
                    JSONObject deck = deckRows.getJSONObject(i);
                    JSONArray cards = deck.getJSONArray("cards");
                    saveDeck(playerId, deck.getString("id"), deck.getString("name"),
                            cards, deck.optString("cover", ""), 4, catalog);
                }
            }
            db.execSQL("UPDATE profiles SET coins=?,dust=?,xp=?,matches=?,wins=?,pity=?,daily_claim=? "
                            + "WHERE player_id=?",
                    new Object[]{clamp(backup.optInt("coins"), 0, 10000000),
                            clamp(backup.optInt("dust"), 0, 10000000),
                            clamp(backup.optInt("xp"), 0, 10000000),
                            clamp(backup.optInt("matches"), 0, 10000000),
                            clamp(backup.optInt("wins"), 0, backup.optInt("matches")),
                            clamp(backup.optInt("pity"), 0, 9),
                            backup.optString("dailyClaim", ""), playerId});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void addCard(SQLiteDatabase db, String playerId,
                         CardGameRules.Card card, int amount) {
        try (Cursor cursor = db.rawQuery(
                "SELECT quantity,variant FROM inventory WHERE player_id=? AND card_id=?",
                new String[]{playerId, card.id})) {
            if (cursor.moveToFirst()) {
                int quantity = cursor.getInt(0) + amount;
                    String currentVariant = cursor.getString(1);
                    String newVariant = rollVariant();
                    if (variantRank(newVariant) > variantRank(currentVariant)) {
                        db.execSQL("UPDATE inventory SET quantity=?,variant=? "
                                        + "WHERE player_id=? AND card_id=?",
                                new Object[]{quantity, newVariant, playerId, card.id});
                    } else {
                        db.execSQL("UPDATE inventory SET quantity=? WHERE player_id=? AND card_id=?",
                                new Object[]{quantity, playerId, card.id});
                    }
                db.execSQL("UPDATE profiles SET dust=dust+? WHERE player_id=?",
                        new Object[]{duplicateDust(card.rarity) * amount, playerId});
                return;
            }
        }
        {
            ContentValues values = new ContentValues();
            values.put("player_id", playerId);
            values.put("card_id", card.id);
            values.put("quantity", amount);
            values.put("favorite", 0);
            values.put("variant", rollVariant());
            values.put("obtained_at", System.currentTimeMillis());
            db.insertOrThrow("inventory", null, values);
            if (amount > 1) {
                db.execSQL("UPDATE profiles SET dust=dust+? WHERE player_id=?",
                        new Object[]{duplicateDust(card.rarity) * (amount - 1), playerId});
                db.execSQL("UPDATE inventory SET quantity=? WHERE player_id=? AND card_id=?",
                        new Object[]{amount, playerId, card.id});
            }
        }
    }

    static int duplicateDust(String rarity) {
        switch (rarity) {
            case "poco_comun": return 5;
            case "rara": return 15;
            case "epica": return 40;
            case "legendaria": return 100;
            case "mitica": return 250;
            default: return 2;
        }
    }

    static int craftCost(String rarity) {
        switch (rarity) {
            case "poco_comun": return 20;
            case "rara": return 60;
            case "epica": return 160;
            case "legendaria": return 400;
            case "mitica": return 1000;
            default: return 8;
        }
    }

    static int rarityRank(String rarity) {
        switch (rarity) {
            case "poco_comun": return 1;
            case "rara": return 2;
            case "epica": return 3;
            case "legendaria": return 4;
            case "mitica": return 5;
            default: return 0;
        }
    }

    private String rollVariant() {
        int roll = variantRandom.nextInt(10000);
        if (roll < 10) return "especial";
        if (roll < 110) return "holografica";
        if (roll < 810) return "brillante";
        return "normal";
    }

    private static boolean isVariant(String variant) {
        return "normal".equals(variant) || "brillante".equals(variant)
                || "holografica".equals(variant) || "especial".equals(variant);
    }

    private static int variantRank(String variant) {
        if ("especial".equals(variant)) return 3;
        if ("holografica".equals(variant)) return 2;
        if ("brillante".equals(variant)) return 1;
        return 0;
    }

    static boolean isDeckSize(int count) {
        return count == 10 || count == 20 || count == 30 || count == 40;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static final class InventoryItem {
        final int quantity;
        final boolean favorite;
        final String variant;
        final long obtainedAt;

        InventoryItem(int quantity, boolean favorite, String variant, long obtainedAt) {
            this.quantity = quantity;
            this.favorite = favorite;
            this.variant = variant;
            this.obtainedAt = obtainedAt;
        }
    }
}
