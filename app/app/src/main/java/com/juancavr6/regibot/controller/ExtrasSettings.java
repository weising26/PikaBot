package com.juancavr6.regibot.controller;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.juancavr6.regibot.R;
import com.juancavr6.regibot.ml.TextFinder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Settings for the extra routines: gifts, gym berries, GO Plus reconnect, battles and bag cleanup.
 * Values are read straight from the default SharedPreferences each time, so changes in the
 * Parameters screen apply without restarting the bot.
 */
public class ExtrasSettings {

    /**
     * Screen spots the user marks once with the floating menu's target button. The defaults are
     * rough guesses for a phone in portrait; marking them on your own phone is recommended.
     */
    public enum Anchor {
        // Defaults measured on a 1280x2772 phone (Xiaomi, Pokémon GO 2026); mark them on other phones.
        TRAINER_AVATAR(R.string.anchor_trainer_avatar, 0.125f, 0.931f),
        FRIEND_FIRST(R.string.anchor_friend_first, 0.50f, 0.346f),
        FRIEND_GIFT(R.string.anchor_friend_gift, 0.148f, 0.689f),
        GIFT_FIRST(R.string.anchor_gift_first, 0.258f, 0.325f),
        GYM_BERRY_BUTTON(R.string.anchor_gym_berry_button, 0.125f, 0.902f),
        BERRY_FIRST(R.string.anchor_berry_first, 0.20f, 0.85f),
        BERRY_THROW(R.string.anchor_berry_throw, 0.483f, 0.836f),
        GO_PLUS_ICON(R.string.anchor_go_plus_icon, 0.914f, 0.128f),
        RESEARCH(R.string.anchor_research, 0.919f, 0.869f),
        BUDDY(R.string.anchor_buddy, 0.27f, 0.93f),
        BATTLE_TAP(R.string.anchor_battle_tap, 0.50f, 0.469f),
        CHARGED_1(R.string.anchor_charged_1, 0.308f, 0.886f),
        CHARGED_2(R.string.anchor_charged_2, 0.689f, 0.886f),
        PURIFIED_GEM(R.string.anchor_purified_gem, 0.164f, 0.75f),
        MAX_ORB(R.string.anchor_max_orb, 0.164f, 0.75f),
        MAX_MOVE_ATTACK(R.string.anchor_max_move_attack, 0.50f, 0.808f),
        SWAP_BUTTON(R.string.anchor_swap_button, 0.898f, 0.922f),
        MAX_SLOT_1(R.string.anchor_max_slot_1, 0.222f, 0.729f),
        MAX_SLOT_2(R.string.anchor_max_slot_2, 0.50f, 0.729f),
        MAX_SLOT_3(R.string.anchor_max_slot_3, 0.777f, 0.729f),
        CHARGED_SLOT_1(R.string.anchor_charged_slot_1, 0.914f, 0.447f),
        CHARGED_SLOT_2(R.string.anchor_charged_slot_2, 0.914f, 0.534f),
        CHARGED_SLOT_3(R.string.anchor_charged_slot_3, 0.914f, 0.620f),
        MAIN_MENU(R.string.anchor_main_menu, 0.50f, 0.934f),
        ITEMS_BUTTON(R.string.anchor_items_button, 0.777f, 0.833f),
        DISCARD_PLUS(R.string.anchor_discard_plus, 0.733f, 0.457f),
        DISCARD_MINUS(R.string.anchor_discard_minus, 0.266f, 0.457f);

        public final int label;
        public final float defaultX, defaultY;

        Anchor(int label, float defaultX, float defaultY) {
            this.label = label;
            this.defaultX = defaultX;
            this.defaultY = defaultY;
        }
    }

    /** A marked spot: fractional position and the colour seen there when it was marked. */
    public static class Spot {
        public final float x, y;
        public final boolean marked;
        public final boolean hasColor;
        public final int color;

        Spot(float x, float y, boolean marked, boolean hasColor, int color) {
            this.x = x;
            this.y = y;
            this.marked = marked;
            this.hasColor = hasColor;
            this.color = color;
        }
    }

