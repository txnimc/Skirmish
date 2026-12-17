package ol1v3.skirmish.config;

import ol1v3.skirmish.Skirmish;
import toni.lib.config.ConfigBase;
import toni.lib.config.ConfigType;

/** config/skirmish-common.toml: the rules (the server's copy decides) and config/skirmish-client.toml. */
public final class SkirmishConfig {
    private static Common common;
    private static Client client;

    private SkirmishConfig() {
    }

    public static void register() {
        if (common == null) common = ConfigBase.register(Skirmish.MOD_ID, ConfigType.COMMON, Common::new);
    }

    public static void registerClient() {
        if (client == null) client = ConfigBase.register(Skirmish.MOD_ID, ConfigType.CLIENT, Client::new);
    }

    public static Common common() {
        if (common == null) register();
        return common;
    }

    public static Client client() {
        if (client == null) registerClient();
        return client;
    }

    public static final class Common extends ConfigBase {
        public final ConfigGroup general = group(0, "general", "Directional melee combat. Weapon timings, reach and damage are data driven: data/<namespace>/skirmish/weapon_class/*.json");
        public final ConfigBool enabled = b(true, "Enabled", "Weapons with a weapon class use the directional combat. Off: vanilla combat everywhere.");

        public final ConfigGroup stamina = group(0, "stamina", "Stamina");
        public final ConfigFloat maxStamina = f(100f, 1f, 1000f, "Max Stamina", "Stamina when full.");
        public final ConfigFloat regenPerSecond = f(22f, 0f, 1000f, "Regen Per Second", "Stamina regained per second once the regen delay has passed.");
        public final ConfigInt regenDelay = i(24, 0, 200, "Regen Delay", "Ticks after spending stamina before it starts to come back.");
        public final ConfigFloat exhaustedRecover = f(30f, 0f, 1000f, "Exhausted Until", "Out of stamina: no attacks or parries, and slowed, until stamina is back to this.");
        public final ConfigFloat exhaustedSlowness = f(0.3f, 0f, 0.9f, "Exhausted Slowness", "Movement speed taken away while exhausted (0.3 = 30% slower).");
        public final ConfigFloat feintCost = f(8f, 0f, 1000f, "Feint Cost", "Stamina a feint costs.");
        public final ConfigFloat morphExtraCost = f(0.5f, 0f, 10f, "Morph Extra Cost", "A morph costs the new attack's stamina times this, on top of what was paid.");
        public final ConfigFloat parryRefund = f(5f, 0f, 1000f, "Parry Refund", "Stamina given back by a successful parry (after the attacker's stamina drain was paid).");
        public final ConfigFloat dodgeCost = f(18f, 0f, 1000f, "Dodge Cost", "Stamina a dodge costs.");
        public final ConfigFloat bowDrainPerSecond = f(6f, 0f, 1000f, "Bow Drain Per Second", "Stamina drained per second while a bow is held drawn. 0 turns it off.");

