package ol1v3.skirmish.weapon;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import ol1v3.skirmish.combat.AttackType;
import net.minecraft.util.StringRepresentable;

/**
 * A kind of melee weapon: how far it reaches, how fast and hard each attack is, how it parries. Loaded from data packs
 * ({@code data/<namespace>/skirmish/weapon_class/<name>.json}) and matched to items by {@link #items}; the mod's own
 * files cover swords, axes, spears, tridents, greatswords and halberds.
 *
 * @param items        item ids and item tags ({@code #namespace:tag}) this class applies to
 * @param priority     when several classes match an item, the highest priority wins
 * @param reach        how far the tip reaches, in blocks from the eyes
 * @param bladeStart   where the hitting part starts, in blocks from the eyes (the grip and arm before it don't hit)
 * @param twoHanded    two-handed: the off hand can't be used while it is held
 * @param grip         how it is held in animations
 * @param parryWindow  ticks a parry stays up
 * @param parryCooldown ticks from a parry until the next one (a successful parry ends it at once)
 * @param staminaDrain stamina an enemy loses when they parry this weapon
 * @param slash        the side swings (and the overhead and underhand when they have no entry of their own)
 * @param overhead     the overhead, when it differs from {@code slash}
 * @param underhand    the underhand, when it differs from {@code slash}
 * @param stab         the stab; none for weapons that can't stab (axes)
 * @param more         close-range damage, sinking into targets, the rigid head (see {@link More})
 */
public record WeaponClass(
    List<String> items,
    int priority,
    float reach,
    float bladeStart,
    boolean twoHanded,
    Grip grip,
    int parryWindow,
    int parryCooldown,
    float staminaDrain,
    AttackStats slash,
    Optional<AttackStats> overhead,
    Optional<AttackStats> underhand,
    Optional<AttackStats> stab,
    More more
) {
    /**
     * @param closeRange  hits closer than this many blocks (from the eyes) only do {@code closeDamage}: polearms hit with the shaft there
     * @param closeDamage damage multiplier for those close hits
     * @param stopsOnHit  the swing stops in the first target it hits (axes, maces) instead of cutting on through
     * @param head        the part of the item, from the tip, that keeps its shape when the drawn weapon is lengthened
     *                    (a mace's head), as a fraction of its length
     */
    public record More(float closeRange, float closeDamage, boolean stopsOnHit, float head, PartDamage parts, ol1v3.skirmish.throwing.ThrowStyle throwStyle) {
        public static final com.mojang.serialization.MapCodec<More> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0f, 8f).optionalFieldOf("close_range", 0f).forGetter(More::closeRange),
            Codec.floatRange(0f, 10f).optionalFieldOf("close_damage", 1f).forGetter(More::closeDamage),
            Codec.BOOL.optionalFieldOf("stops_on_hit", false).forGetter(More::stopsOnHit),
            Codec.floatRange(0f, 0.8f).optionalFieldOf("head", 0f).forGetter(More::head),
            PartDamage.CODEC.optionalFieldOf("parts", PartDamage.DEFAULT).forGetter(More::parts),
            ol1v3.skirmish.throwing.ThrowStyle.CODEC.optionalFieldOf("throw", ol1v3.skirmish.throwing.ThrowStyle.SPIN).forGetter(More::throwStyle)
        ).apply(i, More::new));
    }

    /**
     * Damage multipliers by where the blow lands: a mace caves heads in, a spear goes through a torso, an axe takes
     * limbs. Stabs and thrown weapons use them too.
     */
    public record PartDamage(float head, float torso, float arm, float leg) {
        public static final PartDamage DEFAULT = new PartDamage(1.5f, 1f, 0.85f, 0.85f);
        public static final Codec<PartDamage> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(0f, 10f).optionalFieldOf("head", DEFAULT.head).forGetter(PartDamage::head),
            Codec.floatRange(0f, 10f).optionalFieldOf("torso", DEFAULT.torso).forGetter(PartDamage::torso),
            Codec.floatRange(0f, 10f).optionalFieldOf("arm", DEFAULT.arm).forGetter(PartDamage::arm),
            Codec.floatRange(0f, 10f).optionalFieldOf("leg", DEFAULT.leg).forGetter(PartDamage::leg)
        ).apply(i, PartDamage::new));

        public float get(ol1v3.skirmish.body.BodyPart part) {
            return switch (part) {
                case HEAD -> head;
                case TORSO -> torso;
                case ARM -> arm;
                case LEG -> leg;
            };
        }
    }

    public static final Codec<WeaponClass> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.listOf().fieldOf("items").forGetter(WeaponClass::items),
        Codec.INT.optionalFieldOf("priority", 0).forGetter(WeaponClass::priority),
        Codec.floatRange(1f, 8f).fieldOf("reach").forGetter(WeaponClass::reach),
        Codec.floatRange(0f, 8f).optionalFieldOf("blade_start", 1.2f).forGetter(WeaponClass::bladeStart),
        Codec.BOOL.optionalFieldOf("two_handed", false).forGetter(WeaponClass::twoHanded),
        Grip.CODEC.optionalFieldOf("grip", Grip.ONE_HANDED).forGetter(WeaponClass::grip),
        Codec.intRange(1, 40).optionalFieldOf("parry_window", 7).forGetter(WeaponClass::parryWindow),
        Codec.intRange(1, 100).optionalFieldOf("parry_cooldown", 14).forGetter(WeaponClass::parryCooldown),
        Codec.floatRange(0f, 1000f).optionalFieldOf("stamina_drain", 12f).forGetter(WeaponClass::staminaDrain),
        AttackStats.CODEC.fieldOf("slash").forGetter(WeaponClass::slash),
        AttackStats.CODEC.optionalFieldOf("overhead").forGetter(WeaponClass::overhead),
        AttackStats.CODEC.optionalFieldOf("underhand").forGetter(WeaponClass::underhand),
        AttackStats.CODEC.optionalFieldOf("stab").forGetter(WeaponClass::stab),
        More.CODEC.forGetter(WeaponClass::more)
    ).apply(i, WeaponClass::new));

    public float closeRange() {
        return more.closeRange();
    }

    public float closeDamage() {
        return more.closeDamage();
    }

    public boolean stopsOnHit() {
        return more.stopsOnHit();
    }

    public float head() {
        return more.head();
    }

    /** How it flies when thrown. */
    public ol1v3.skirmish.throwing.ThrowStyle throwStyle() {
        return more.throwStyle();
    }

    public PartDamage parts() {
        return more.parts();
    }

    public boolean canStab() {
        return stab.isPresent();
    }

    /** What kind of damage an attack does: its own {@code damage_kind}, or pierce for a stab and slash otherwise. */
    public DamageKind damageKind(AttackType type) {
        return stats(type).damageKind().orElse(type == AttackType.STAB ? DamageKind.PIERCE : DamageKind.SLASH);
    }

    /** The attack's stats (a weapon that can't stab gives its slash's, but never starts a stab). */
    public AttackStats stats(AttackType type) {
        return switch (type) {
            case STAB -> stab.orElse(slash);
            case OVERHEAD -> overhead.orElse(slash);
            case UNDERHAND -> underhand.orElse(slash);
            default -> slash;
        };
    }

    /** How a weapon is held in the animations. */
    public enum Grip implements StringRepresentable {
        ONE_HANDED("one_handed"),
        TWO_HANDED("two_handed"),
        POLEARM("polearm");

        public static final Codec<Grip> CODEC = StringRepresentable.fromEnum(Grip::values);
        private final String name;

        Grip(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