    /** Allowed range and unit of each numeric setting, used by the Parameters screen. */
    public static final Map<String, int[]> RANGES = new HashMap<>();
    public static final Map<String, String> UNITS = new HashMap<>();

    public static final String GIFTS_ENABLED = "extra_gifts_enabled";
    public static final String GIFTS_OPEN = "extra_gifts_open";
    public static final String GIFTS_SEND = "extra_gifts_send";
    public static final String GIFTS_INTERVAL = "extra_gifts_interval";
    public static final String GIFTS_MAX_FRIENDS = "extra_gifts_max_friends";
    public static final String GIFTS_OPEN_LIMIT = "extra_gifts_open_limit";

    public static final String GYM_ENABLED = "extra_gym_enabled";
    public static final String GYM_INTERVAL = "extra_gym_interval";
    public static final String GYM_BERRIES = "extra_gym_berries";
    public static final String GYM_DEFENDERS = "extra_gym_defenders";

    public static final String GOPLUS_ENABLED = "extra_goplus_enabled";
    public static final String BUDDY_ENABLED = "extra_buddy_enabled";
    public static final String BUDDY_INTERVAL = "extra_buddy_interval";
    public static final String BUDDY_TREATS = "extra_buddy_treats";
    public static final String BUDDY_BERRY = "extra_buddy_berry";
    public static final String ROUTE_NAME = "extra_route_name";
    public static final String EXCELLENT = "extra_excellent_throw";
    public static final String TRADE_COUNT = "extra_trade_count";
    public static final String BAR_SIZE = "extra_bar_size";
    public static final String GOPLUS_INTERVAL = "extra_goplus_interval";

    public static final String BATTLE_ATTACKER_SLOT = "extra_battle_attacker_slot";
    public static final String BATTLE_DEFENDER_SLOT = "extra_battle_defender_slot";
    public static final String BATTLE_ATTACKER_NAME = "extra_battle_attacker_name";
    public static final String BATTLE_DEFENDER_NAME = "extra_battle_defender_name";
    public static final String BATTLE_GEM = "extra_battle_gem";
    public static final String BATTLE_MAX_MINUTES = "extra_battle_max_minutes";
    public static final String BATTLE_MAX_PHASE_SECONDS = "extra_battle_max_phase_seconds";
    public static final String BATTLE_DODGE = "extra_battle_dodge";
    public static final String ROCKET_SHIELD = "extra_rocket_shield";
    public static final String ROCKET_BALLOONS = "extra_rocket_balloons";
    public static final String GYM_BERRY = "extra_gym_berry_list";
    public static final String GIFT_SEARCH = "extra_gift_search";
    public static final String GIFT_OPEN_SEARCH = "extra_gift_open_search";

    public static final String BAG_ENABLED = "extra_bag_enabled";
    public static final String BAG_INTERVAL = "extra_bag_interval";
    public static final String BAG_RULES = "extra_bag_rules";

