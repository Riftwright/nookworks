package dev.nookworks.dev.bot;

import java.util.List;
import java.util.Set;

/**
 * DEVELOPMENT ONLY: NookAI's food judgement, as the user set it after solo trial 1 (2026-12-09: 「食べ物に関しては、自分で
 * キノコシチュー作ったり、生肉は焼いたり、危険じゃない場面では食事後回しにしたり、足りなかったら、チェストから食べられそうなものを
 * 探したり、貴重ではないものから優先的に食べるとか、時間かかりそうだったり危険が多そうな作業の前にはあらかじめ用意しておくとか、
 * そういう基本的な判断くらいはしてほしい」). Pure judgements, tested without a game (BotFoodTests); the client's bot asks them.
 */
public final class FoodRules {
    private FoodRules() {
    }

    /** What a food is worth keeping: the cheap is eaten first, the precious kept for when it is hurt or works long, the kept
     *  (golden apples) only for healing ({@code Inv.healingFood}). */
    public enum Worth { CHEAP, PLAIN, PRECIOUS, KEPT }

    /** Common food made easily: eaten first. */
    private static final Set<String> CHEAP = Set.of("minecraft:bread", "minecraft:apple", "minecraft:carrot", "minecraft:baked_potato",
            "minecraft:dried_kelp", "minecraft:cookie", "minecraft:sweet_berries", "minecraft:glow_berries", "minecraft:melon_slice",
            "minecraft:beetroot", "minecraft:mushroom_stew", "minecraft:beetroot_soup", "minecraft:cooked_cod", "minecraft:cooked_salmon");
    /** Cooked meat: plain, and cheap when there is plenty of it. */
    private static final Set<String> MEAT = Set.of("minecraft:cooked_beef", "minecraft:cooked_porkchop", "minecraft:cooked_mutton",
            "minecraft:cooked_chicken", "minecraft:cooked_rabbit");
    /** Food worth keeping for hurt or long work. */
    private static final Set<String> PRECIOUS = Set.of("minecraft:golden_carrot", "minecraft:cake", "minecraft:rabbit_stew",
            "minecraft:honey_bottle", "minecraft:pumpkin_pie", "minecraft:suspicious_stew");
    private static final Set<String> KEPT = Set.of("minecraft:golden_apple", "minecraft:enchanted_golden_apple");
    /** Cooked meat of one kind counted as plenty (then cheap). */
    public static final int PLENTY = 16;

    /** What a food is worth by its id: the dishes of Nookworks (and its add-ons) the user cooked are precious. */
    public static Worth worth(String id, int ofThisKind) {
        if (KEPT.contains(id)) {
            return Worth.KEPT;
        }
        if (PRECIOUS.contains(id) || id.startsWith("nookworks:") || id.startsWith("nookdrink:") || id.startsWith("nook_")) {
            return Worth.PRECIOUS;
        }
        if (CHEAP.contains(id)) {
            return Worth.CHEAP;
        }
        if (MEAT.contains(id)) {
            return ofThisKind >= PLENTY ? Worth.CHEAP : Worth.PLAIN;
        }
        return Worth.PLAIN;
    }

    /** A food in the bag: its slot, id, what it fills, how many of it, raw (a meal is made of it first: meat to cook,
     *  mushrooms for stew), harmful (only starving). */
    public record Option(int slot, String id, int nutrition, int count, boolean raw, boolean harmful) {
    }

    /**
     * The slot to eat from, or -1: the cheapest worth first - the precious counted as plain when hurt or before long work
     * ({@code spend}) - then the least waste for the food missing ({@code need}). Raw food is made into a meal, not eaten:
     * eaten as it is only starving, with nothing else, and when no meal can be made of it ({@code makeable}: a furnace and
     * fuel for the meat, a bowl for the mushrooms) - in round F's first food scene it ate its two raw beef and the
     * mushrooms for its stew while the furnace was being made. Harmful food only starving; golden apples never here.
     */
    public static int pick(List<Option> options, int need, boolean spend, boolean starving, boolean makeable) {
        int best = pickFrom(options, need, spend, starving, false);
        return best >= 0 || !starving || makeable ? best : pickFrom(options, need, spend, true, true);
    }

    /** Whether a food is a stew's part (a mushroom: edible as it is in 26.3, kept for stew). */
    public static boolean stewPart(String id) {
        return id.equals("minecraft:brown_mushroom") || id.equals("minecraft:red_mushroom");
    }

    private static int pickFrom(List<Option> options, int need, boolean spend, boolean starving, boolean rawToo) {
        int best = -1;
        double bestScore = -Double.MAX_VALUE;
        for (Option o : options) {
            if (o.nutrition() <= 0 || o.harmful() && !starving || o.raw() && !rawToo) {
                continue;
            }
            Worth w = worth(o.id(), o.count());
            if (w == Worth.KEPT) {
                continue;
            }
            int rank = switch (w) {
                case CHEAP -> 0;
                case PLAIN -> 1;
                default -> spend ? 1 : 2;
            };
            // worth first (a whole rank outweighs any waste), then as close to what is missing as possible
            double score = -100.0 * rank + Math.min(o.nutrition(), need) - Math.max(0, o.nutrition() - need) * 0.3;
            if (score > bestScore) {
                bestScore = score;
                best = o.slot();
            }
        }
        return best;
    }

    /** Health at or under which it counts as hurt: healing wants a food bar of 18. */
    public static final float HURT = 16.0F;

