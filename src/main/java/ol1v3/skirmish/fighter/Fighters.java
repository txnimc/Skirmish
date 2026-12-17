package ol1v3.skirmish.fighter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.data.DataSet;
import ol1v3.skirmish.data.Matcher;
import ol1v3.skirmish.mixin.MobAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.SpearUseGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Fighter mobs: which mobs spawn as which {@link FighterClass}, their gear, and swapping their melee AI for
 * {@link FighterGoal}. The class is saved with the mob (a data attachment), so a veteran stays a veteran.
 */
public final class Fighters {
    public static final DataSet<FighterClass, EntityType<?>> CLASSES = new DataSet<>("fighter classes", FighterClass.CODEC, FighterClass::priority);
    public static final AttachmentType<FighterData> DATA = AttachmentRegistry.create(Skirmish.id("fighter"),
        builder -> builder.persistent(FighterData.CODEC));
    /** Set once a mob had its roll to become a fighter, so a mob that wasn't stays a plain one when reloaded. */
    public static final AttachmentType<Boolean> ROLLED = AttachmentRegistry.create(Skirmish.id("fighter_rolled"),
        builder -> builder.persistent(com.mojang.serialization.Codec.BOOL));
    private static final Identifier HEALTH = Skirmish.id("fighter_health");
    /** A summoned mob with this tag (and the class id after it) becomes that fighter: {@code skirmish.fighter=skirmish:zombie_veteran}. */
    public static final String TAG = "skirmish.fighter=";

    private Fighters() {
    }