    public static final String TEXT_FRIENDS = "extra_text_friends";
    public static final String TEXT_OPEN = "extra_text_open";
    public static final String TEXT_SEND_GIFT = "extra_text_send_gift";
    public static final String TEXT_SEND = "extra_text_send";
    public static final String TEXT_OPEN_STOP = "extra_text_open_stop";
    public static final String TEXT_NO_GIFTS = "extra_text_no_gifts";
    public static final String TEXT_DISMISS = "extra_text_dismiss";
    public static final String TEXT_CLAIM_ALL = "extra_text_claim_all";
    public static final String TEXT_CLAIM_REWARD = "extra_text_claim_reward";
    public static final String TEXT_DAILY_ACTIVITIES = "extra_text_daily_activities";
    public static final String RESEARCH_KEEP = "extra_research_keep";
    public static final String TEXT_START_ENCOUNTER = "extra_text_start_encounter";
    public static final String TEXT_BATTLE = "extra_text_battle";
    public static final String TEXT_CONNECT = "extra_text_connect";
    public static final String TEXT_REJOIN = "extra_text_rejoin";
    public static final String TEXT_BATTLE_END = "extra_text_battle_end";
    public static final String TEXT_ITEMS = "extra_text_items";
    public static final String TEXT_DISCARD_CONFIRM = "extra_text_discard_confirm";
    public static final String TEXT_DISCARD_CANCEL = "extra_text_discard_cancel";
    public static final String TEXT_DISCARD_TITLE = "extra_text_discard_title";
    public static final String TEXT_PASSENGER = "extra_text_passenger";
    public static final String TEXT_EXIT_GAME = "extra_text_exit_game";
    public static final String TEXT_CANCEL = "extra_text_cancel";
    public static final String TEXT_POPUP_BUTTONS = "extra_text_popup_buttons";
    public static final String TEXT_MAX_PHASE = "extra_text_max_phase";
    public static final String TEXT_METER = "extra_text_meter";
    public static final String TEXT_METER_CHARGED = "extra_text_meter_charged";
    public static final String TEXT_DODGE = "extra_text_dodge";
    public static final String TEXT_LUCKY_EGG = "extra_text_lucky_egg";
    public static final String TEXT_LOBBY = "extra_text_lobby";
    public static final String TEXT_SEARCH = "extra_text_search";
    public static final String TEXT_TODAY = "extra_text_today";
    public static final String TEXT_RESEARCH_TAB = "extra_text_research_tab";
    public static final String TEXT_GYMS = "extra_text_gyms";
    public static final String TEXT_CONNECTING = "extra_text_connecting";

    public static final String DEFAULT_BAG_RULES =
            "Potion=0, Super Potion=0, Hyper Potion=0";

    private static final String STATE_OPEN_DAY = "extra_state_open_day";
    private static final String STATE_OPEN_COUNT = "extra_state_open_count";

    static {
        range(GIFTS_INTERVAL, 5, 1440, " min");
        range(GIFTS_MAX_FRIENDS, 1, 400, "");
        range(GIFTS_OPEN_LIMIT, 1, 100, "");
        range(GYM_INTERVAL, 30, 1440, " min");
        range(GYM_BERRIES, 1, 10, "");
        range(BUDDY_INTERVAL, 30, 1440, " min");
        range(BUDDY_TREATS, 0, 10, "");
        range(RESEARCH_KEEP, 0, 3, "");
        range(GYM_DEFENDERS, 1, 10, "");
        range(GOPLUS_INTERVAL, 5, 600, " s");
        range(TRADE_COUNT, 1, 100, "");
        range(BAR_SIZE, 50, 150, " %");
        range(BATTLE_ATTACKER_SLOT, 1, 3, "");
        range(BATTLE_DEFENDER_SLOT, 1, 3, "");
        range(BATTLE_MAX_MINUTES, 1, 15, " min");
        range(BATTLE_MAX_PHASE_SECONDS, 5, 60, " s");
        range(BAG_INTERVAL, 10, 1440, " min");
    }

    private static void range(String key, int min, int max, String unit) {
        RANGES.put(key, new int[]{min, max});
        UNITS.put(key, unit);
    }

    private final SharedPreferences prefs;

    private final Context appContext;

    public ExtrasSettings(Context context) {
        appContext = context.getApplicationContext();
        prefs = PreferenceManager.getDefaultSharedPreferences(appContext);
    }