        public final ConfigGroup timing = group(0, "timing", "Timing, in ticks (20 a second)");
        public final ConfigFloat morphWindow = f(0.5f, 0f, 1f, "Morph Window", "How far into a wind-up (0 to 1) another attack can still be morphed into.");
        public final ConfigFloat comboWindow = f(0.4f, 0f, 1f, "Combo Window", "How far into a recovery (0 to 1) the next attack can start.");
        public final ConfigInt feintRecovery = i(4, 0, 40, "Feint Recovery", "Ticks after a feint before the next action.");
        public final ConfigInt riposteWindow = i(10, 0, 60, "Riposte Window", "Ticks after a successful parry in which an attack is a riposte.");
        public final ConfigFloat riposteWindup = f(0.6f, 0.1f, 1f, "Riposte Windup", "A riposte's wind-up is this share of the usual one. A riposte can't be flinched.");
        public final ConfigBool chambers = b(true, "Chambers", "Answer a swing with the same swing (the same side, within Chamber Tolerance; a stab against a stab) while it comes at you: their blow is stopped and thrown off balance, and yours goes on as a riposte. It only counts if you started after them.");
        public final ConfigInt chamberTolerance = i(50, 5, 180, "Chamber Tolerance", "Degrees your swing's angle may be off theirs and still chamber.");
        public final ConfigFloat chamberCost = f(8f, 0f, 100f, "Chamber Cost", "Extra stamina a chamber costs.");
        public final ConfigFloat comboWindup = f(0.85f, 0.1f, 1f, "Combo Windup", "A swing chained out of the last one's recovery winds up this much faster.");
        public final ConfigInt inputBuffer = i(8, 0, 30, "Input Buffer", "Ticks an attack clicked too early (while the last one is still swinging) is held and then thrown as soon as it can be.");
        public final ConfigInt parriedStagger = i(6, 0, 60, "Parried Stagger", "Ticks a player whose attack was parried can't attack or parry.");
        public final ConfigInt flinchStagger = i(3, 0, 60, "Flinch Stagger", "Ticks a player hit during a wind-up can't act (the wind-up is lost).");
        public final ConfigInt dodgeIFrames = i(4, 0, 20, "Dodge Invulnerable Ticks", "Ticks after a dodge in which melee hits miss.");
        public final ConfigInt dodgeCooldown = i(16, 0, 100, "Dodge Cooldown", "Ticks between dodges.");
        public final ConfigFloat dodgeStrength = f(0.75f, 0f, 3f, "Dodge Strength", "How far a dodge throws you.");

        public final ConfigGroup turning = group(0, "turning", "Turn caps and blades hitting blocks");
        public final ConfigBool turnCaps = b(true, "Turn Caps", "How fast you can turn while winding up and swinging is limited, so a swing can't be spun around (drags and accelerations still work within the caps). The server's own caps decide.");
        public final ConfigFloat turnEaseOut = f(0.5f, 0f, 5f, "Turn Ease Out", "Seconds after the weapon is back in hand over which the turn cap eases off (it eases through the recovery too), so spinning the mouse during an attack doesn't send you spinning after it. 0 lets go at once.");
        public final ConfigFloat windupYawCap = f(120f, 15f, 3600f, "Windup Yaw Cap", "Degrees a second you can turn left and right during a wind-up.");
        public final ConfigFloat windupPitchCap = f(90f, 15f, 3600f, "Windup Pitch Cap", "Degrees a second you can look up and down during a wind-up.");
        public final ConfigFloat releaseYawCap = f(75f, 15f, 3600f, "Release Yaw Cap", "Degrees a second you can turn left and right while the swing is cutting.");
        public final ConfigFloat releasePitchCap = f(55f, 15f, 3600f, "Release Pitch Cap", "Degrees a second you can look up and down while the swing is cutting.");
        public final ConfigFloat stuckYawCap = f(40f, 5f, 3600f, "Stuck Yaw Cap", "Degrees a second you can turn left and right while your weapon is stuck in wood or in a body (then it eases off like the other caps).");
        public final ConfigFloat stuckPitchCap = f(30f, 5f, 3600f, "Stuck Pitch Cap", "Degrees a second you can look up and down while your weapon is stuck.");
        public final ConfigBool bounceOffBlocks = b(true, "Bounce Off Blocks", "A blade that hits a solid block glances off with a clang and stops there: whatever is past the wall isn't hit; wood (#skirmish:blade_sinks) catches it for a moment instead. Blocks without collision (grass, flowers) and the #skirmish:swing_passes tag (leaves) let it through, and blocks beside you or above you (more than about a block away) don't stop it, so you can fight in a 3 by 3 tunnel.");
        public final ConfigInt bouncePenalty = i(6, 0, 60, "Bounce Penalty", "Extra recovery ticks after a blade glances off a block or bites into wood (no combo from those).");