    public static void init() {
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Mob mob) onLoad(mob);
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof Mob mob && data(mob) != null) {
                Squad.allyDown(mob, (CombatHolder.of(mob).severed & ol1v3.skirmish.body.Severing.HEAD) != 0);
            }
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> Squad.clear());
    }

    private static net.fabricmc.fabric.api.attachment.v1.AttachmentTarget target(Mob mob) {
        return (net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) mob;
    }

    public static boolean enabled() {
        return SkirmishConfig.common().enabled.get() && SkirmishConfig.common().fighters.get();
    }

    public static FighterData data(Mob mob) {
        return ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) mob).getAttached(DATA);
    }

    public static void setData(Mob mob, FighterData data) {
        target(mob).setAttached(DATA, data);
    }

    public static FighterClass classOf(Mob mob) {
        FighterData data = data(mob);
        return data == null ? null : CLASSES.get(data.id());
    }

    /** A mob was just spawned (naturally, by a spawner or an egg): it may become a fighter. */
    public static void onSpawn(Mob mob, DifficultyInstance difficulty) {
        if (!enabled() || mob.level().isClientSide() || data(mob) != null) return;
        if (mob.isPersistenceRequired() || mob.isNoAi() || mob.isBaby()) return; // named, tamed, AI-less or babies: left alone
        RandomSource random = mob.getRandom();
        if (random.nextFloat() >= SkirmishConfig.common().fighterChance.get()) return;
        float d = difficulty.getEffectiveDifficulty();
        List<FighterClass> candidates = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        float total = 0f;
        for (FighterClass c : CLASSES.all().values()) {
            if (c.minDifficulty() > d || !Matcher.entity(c.entities(), mob.getType())) continue;
            float w = c.weight() * tierWeight(c.tier(), d);
            if (w <= 0) continue;
            candidates.add(c);
            weights.add(w);
            total += w;
        }
        if (candidates.isEmpty()) return;
        float r = random.nextFloat() * total;
        for (int i = 0; i < candidates.size(); i++) {
            r -= weights.get(i);
            if (r <= 0) {
                assign(mob, candidates.get(i), Personality.roll(random), true);
                return;
            }
        }
    }

    /** How common each tier is at a regional difficulty (0 easy and new, about 6.75 hard and long settled). */
    private static float tierWeight(Tier tier, float d) {
        float k = SkirmishConfig.common().eliteFrequency.get().floatValue();
        return switch (tier) {
            case FODDER -> 1f;
            case TRAINED -> 0.5f + 0.15f * d;
            case VETERAN -> (0.08f + 0.12f * d) * k;
            case ELITE -> (0.01f + 0.05f * d) * k;
        };
    }

    /** Makes the mob a fighter of that class: saves it, gears it up when {@code equip}, and gives it the fighter's AI. */
    public static void assign(Mob mob, FighterClass c, Personality personality, boolean equip) {
        Identifier id = CLASSES.idOf(c);
        if (id == null) return;
        ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) mob).setAttached(DATA, new FighterData(id, personality, 0, 0));
        if (equip) equip(mob, c);
        AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
        float bonus = c.tier().health + c.skills().health() - 1f;
        if (health != null && bonus != 0f) {
            health.removeModifier(HEALTH);
            health.addPermanentModifier(new AttributeModifier(HEALTH, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            mob.setHealth(mob.getMaxHealth());
        }
        CombatState s = CombatHolder.of(mob);
        s.poise = c.tier().ordinal() >= Tier.VETERAN.ordinal() ? 1 : 0;
        install(mob);
    }

    private static void equip(Mob mob, FighterClass c) {
        RandomSource random = mob.getRandom();
        for (Map.Entry<String, List<String>> e : c.loadout().entrySet()) {
            EquipmentSlot slot = slot(e.getKey());
            if (slot == null || e.getValue().isEmpty()) continue;
            String pick = e.getValue().get(random.nextInt(e.getValue().size()));
            ItemStack stack = ItemStack.EMPTY;
            if (!pick.isEmpty()) {
                Identifier itemId = Identifier.tryParse(pick);
                Item item = itemId == null ? null : BuiltInRegistries.ITEM.getOptional(itemId).orElse(null);
                if (item == null) {
                    Skirmish.LOG.warn("Fighter class {} has an unknown item {}", CLASSES.idOf(c), pick);
                    continue;
                }
                stack = new ItemStack(item);
            }
            mob.setItemSlot(slot, stack);
            mob.setDropChance(slot, slot.getType() == EquipmentSlot.Type.HAND ? 0.06f : 0.04f);
        }
    }

    private static EquipmentSlot slot(String name) {
        return switch (name) {
            case "mainhand" -> EquipmentSlot.MAINHAND;
            case "offhand" -> EquipmentSlot.OFFHAND;
            case "head" -> EquipmentSlot.HEAD;
            case "chest" -> EquipmentSlot.CHEST;
            case "legs" -> EquipmentSlot.LEGS;
            case "feet" -> EquipmentSlot.FEET;
            default -> null;
        };
    }

    /** Swaps vanilla's melee attack goals for the fighter's (once per load; goals aren't saved). */
    public static void install(Mob mob) {
        FighterClass c = classOf(mob);
        if (c == null || mob.level().isClientSide()) return;
        var goals = ((MobAccessor) mob).skirmish$goals();
        boolean has = false;
        for (WrappedGoal wrapped : goals.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof FighterGoal) has = true;
        }
        if (!c.role().melee()) return;
        goals.removeAllGoals(Fighters::replaced);
        if (!has) goals.addGoal(2, new FighterGoal(mob));
    }

    /** Vanilla goals a melee fighter doesn't use: plain melee, charging spears, bows and thrown tridents. */
    public static boolean replaced(Goal goal) {
        return goal instanceof MeleeAttackGoal || goal instanceof SpearUseGoal<?> || goal instanceof RangedBowAttackGoal<?>
            || goal instanceof RangedAttackGoal;
    }

    /** A mob came into the world (spawned or loaded): fighters get their AI back, tagged mobs become fighters. */
    public static void onLoad(Mob mob) {
        if (mob.level().isClientSide()) return;
        FighterData data = data(mob);
        if (data == null) {
            for (String tag : mob.entityTags()) {
                if (!tag.startsWith(TAG)) continue;
                target(mob).setAttached(ROLLED, true);
                Identifier id = Identifier.tryParse(tag.substring(TAG.length()));
                FighterClass c = id == null ? null : CLASSES.get(id);
                if (c != null) {
                    boolean bare = mob.getMainHandItem().isEmpty() && mob.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
                    assign(mob, c, Personality.STEADY, bare);
                } else {
                    Skirmish.LOG.warn("No fighter class {} (tag on {})", tag.substring(TAG.length()), mob);
                }
                return;
            }
            if (target(mob).getAttached(ROLLED) == null && mob.level() instanceof net.minecraft.server.level.ServerLevel level) {
                target(mob).setAttached(ROLLED, true);
                onSpawn(mob, level.getCurrentDifficultyAt(mob.blockPosition()));
            }
            return;
        }
        if (CLASSES.get(data.id()) == null) return;
        CombatState s = CombatHolder.of(mob);
        s.severed = data.severed();
        FighterClass c = CLASSES.get(data.id());
        s.poise = c.tier().ordinal() >= Tier.VETERAN.ordinal() ? 1 : 0;
        install(mob);
    }
}