    /** The full screen size in pixels (portrait), or null if unknown. */
    private int[] screenSize() {
        try {
            android.view.WindowManager wm = (android.view.WindowManager) appContext.getSystemService(Context.WINDOW_SERVICE);
            android.graphics.Rect b = wm.getMaximumWindowMetrics().getBounds();
            int w = Math.min(b.width(), b.height()), h = Math.max(b.width(), b.height());
            return w > 0 ? new int[]{w, h} : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The defaults were measured on a 1280x2772 phone. Pokémon GO sizes its buttons by the
     * screen width and pins them to the top, bottom or middle, so on a screen of another shape
     * (e.g. a tablet) a default keeps its distance from that edge, scaled by the width.
     * Screens close to the phone's shape keep the default as it is.
     */
    private float adaptY(float y) {
        int[] sz = screenSize();
        return sz == null ? y : com.juancavr6.regibot.utils.ScreenShape.adaptY(y, sz[0], sz[1]);
    }

    // ---- switches and numbers ----

    public boolean giftsEnabled() { return prefs.getBoolean(GIFTS_ENABLED, false); }
    public boolean giftsOpen() { return prefs.getBoolean(GIFTS_OPEN, true); }
    public boolean giftsSend() { return prefs.getBoolean(GIFTS_SEND, true); }
    public long giftsIntervalMs() { return getInt(GIFTS_INTERVAL, 60) * 60_000L; }
    public int giftsMaxFriends() { return getInt(GIFTS_MAX_FRIENDS, 40); }
    public int giftsOpenLimit() { return getInt(GIFTS_OPEN_LIMIT, 20); }

    public boolean buddyEnabled() { return prefs.getBoolean(BUDDY_ENABLED, false); }
    public long buddyIntervalMs() { return getInt(BUDDY_INTERVAL, 120) * 60_000L; }
    public int buddyTreats() { return getInt(BUDDY_TREATS, 3); }
    public int barSize() { return getInt(BAR_SIZE, 80); }
    public int tradeCount() { return getInt(TRADE_COUNT, 100); }
    public boolean excellentThrows() { return prefs.getBoolean(EXCELLENT, true); }
    public String routeName() { return prefs.getString(ROUTE_NAME, "HappyNortonWorkout").trim(); }
    public String buddyBerry() { return prefs.getString(BUDDY_BERRY, "Nanab Berry").trim(); }
    public boolean gymEnabled() { return prefs.getBoolean(GYM_ENABLED, false); }
    public long gymIntervalMs() { return getInt(GYM_INTERVAL, 30) * 60_000L; }
    /** Saved CLAIM REWARD slots at the top of Research › TODAY that Today's research leaves alone. */
    public int researchKeep() { return getInt(RESEARCH_KEEP, 1); }

    public int gymBerries() { return getInt(GYM_BERRIES, 10); }
    public int gymDefenders() { return getInt(GYM_DEFENDERS, 10); }

    public boolean goPlusEnabled() { return prefs.getBoolean(GOPLUS_ENABLED, false); }
    public long goPlusIntervalMs() { return getInt(GOPLUS_INTERVAL, 20) * 1000L; }

    public int attackerSlot() { return getInt(BATTLE_ATTACKER_SLOT, 3); }
    public int defenderSlot() { return getInt(BATTLE_DEFENDER_SLOT, 1); }
    public String attackerName() { return prefs.getString(BATTLE_ATTACKER_NAME, "").trim(); }
    public String defenderName() { return prefs.getString(BATTLE_DEFENDER_NAME, "").trim(); }
    public boolean battleGem() { return prefs.getBoolean(BATTLE_GEM, true); }
    public long battleMaxMs() { return getInt(BATTLE_MAX_MINUTES, 8) * 60_000L; }
    public long maxPhaseMs() { return getInt(BATTLE_MAX_PHASE_SECONDS, 20) * 1000L; }
    public boolean battleDodge() { return prefs.getBoolean(BATTLE_DODGE, true); }
    /** Rocket battles: use a Protect Shield when the game offers one (the user does). */
    public boolean rocketShield() { return prefs.getBoolean(ROCKET_SHIELD, true); }
    public boolean rocketBalloons() { return prefs.getBoolean(ROCKET_BALLOONS, true); }
    /** Berry to feed gym defenders, as named in the game's berry list. */
    public String gymBerry() { return prefs.getString(GYM_BERRY, DEFAULT_GYM_BERRIES).trim(); }

    public static final String DEFAULT_GYM_BERRIES = "Razz Berry, Pinap Berry, Nanab Berry";

    /** Gym berries in order of use; Golden Razz and Silver Pinap are dropped, never fed in gyms. */
    public java.util.List<String> gymBerryList() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String b : gymBerry().split(",")) {
            String t = b.trim();
            String up = t.toUpperCase(java.util.Locale.ROOT);
            if (t.isEmpty() || up.contains("GOLDEN") || up.contains("SILVER")) continue;
            out.add(t);
        }
        return out;
    }
    /** Text typed into the friend search to list only friends you can send a gift to. */
    public String giftSearch() { return prefs.getString(GIFT_SEARCH, "giftable").trim(); }
    /** Friend search for opening gifts (from the user's Automate flow). */
    public String giftOpenSearch() { return prefs.getString(GIFT_OPEN_SEARCH, "interactable&!pai&friendlevel0-2,friendlevel4").trim(); }

