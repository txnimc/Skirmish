package ol1v3.skirmish.body;

import com.google.gson.JsonObject;
import ol1v3.skirmish.data.DataSet;
import ol1v3.skirmish.data.Matcher;
import ol1v3.skirmish.weapon.DamageKind;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Bodies and armour materials: which part of a body a blow landed on, and how much of each damage kind gets through
 * there. The server's copy comes from its data packs; clients get it on join and after reloads (tooltips, effects).
 */
public final class Anatomy {
    public static final DataSet<Material, Item> MATERIALS_SERVER = new DataSet<>("armor materials", Material.CODEC, Material::priority);
    public static final DataSet<Material, Item> MATERIALS_CLIENT = new DataSet<>("armor materials", Material.CODEC, Material::priority);
    public static final DataSet<Body, EntityType<?>> BODIES_SERVER = new DataSet<>("bodies", Body.CODEC, Body::priority);
    public static final DataSet<Body, EntityType<?>> BODIES_CLIENT = new DataSet<>("bodies", Body.CODEC, Body::priority);

    private Anatomy() {
    }

    public static DataSet<Material, Item> materials(Level level) {
        return level.isClientSide() ? MATERIALS_CLIENT : MATERIALS_SERVER;
    }

    public static DataSet<Body, EntityType<?>> bodies(Level level) {
        return level.isClientSide() ? BODIES_CLIENT : BODIES_SERVER;
    }

    /** The armour material of a worn (or held) item, or null when it has none. */
    public static Material material(Level level, ItemStack stack) {
        if (stack.isEmpty()) return null;
        return materials(level).find(stack.getItem(), stack, (m, s) -> Matcher.item(m.items(), s));
    }

    public static Material clientMaterial(ItemStack stack) {
        if (stack.isEmpty()) return null;
        return MATERIALS_CLIENT.find(stack.getItem(), stack, (m, s) -> Matcher.item(m.items(), s));
    }

    /** The body of an entity: its entry, or one worked out from its size. */
    public static Body body(Entity entity) {
        Body body = bodies(entity.level()).find(entity.getType(), entity.getType(), (b, t) -> Matcher.entity(b.entities(), t));
        return body != null ? body : fallback(entity);
    }

    private static Body fallback(Entity entity) {
        float w = entity.getBbWidth(), h = entity.getBbHeight();
        Shape shape = h < 0.9f ? Shape.SMALL : h >= w * 1.4f ? Shape.HUMANOID : Shape.QUADRUPED;
        Blood blood = entity.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD) ? Blood.DARK : Blood.RED;
        return new Body(java.util.List.of(), 0, shape, blood, false, 0f, Resist.NEUTRAL);
    }

    // --- parts -------------------------------------------------------------------------------------------------------

    /** The part of the body at {@code point} (somewhere on or in its hit box). */
    public static BodyPart locate(LivingEntity entity, Vec3 point) {
        Body body = body(entity);
        float h = entity.getBbHeight(), w = entity.getBbWidth();
        double y = point.y - entity.getY();
        Vec3 eye = entity.getEyePosition();
        double headR = headRadius(body, entity);
        switch (body.shape()) {
            case HUMANOID -> {
                // the neck counts: a blow aimed at the face that drops a little still takes the head
                if (y >= entity.getEyeHeight() - headR * 1.5) return BodyPart.HEAD;
                if (y < h * body.shape().legs()) return BodyPart.LEG;
                double lateral = Math.abs(lateral(entity, point));
                return lateral > w * 0.34 ? BodyPart.ARM : BodyPart.TORSO;
            }
            case BLOB -> {
                return y > h * 0.7 ? BodyPart.HEAD : BodyPart.TORSO;
            }
            case FLYER -> {
                return point.distanceTo(eye) < headR * 1.2 ? BodyPart.HEAD : BodyPart.TORSO;
            }
            default -> {
                // the head sits in front of the eyes' column for animals (their eye point is at the face)
                Vec3 face = eye.add(forward(entity.getYHeadRot()).scale(Math.min(0.25, w * 0.2)));
                if (point.distanceTo(face) < headR * 1.25) return BodyPart.HEAD;
                if (y < h * body.shape().legs()) return BodyPart.LEG;
                if (body.shape() == Shape.ARTHROPOD && Math.abs(lateral(entity, point)) > w * 0.38) return BodyPart.LEG;
                return BodyPart.TORSO;
            }
        }
    }

    /** Radius of the head, in blocks. */
    public static double headRadius(Body body, Entity entity) {
        if (body.headSize() > 0) return body.headSize();
        float h = entity.getBbHeight(), w = entity.getBbWidth();
        return switch (body.shape()) {
            case HUMANOID -> Math.clamp(h * 0.13f, 0.12f, 0.34f);
            case SMALL -> Math.clamp(Math.max(h, w) * 0.3f, 0.1f, 0.25f);
            default -> Math.clamp(Math.min(h, w) * 0.33f, 0.15f, 0.5f);
        };
    }

    /** How far {@code point} is to the entity's right of its middle (negative: left), in blocks. */
    public static double lateral(LivingEntity entity, Vec3 point) {
        Vec3 right = forward(entity.yBodyRot).cross(new Vec3(0, 1, 0));
        return point.subtract(entity.position()).multiply(1, 0, 1).dot(right);
    }

    private static Vec3 forward(float yawDeg) {
        double y = Math.toRadians(yawDeg);
        return new Vec3(-Math.sin(y), 0, Math.cos(y));
    }

    // --- resistance --------------------------------------------------------------------------------------------------

    /**
     * How much of a blow of {@code kind} gets through at {@code part}: the armour piece over it decides (its material),
     * or the body's own hide when nothing is worn there. Legs: the leggings, or the boots when there are no leggings.
     */
    public static float resist(LivingEntity target, BodyPart part, DamageKind kind) {
        return resistOf(target, part).get(kind);
    }

    public static Resist resistOf(LivingEntity target, BodyPart part) {
        ItemStack worn = target.getItemBySlot(part.armor());
        if (worn.isEmpty() && part == BodyPart.LEG) worn = target.getItemBySlot(EquipmentSlot.FEET);
        if (!worn.isEmpty()) {
            Material material = material(target.level(), worn);
            return material != null ? material.resist() : Resist.NEUTRAL;
        }
        return body(target).resist();
    }

    // --- sync --------------------------------------------------------------------------------------------------------

    public static void writeJson(JsonObject root) {
        root.add("materials", MATERIALS_SERVER.toJson());
        root.add("bodies", BODIES_SERVER.toJson());
        root.add("chop", ol1v3.skirmish.combat.Chopping.POWERS.toJson());
    }

    public static void readJson(JsonObject root) {
        MATERIALS_CLIENT.setFromJson(root.has("materials") ? root.getAsJsonObject("materials") : null);
        BODIES_CLIENT.setFromJson(root.has("bodies") ? root.getAsJsonObject("bodies") : null);
        ol1v3.skirmish.combat.Chopping.POWERS_CLIENT.setFromJson(root.has("chop") ? root.getAsJsonObject("chop") : null);
    }

    public static void clearCaches() {
        MATERIALS_SERVER.clearCache();
        BODIES_SERVER.clearCache();
        ol1v3.skirmish.combat.Chopping.POWERS.clearCache();
    }
}