    /**
     * Whether to eat now (food of 20). At once when the need is real: food 6 or less (no more sprinting), or hurt with
     * food under 18 (healing needs 18) - whatever is about but the nearest threat. A top-up (food 15 or less) waits for a
     * pause when it is safe ({@code pause}: a job or a leg of it done, or nothing to do), so no job is broken for it; never
     * with a hostile mob within 16. Before something long or dangerous the food is made ready and eaten to a full bar
     * first ({@link #mealsFor}). Never in a fight, nor chased ({@link #chased}) unless at the edge of starving.
     */
    public static boolean wantsToEat(int food, float health, boolean hostileWithin16, boolean chased, boolean threat, boolean pause) {
        if (threat) {
            return false;
        }
        if (food <= STARVING) {
            return true;
        }
        if (food <= 6 || health <= HURT && food < 18) {
            return !chased;
        }
        return pause && !hostileWithin16 && food <= 15;
    }

    /** How far (blocks) it runs from what chases it before it looks again: past the 16 a mob follows from. */
    public static final double RUN_CLEAR = 24.0;
    /** How near a creeper comes before it runs clear of it again to eat: its run goes on to {@link #RUN_CLEAR}, and a
     *  creeper hanging about 13-16 off is waited out, not run from every two seconds - nine runs in 18 s, five of them
     *  under 5 m, when a run ended at 16 and the next began under 16 (trial 4, scene 5c). Nearer, in sight, it runs at
     *  once anyway (BotRules.creeperFlees). */
    public static final double CREEPER_RUN_AGAIN = 12.0;

    public static boolean creeperRunToEat(double distance) {
        return distance < CREEPER_RUN_AGAIN;
    }

    /** Food at or under which it eats whatever is about, but a mob at it: the edge of starving. */
    public static final int STARVING = 3;
    /** How long (ticks) a hostile within 16 is out of its sight before it is clear of it. */
    public static final long CLEAR_AFTER = 60;

    /**
     * Whether it is chased, for a meal "at once" ({@link #wantsToEat}): a hostile within 16 - any one, not only the
     * nearest ({@link BotRules#nearestInSight}) - was in its sight in the last three seconds ({@code sinceSeen}); clear once none has been for three seconds - gone past 16, or out of sight - so a
     * mob at the edge of 16 does not start and stop a meal. Being chased is a fight: in solo trial 2 (2026-12-10) a creeper
     * followed it, hurt, and it began a meal each time a flight ended (the creeper at 10, past the 7 of a threat) and ran
     * again 3-4 ticks later, six times in 25 s - lifting food, turning to run, lifting food again. It runs until clear,
     * then eats.
     */
    public static boolean chased(long sinceSeen) {
        return sinceSeen <= CLEAR_AFTER;
    }

    /** Whether to run clear of what chases it, to eat after: a meal wanted at once ({@link #wantsToEat} but for the
     *  chase), not yet starving, and no mob at it (that is a fight or a flight of its own). A meal begun is not broken
     *  for it. */
    public static boolean runClear(int food, float health, boolean chased, boolean threat) {
        return chased && !threat && food > STARVING && wantsToEat(food, health, true, false, false, false);
    }

    /** Meals (a food of 4 or more) to carry into a long dig. */
    public static final int LONG_DIG = 6;

    /**
     * Meals it wants in the bag before a job, by the job: none for a short one. A hall ({@code excavate}), a stair down,
     * a tunnel, an exploration, a mine far off ({@code radius} over 48), or any job started near dusk away from home
     * ({@code dusk}). {@code size} is the job's length (a stair's depth, a tunnel's length; the hall's volume).
     */
    public static int mealsFor(String job, int size, int radius, boolean dusk) {
        int want = switch (job) {
            case "excavate" -> Math.min(12, 4 + size / 150);
            case "stairdown" -> Math.min(8, 3 + size / 16);
            case "tunnel" -> Math.min(8, 3 + size / 32);
            case "explore" -> 4;
            case "mine" -> radius > 48 ? 3 : 0;
            default -> 0;
        };
        if (dusk && (want > 0 || job.equals("mine") || job.equals("goto") || job.equals("follow"))) {
            want = Math.max(want, 3);
        }
        return want;
    }

    /** Whether to cook the raw food in the bag now: any when it has nothing else to do, at a pause when it is short. */
    public static boolean cookNow(boolean idle, boolean pause, int raw, int meals, int want) {
        return raw > 0 && (idle || pause && meals < want);
    }

    /**
     * Whether to take a food from a chest, short of meals: never the precious or the kept (left for the user), nor what
     * does harm; raw meat only when it can cook it (the user allowed their raw meat cooked and eaten, 2026-11-22), and no
     * more than it wants.
     */
    public static boolean take(Worth worth, boolean raw, boolean harmful, boolean canCook, int meals, int want) {
        if (meals >= want || harmful || worth == Worth.PRECIOUS || worth == Worth.KEPT) {
            return false;
        }
        return !raw || canCook;
    }

    /** How long (ticks) a way of getting food that came to nothing is left before it is tried again. */
    public static final long REST = 2400;

    /**
     * Whether the raw meat in the bag counts toward its meals and may be taken from a chest: it can cook ({@code canCook}:
     * fuel, and a furnace near, in the bag or the stone for one) and cooking has not come to nothing in the last two
     * minutes ({@code sinceCookFailed}). In solo trial 2 (2026-12-10) the furnace would not go down, but the chest two
     * blocks off still gave nothing: its 3 raw beef counted as the 3 meals wanted, and it went down a stair with none.
     */
    public static boolean cookable(boolean canCook, long sinceCookFailed) {
        return canCook && sinceCookFailed > REST;
    }

    /** Whether to pick up mushrooms it passes: few meals, and not enough for a stew or two already. */
    public static boolean pickMushrooms(int meals, int mushrooms) {
        return meals < 6 && mushrooms < 8;
    }
}