        public final ConfigGroup shieldGroup = group(0, "shields", "Shields, kicks and bashes");
        public final ConfigBool shields = b(true, "Shield Overhaul", "A raised shield stops traced swings itself: it covers the front of your head, body and arms (a cut at the legs or a blow from the side gets past), each blocked hit costs stamina, and an empty bar breaks your guard. Off: shields block like vanilla.");
        public final ConfigInt shieldCover = i(70, 20, 180, "Shield Cover", "Degrees to either side of where you look that a raised shield covers.");
        public final ConfigFloat shieldDrain = f(1.0f, 0f, 5f, "Shield Stamina Drain", "Stamina a blocked swing costs, times the weapon's parry drain. Axes, maces and two-handed weapons cost 60% more; a perfect block costs half.");
        public final ConfigFloat shieldDrainOther = f(2.5f, 0f, 20f, "Shield Drain From Other Hits", "Stamina per point of damage blocked from anything else (arrows, unarmed mobs).");
        public final ConfigInt perfectBlock = i(4, 0, 20, "Perfect Block", "Ticks after a shield is up in which a block counts as a parry: the attacker is thrown off balance.");
        public final ConfigInt shieldRiposte = i(8, 0, 40, "Shield Riposte", "Ticks after a block in which your next swing is a riposte (quicker, can't be flinched); swinging lowers the shield. A perfect block gives the full riposte window.");
        public final ConfigInt guardBreak = i(50, 0, 200, "Guard Break", "Ticks a shield can't be raised after it was broken: stamina gone behind it, or a kick or bash.");
        public final ConfigFloat kickCost = f(12f, 0f, 100f, "Kick Cost", "Stamina a kick costs (the kick key; with a shield up it is a shield bash).");
        public final ConfigFloat bashCost = f(16f, 0f, 100f, "Bash Cost", "Stamina a shield bash costs.");
        public final ConfigFloat kickDrain = f(15f, 0f, 100f, "Kick Stamina Damage", "Stamina a kick or bash takes from whoever it hits. It breaks a raised shield or a parry, and stops a wind-up.");
        public final ConfigBool throwing = b(true, "Throwing", "The throw key throws the weapon in your hand.");
        public final ConfigFloat throwDamage = f(1.25f, 0f, 10f, "Throw Damage", "A thrown weapon does its own attack damage times this (less when it has slowed, and by where it hits, like a swing).");
        public final ConfigFloat throwHeadshot = f(1.6f, 1f, 10f, "Throw Headshot", "A thrown weapon that hits a head does this much more on top.");
        public final ConfigFloat throwSpeed = f(1.0f, 0.2f, 3f, "Throw Speed", "How hard weapons are thrown.");
        public final ConfigFloat throwCost = f(14f, 0f, 100f, "Throw Cost", "Stamina a throw costs.");
        public final ConfigBool throwStickBodies = b(true, "Thrown Weapons Stick In Bodies", "A weapon thrown edge or point first stays in the body it hits: it falls out when the body dies, can be pulled out with an empty hand, and works loose from a player after 10 seconds.");

        public final ConfigGroup mountedGroup = group(0, "mounted", "Fighting from the saddle");
        public final ConfigBool mounted = b(true, "Mounted Momentum", "Blows struck from a horse (or any ridden animal) carry its speed: the faster you close on the target, the harder they land.");
        public final ConfigFloat mountedDamage = f(0.05f, 0f, 1f, "Momentum Damage", "Extra damage, as a share of the blow, per block a second of closing speed (a galloping horse closes at about 10 to 14).");
        public final ConfigFloat mountedMax = f(1.6f, 1f, 5f, "Momentum Max", "The most a mounted swing's damage is multiplied by.");
        public final ConfigBool lancing = b(true, "Lancing", "A spear or halberd stabbed at a gallop is couched: it stays out at full reach while the charge lasts and hits the first thing in its line with the whole charge behind it.");
        public final ConfigFloat lanceSpeed = f(7f, 1f, 30f, "Lance Speed", "Blocks a second the mount must be going to couch a lance (it is lowered again below 60% of this).");
        public final ConfigInt lanceTicks = i(40, 1, 200, "Lance Hold", "Ticks a couched lance can be held out.");
        public final ConfigFloat lanceDamage = f(0.12f, 0f, 1f, "Lance Damage", "Extra damage of a couched lance, as a share of the stab, per block a second of closing speed.");
        public final ConfigFloat lanceMax = f(2.6f, 1f, 8f, "Lance Max", "The most a couched lance's damage is multiplied by.");
        public final ConfigFloat dismountSpeed = f(6f, 0f, 50f, "Unhorsing Speed", "A rider struck by a couched lance at this closing speed (blocks a second) or more is thrown out of the saddle.");