    public boolean bagEnabled() { return prefs.getBoolean(BAG_ENABLED, false); }
    public long bagIntervalMs() { return getInt(BAG_INTERVAL, 120) * 60_000L; }

    /** "Name=keep" pairs, e.g. "Potion=0, Great Ball=100". Items not listed are never touched. */
    public java.util.LinkedHashMap<String, Integer> bagRules() {
        java.util.LinkedHashMap<String, Integer> rules = new java.util.LinkedHashMap<>();
        for (String part : prefs.getString(BAG_RULES, DEFAULT_BAG_RULES).split("[,;\\n]")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            try {
                int keep = Integer.parseInt(part.substring(eq + 1).trim());
                String name = part.substring(0, eq).trim();
                if (!name.isEmpty() && keep >= 0) rules.put(name, keep);
            } catch (NumberFormatException ignored) {
                // skip a malformed pair
            }
        }
        return rules;
    }

    // ---- words to look for on screen (comma separated, so other game languages work) ----

    public List<String> words(String key) {
        String def;
        switch (key) {
            case TEXT_FRIENDS: def = "FRIENDS"; break;
            case TEXT_OPEN: def = "OPEN"; break;
            case TEXT_SEND_GIFT: def = "SEND GIFT,SEND A GIFT"; break;
            case TEXT_SEND: def = "SEND"; break;
            case TEXT_OPEN_STOP: def = "DAILY LIMIT REACHED,MORE GIFTS,BAG IS FULL,ITEM BAG IS FULL"; break;
            case TEXT_NO_GIFTS: def = "NO GIFTS,ANY GIFTS"; break;
            case TEXT_DISMISS: def = "OK,CLOSE,TAP TO CONTINUE,GO TO SUMMARY,GO TO BONUS CHALLENGE"; break;
            case TEXT_CLAIM_ALL: def = "CLAIM ALL"; break;
            case TEXT_CLAIM_REWARD: def = "CLAIM REWARD"; break;
            case TEXT_DAILY_ACTIVITIES: def = "DAILY ACTIVITIES"; break;
            case TEXT_START_ENCOUNTER: def = "START ENCOUNTER"; break;
            case TEXT_DISCARD_CANCEL: def = "NO,CANCEL"; break;
            case TEXT_DISCARD_TITLE: def = "DISCARD"; break;
            case TEXT_PASSENGER: def = "PASSENGER"; break;
            case TEXT_EXIT_GAME: def = "EXIT POKEMON GO"; break;
            case TEXT_CANCEL: def = "CANCEL"; break;
            case TEXT_POPUP_BUTTONS: def = "SKIP"; break;
            case TEXT_MAX_PHASE: def = "MAX MOVE LEFT,MAX MOVES LEFT"; break;
            case TEXT_METER: def = "ALMOST FULL"; break;
            case TEXT_METER_CHARGED: def = "METER CHARGED"; break;
            case TEXT_DODGE: def = "ATTACK INCOMING"; break;
            case TEXT_LUCKY_EGG: def = "USE A LUCKY EGG"; break;
            case TEXT_LOBBY: def = "READY,BATTLE PARTY,MEGA EVOLVE,IN LOBBY,PRIVATE GROUP,JOIN THE RAID BATTLE,SELECT YOUR POKEMON"; break;
            case TEXT_SEARCH: def = "SEARCH"; break;
            case TEXT_TODAY: def = "TODAY"; break;
            case TEXT_RESEARCH_TAB: def = "RESEARCH"; break;
            case TEXT_GYMS: def = "POKEMON IN GYMS"; break;
            case TEXT_CONNECTING: def = "CONNECTING"; break;
            case TEXT_BATTLE: def = "BATTLE,USE THIS PARTY"; break;
            case TEXT_CONNECT: def = "CONNECT,RECONNECT"; break;
            case TEXT_REJOIN: def = "REJOIN"; break;
            case TEXT_BATTLE_END: def = "REWARDS,FRIENDSHIP LEVEL INCREASED,USE A LUCKY EGG,TRAINER ACHIEVEMENTS,GO TO SUMMARY,GO TO BONUS CHALLENGE,OUT OF TIME,TIME IS UP"; break;
            case TEXT_ITEMS: def = "ITEMS"; break;
            case TEXT_DISCARD_CONFIRM: def = "YES"; break;
            default: def = "";
        }
        return TextFinder.keywords(prefs.getString(key, def));
    }

