package com.mage.isaacnative.core;

/**
 * Data-only definition for a selectable player character.
 * Animation files must provide the standard player animation names used by Game.
 */
public final class CharacterDefinition {
    public final String id;
    public final String name;
    public final String animationPath;
    public final String sheetPath;
    public final int maxHp;
    public final int bombs;
    public final int keys;
    public final int coins;
    public final float damage;
    public final float speed;
    public final float tearDelay;
    public final float tearSpeed;

    public CharacterDefinition(String id, String name, String animationPath, String sheetPath,
                               int maxHp, int bombs, int keys, int coins,
                               float damage, float speed, float tearDelay, float tearSpeed) {
        this.id = clean(id, "isaac");
        this.name = clean(name, "Isaac");
        this.animationPath = clean(animationPath, Game.DEFAULT_PLAYER_ANIMATION);
        this.sheetPath = clean(sheetPath, "");
        this.maxHp = clamp(maxHp, 2, 24);
        this.bombs = clamp(bombs, 0, 99);
        this.keys = clamp(keys, 0, 99);
        this.coins = clamp(coins, 0, 99);
        this.damage = clamp(damage, 0.5f, 20f);
        this.speed = clamp(speed, 0.5f, 8f);
        this.tearDelay = clamp(tearDelay, 2f, 60f);
        this.tearSpeed = clamp(tearSpeed, 1f, 15f);
    }

    public static CharacterDefinition isaac() {
        return new CharacterDefinition("isaac", "Isaac", Game.DEFAULT_PLAYER_ANIMATION,
                Game.PLAYER_SHEET, 6, 1, 1, 0, 3.5f, 2.8f, 10f, 6f);
    }

    private static String clean(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) return fallback;
        return value.trim();
    }
    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return min;
        return Math.max(min, Math.min(max, value));
    }
}