        public final ConfigGroup mobs = group(0, "mobs", "Mob attacks");
        public final ConfigBool mobTells = b(true, "Telegraphed Mob Attacks", "Melee mobs in the skirmish:telegraphed tag wind up before they hit, from a direction you can read, and can be parried.");
        public final ConfigInt mobWindup = i(12, 2, 60, "Mob Windup", "Ticks a mob winds up before its hit lands.");
        public final ConfigInt mobStagger = i(26, 0, 200, "Mob Stagger", "Ticks a parried mob is thrown off balance: no attack, no movement.");
        public final ConfigFloat mobStaminaDrain = f(10f, 0f, 1000f, "Mob Stamina Drain", "Stamina a player loses when parrying a mob.");
        public final ConfigFloat mobReachBonus = f(0.6f, 0f, 3f, "Mob Reach Leeway", "Extra reach a mob's hit has when its wind-up ends (step back to make it miss).");

        public final ConfigGroup fighterGroup = group(0, "fighters", "Armed mobs that fight with the directional combat (classes: data/<namespace>/skirmish/fighter/*.json)");
        public final ConfigBool fighters = b(true, "Fighters", "Zombies, skeletons, drowned, wither skeletons, vindicators and zombified piglins can spawn as armed fighters of a class (fodder, trained, veteran, elite) that wind up, parry, feint, dodge and fight as a group. Off: no new fighters; existing ones keep their gear and fight like vanilla mobs.");
        public final ConfigFloat fighterChance = f(0.55f, 0f, 1f, "Fighter Chance", "Share of those mobs that spawn as a fighter (the rest are vanilla mobs with telegraphed attacks).");
        public final ConfigFloat eliteFrequency = f(1f, 0f, 10f, "Veteran And Elite Frequency", "How often veterans and elites appear compared to the default (they are more common where the regional difficulty is high).");
        public final ConfigFloat aiSkill = f(1f, 0f, 2f, "AI Skill", "Scales how quickly fighters read your attacks and how often they parry, feint and dodge. 0.5: half as sharp; 0: fighters never defend.");
        public final ConfigFloat fodderWindup = f(1.6f, 0.5f, 3f, "Fodder Windup", "Fodder fighters' wind-ups last this many times the weapon's: the drawn-back moment is held longer, easy to read and parry. Unarmed telegraphed mobs use it too.");
        public final ConfigFloat trainedWindup = f(1.35f, 0.5f, 3f, "Trained Windup", "Trained fighters' wind-ups last this many times the weapon's.");
        public final ConfigFloat veteranWindup = f(1.15f, 0.5f, 3f, "Veteran Windup", "Veteran fighters' wind-ups last this many times the weapon's.");
        public final ConfigFloat eliteWindup = f(1f, 0.5f, 3f, "Elite Windup", "Elite fighters' wind-ups last this many times the weapon's (1: as fast as a player's).");
        public final ConfigInt maxAttackers = i(2, 1, 8, "Attackers At Once", "How many fighters swing at one target at the same time; the others circle, hold their ground and wait for an opening (fodder counts as half).");

        public final ConfigGroup gore = group(0, "gore", "Wounds");
        public final ConfigBool dismemberment = b(true, "Dismemberment", "Killing blows with a blade can take heads and limbs off humanoid mobs (#skirmish body files with severable: true), and a heavy cut can take a limb off a living one: without an arm it fights on, without a leg it limps. Players are never dismembered. Off: wounds bleed but nothing comes off.");
        public final ConfigFloat severShare = f(0.45f, 0.05f, 5f, "Sever Share", "A cut to an arm or leg that does at least this share of the mob's max health takes the limb off without killing it.");