    // ---- gifts opened today ----

    public int openedToday() {
        // Builds before 0.2.9 also counted taps that opened nothing, and a full bag counted as
        // the day's limit: start from a clean count once.
        if (!prefs.getBoolean("state_gifts_count_v2", false)) {
            prefs.edit().putBoolean("state_gifts_count_v2", true).remove(STATE_OPEN_COUNT).apply();
        }
        return prefs.getInt(STATE_OPEN_DAY, -1) == today() ? prefs.getInt(STATE_OPEN_COUNT, 0) : 0;
    }

    public void addOpened() {
        prefs.edit().putInt(STATE_OPEN_DAY, today()).putInt(STATE_OPEN_COUNT, openedToday() + 1).apply();
    }

    /** Marks today's limit as reached, e.g. when the game says no more gifts can be opened. */
    public void setOpenLimitReached() {
        prefs.edit().putInt(STATE_OPEN_DAY, today()).putInt(STATE_OPEN_COUNT, giftsOpenLimit()).apply();
    }

    private static final String STATE_OPEN_PAUSE = "state_gifts_open_pause_until";

    /** Bag full: gifts can't be opened until there's room again, so opening waits an hour. */
    public void pauseOpening(long ms) {
        prefs.edit().putLong(STATE_OPEN_PAUSE, System.currentTimeMillis() + ms).apply();
    }

    /** Milliseconds until opening may be tried again after a full bag (0 if it may now). */
    public long openPausedFor() {
        return Math.max(0, prefs.getLong(STATE_OPEN_PAUSE, 0) - System.currentTimeMillis());
    }

    private static int today() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return c.get(java.util.Calendar.YEAR) * 1000 + c.get(java.util.Calendar.DAY_OF_YEAR);
    }

    // ---- marked spots ----

    public Spot spot(Anchor a) {
        String v = prefs.getString("extra_anchor_" + a.name(), null);
        if (v != null) {
            try {
                String[] p = v.split(",");
                float x = Float.parseFloat(p[0]), y = Float.parseFloat(p[1]);
                boolean hasColor = p.length > 2 && !p[2].isEmpty();
                int color = hasColor ? (int) Long.parseLong(p[2]) : 0;
                return new Spot(x, y, true, hasColor, color);
            } catch (RuntimeException ignored) {
                // fall through to the default
            }
        }
        return new Spot(a.defaultX, adaptY(a.defaultY), false, false, 0);
    }

    public void saveSpot(Anchor a, float x, float y, Integer color) {
        String v = x + "," + y + "," + (color == null ? "" : String.valueOf(color));
        prefs.edit().putString("extra_anchor_" + a.name(), v).apply();
    }

    public void clearSpot(Anchor a) {
        prefs.edit().remove("extra_anchor_" + a.name()).apply();
    }

    private int getInt(String key, int def) {
        try {
            int v = Integer.parseInt(prefs.getString(key, String.valueOf(def)));
            int[] r = RANGES.get(key);
            if (r != null) v = Math.max(r[0], Math.min(r[1], v));
            return v;
        } catch (RuntimeException e) {
            return def;
        }
    }
}