        public final ConfigGroup network = group(0, "network", "Multiplayer");
        public final ConfigInt parryLagGrace = i(150, 0, 500, "Parry Lag Grace", "A parry, shield block or chamber by a player counts if it would have been in time without their ping: a blow on a player waits up to their ping, at most this many milliseconds, before it lands (0: off, blows land at once).");
        public final ConfigInt lagCompensation = i(250, 0, 500, "Lag Compensation", "Players hit what their screen showed: their swings are traced against where the targets were their ping ago, up to this many milliseconds (0: off, everything is traced where it is on the server).");

        public final ConfigGroup debug = group(0, "debug", "Debugging");
        public final ConfigInt debugLatency = i(0, 0, 500, "Pretend Latency", "Milliseconds added to every player's ping for the lag compensation (to try it out alone).");
        public final ConfigBool debugTrace = b(false, "Show Swing Trace", "Sparks along the part of the weapon that can hit, every tick of every player's swing: what the server checks for hits.");
        public final ConfigBool debugFighters = b(false, "Show Fighter Minds", "A name tag over each fighter: its class, what it is doing and its place in the group.");

        @Override
        public String getName() {
            return "common";
        }
    }

    public static final class Client extends ConfigBase {
        public final ConfigGroup controls = group(0, "controls", "Controls");
        public final ConfigBool scrollStab = b(true, "Scroll Wheel Stabs", "With a melee weapon in hand the scroll wheel stabs (number keys still pick items). Off: the scroll wheel always picks items; use the Stab key.");
        public final ConfigFloat deadzone = f(1.2f, 0f, 20f, "Direction Deadzone", "How far (degrees of turning) the mouse must move before it sets the swing angle.");
        public final ConfigInt directionMemory = i(12, 1, 200, "Angle Memory", "Ticks the last mouse angle is kept before swings go back to the default angle.");
        public final ConfigInt defaultAngle = i(90, 0, 355, "Default Angle", "The angle swings come from when the mouse hasn't moved lately, as on a clock face in degrees: 0 overhead, 90 from the right, 270 from the left, 135 low right.");
        public final ConfigBool sneakUsesItem = b(true, "Sneak Uses Item", "Sneak + right click uses the weapon the vanilla way (throw a trident, charge a spear) instead of parrying.");

        public final ConfigGroup gore = group(0, "gore", "Blood and wounds (what you see; the server decides what comes off)");
        public final ConfigBool blood = b(true, "Blood", "Blood sprays from cuts, drips from wounds and weapons and splashes the ground. Off: no blood at all (severed parts still fall).");
        public final ConfigFloat bloodAmount = f(1f, 0f, 4f, "Blood Amount", "How much blood: 0.5 is half as many drops, 2 twice as many.");
        public final ConfigInt bloodSeconds = i(45, 1, 600, "Blood Stays", "Seconds a splash of blood stays on the ground (it fades out over the last few).");
        public final ConfigInt partSeconds = i(30, 1, 600, "Severed Parts Stay", "Seconds a severed head or limb lies on the ground.");
        public final ConfigBool flinch = b(true, "Flinch", "Struck creatures recoil away from the blow (also with Fresh Animations models).");
        public final ConfigFloat hitFeedback = f(1f, 0f, 2f, "Hit Feedback", "How much your view kicks when your blow lands: 0 none, 1 a little, 2 a lot.");

        public final ConfigGroup hud = group(0, "hud", "Display");
        public final ConfigBool showIndicator = b(true, "Direction Indicator", "A small clock hand by the crosshair pointing where your swing comes from, and red ones for attacks coming at you.");
        public final ConfigBool showStamina = b(true, "Stamina Bar", "A thin stamina bar under the crosshair while stamina isn't full.");
        public final ConfigBool hideAttackIndicator = b(true, "Hide Attack Cooldown", "Hide vanilla's attack cooldown indicator while a weapon with a weapon class is held (its timing doesn't apply).");

        @Override
        public String getName() {
            return "client";
        }
    }
}
