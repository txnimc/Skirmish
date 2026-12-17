package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.network.Payloads;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * The local player's side of the combat: turns clicks, the scroll wheel and keys into actions, predicts them on the
 * player's own state (so the animation starts at once) and tells the server, which decides.
 */
public final class ClientCombat {
    /** What the server last said about the player's stamina. */
    public static float stamina = 100f;
    public static float maxStamina = 100f;
    public static boolean exhausted;
    /** Game time of the last stamina change, for the HUD bar's fade. */
    public static long staminaChangedAt;
    private static long lastScrollStab;

    private ClientCombat() {
    }

    public static WeaponClass heldWeapon(LocalPlayer player) {
        if (player == null || player.isSpectator()) return null;
        return WeaponClasses.of(player.level(), player.getMainHandItem());
    }

    // --- input hooks (MinecraftMixin, MouseHandlerMixin) -------------------------------------------------------------

    /** Left click. True when the combat took it (vanilla's attack doesn't run). */
    /** An attack clicked too early, waiting for its moment (ticks left). */
    private static int buffered;
    private static AttackType bufferedType = AttackType.RIGHT;
    private static int bufferedAngle;
    private static WeaponClass bufferedWeapon;
    /** Playtests: buffered attacks that were thrown. */
    public static int bufferedThrown;

    public static boolean buffering() {
        return buffered > 0;
    }

    private static void tickBuffer(LocalPlayer player) {
        if (buffered <= 0) return;
        buffered--;
        CombatState s = CombatHolder.of(player);
        if (heldWeapon(player) != bufferedWeapon) {
            buffered = 0;
            return;
        }
        if (s.canStartAttack() && !exhausted && stamina > 0f) {
            buffered = 0;
            bufferedThrown++;
            attack(player, bufferedWeapon, bufferedType, bufferedAngle);
        }
    }

    public static boolean onAttackClick(Minecraft mc) {
        LocalPlayer player = mc.player;
        WeaponClass weapon = heldWeapon(player);
        if (weapon == null || mc.gameMode == null) return false;
        if (wantsToMine(mc, player)) return false;
        swing(player, weapon, AngleTracker.current());
        return true;
    }

    /** Held left button: no mining with a weapon unless the block is one it is meant for. */
    public static boolean blocksContinuedAttack(Minecraft mc) {
        LocalPlayer player = mc.player;
        return heldWeapon(player) != null && !wantsToMine(mc, player);
    }

    /** A block in reach that the weapon breaks quickly (logs for an axe, cobwebs for a sword) is mined, not swung at. */
    private static boolean wantsToMine(Minecraft mc, LocalPlayer player) {
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return false;
        BlockPos pos = hit.getBlockPos();
        BlockState state = player.level().getBlockState(pos);
        if (state.isAir()) return false;
        ItemStack stack = player.getMainHandItem();
        // an axe at a log chops it with swings; sneaking mines it the vanilla way
        if (ol1v3.skirmish.combat.Chopping.choppable(state) && ol1v3.skirmish.combat.Chopping.chopsFor(stack, true) > 0) return player.isShiftKeyDown();
        if (stack.getDestroySpeed(state) <= 1.0f) return false;
        // a block the weapon breaks at once (mushroom stems for an axe) would vanish under every swing: it is hit,
        // and only mined while sneaking
        return player.isShiftKeyDown() || state.getDestroyProgress(player, player.level(), pos) < 1.0f;
    }

    /** Right click. True when the combat took it: a parry. */
    public static boolean onUseClick(Minecraft mc) {
        LocalPlayer player = mc.player;
        WeaponClass weapon = heldWeapon(player);
        if (weapon == null || mc.gameMode == null) return false;
        if (player.isShiftKeyDown() && SkirmishConfig.client().sneakUsesItem.get()) return false;
        if (player.isPassenger()) return false;
        if (!weapon.twoHanded() && isShield(player.getOffhandItem())) return false;
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult entityHit) {
            Entity target = entityHit.getEntity();
            if (!(target instanceof Enemy) && !(target instanceof Player)) return false;
        } else if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
            // doors, chests, levers... still work with a weapon in hand
            InteractionResult result = mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, blockHit);
            if (result.consumesAction()) {
                if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                    player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
                }
                return true;
            }
        }
        parry(player, weapon);
        return true;
    }

    private static long offhandBusyShown;

    /** A use of the off hand refused by a two-handed weapon: said on the action bar (once in a while), if it held something. */
    public static void offhandBusy(net.minecraft.world.entity.player.Player player) {
        if (player.getOffhandItem().isEmpty() || !(player instanceof LocalPlayer local)) return;
        long now = System.currentTimeMillis();
        if (now - offhandBusyShown < 2000) return;
        offhandBusyShown = now;
        local.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.skirmish.offhand_busy", player.getMainHandItem().getHoverName())
            .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    private static boolean isShield(ItemStack stack) {
        return !stack.isEmpty() && stack.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
    }

    /** Scroll wheel: a stab while a weapon is held. True when the scroll was taken. */
    public static boolean onScroll(Minecraft mc, double amount) {
        if (!SkirmishConfig.client().scrollStab.get() || amount == 0) return false;
        LocalPlayer player = mc.player;
        WeaponClass weapon = heldWeapon(player);
        if (weapon == null || !weapon.canStab()) return false; // an axe: the scroll wheel stays the hotbar's
        long now = System.currentTimeMillis();
        if (now - lastScrollStab > 150) {
            stab(player, weapon);
        }
        lastScrollStab = now;
        return true;
    }

    // --- actions -------------------------------------------------------------------------------------------------

    /** A swing from a clock angle (clamped to the ones a swing can have). */
    public static void swing(LocalPlayer player, WeaponClass weapon, int angle) {
        angle = Swing.clampAngle(angle);
        attack(player, weapon, Swing.category(angle), angle);
    }

    public static void stab(LocalPlayer player, WeaponClass weapon) {
        if (!weapon.canStab()) return;
        attack(player, weapon, AttackType.STAB, AngleTracker.stabLean());
    }

    public static void attack(LocalPlayer player, WeaponClass weapon, AttackType type, int angle) {
        CombatState s = CombatHolder.of(player);
        s.ensureStamina();
        CrosshairAim.face(player, weapon.reach(), true);
        if (s.canMorph(type, angle) && s.weapon == weapon) {
            s.morph(type, angle);
        } else if (s.phase == Phase.WINDUP && s.weapon == weapon && !s.isDifferent(type, angle)) {
            return;
        } else if (s.canStartAttack() && !exhausted && stamina > 0f) {
            s.startAttack(weapon, type, angle);
            buffered = 0;
        } else if (s.phase == Phase.RELEASE || (s.phase == Phase.RECOVERY && !s.bounced) || s.phase == Phase.STAGGER) {
            // clicked a little early: held and thrown the moment it can be (the combo window, the end of a flinch)
            buffered = SkirmishConfig.common().inputBuffer.get();
            bufferedType = type;
            bufferedAngle = angle;
            bufferedWeapon = weapon;
            return;
        } else if (!(s.phase == Phase.RECOVERY || s.phase == Phase.WINDUP || s.phase == Phase.PARRY)) {
            return;
        }
        send(Payloads.Intent.ATTACK, type, angle);
    }

    public static void parry(LocalPlayer player, WeaponClass weapon) {
        CombatState s = CombatHolder.of(player);
        CrosshairAim.face(player, weapon.reach(), true);
        if (s.canParry() && !exhausted) {
            s.startParry(weapon);
        }
        send(Payloads.Intent.PARRY, AttackType.RIGHT, 0);
    }

    public static void feint(LocalPlayer player) {
        CombatState s = CombatHolder.of(player);
        if (!s.canFeint()) return;
        s.feint();
        send(Payloads.Intent.FEINT, AttackType.RIGHT, 0);
    }

    /** The kick key: a kick, or with a shield up a shield bash. */
    public static void kick(LocalPlayer player) {
        if (player.isSpectator() || player.isPassenger()) return;
        CombatState s = CombatHolder.of(player);
        if (!ol1v3.skirmish.combat.Kicks.canKick(player, s) || exhausted || stamina <= 0f) return;
        if (s.phase != Phase.IDLE) s.reset();
        s.kick = 0;
        s.bash = ol1v3.skirmish.combat.Shields.raising(player);
        CrosshairAim.face(player, 3.0, true);
        send(Payloads.Intent.KICK, AttackType.RIGHT, 0);
    }

    /** The throw key: the weapon in hand is thrown where you look. */
    public static void throwWeapon(LocalPlayer player) {
        if (player.isSpectator()) return;
        CombatState s = CombatHolder.of(player);
        if (!ol1v3.skirmish.throwing.Throws.canThrow(player, s) || exhausted || stamina <= 0f) return;
        if (s.phase != Phase.IDLE) s.reset();
        s.throwing = 0;
        CrosshairAim.face(player, 64.0, true);
        send(Payloads.Intent.THROW, AttackType.RIGHT, 0);
    }

    /**
     * Left click while a shield is up (vanilla would swallow it): the shield drops and the swing goes, a riposte
     * when it follows a block. True when it was taken.
     */
    public static boolean attackFromShield(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !ol1v3.skirmish.combat.Shields.raising(player)) return false;
        if (heldWeapon(player) == null || !mc.options.keyAttack.consumeClick()) return false;
        while (mc.options.keyAttack.consumeClick()) {
        }
        mc.gameMode.releaseUsingItem(player);
        onAttackClick(mc);
        return true;
    }

    /** While your own swing or kick is under way, a held right click doesn't bring the shield back up. */
    public static boolean holdsShieldDown(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !isShield(player.getOffhandItem()) || heldWeapon(player) == null) return false;
        CombatState s = CombatHolder.of(player);
        return s.kick >= 0 || s.phase == Phase.WINDUP || s.phase == Phase.RELEASE || (s.phase == Phase.RECOVERY && s.tick < s.length / 2);
    }

    public static void dodge(LocalPlayer player) {
        CombatState s = CombatHolder.of(player);
        SkirmishConfig.Common config = SkirmishConfig.common();
        if (!s.canDodge() || exhausted || stamina < config.dodgeCost.get().floatValue() || !player.onGround() || player.isPassenger()) return;
        Vec2 move = player.input.getMoveVector();
        double forward = move.y;
        double strafe = move.x;
        if (Math.abs(forward) < 0.1 && Math.abs(strafe) < 0.1) forward = -1; // no direction held: step back
        float yaw = (float) Math.toRadians(player.getYRot());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        Vec3 dir = new Vec3(strafe * cos - forward * sin, 0, forward * cos + strafe * sin);
        if (dir.lengthSqr() < 1.0E-4) return;
        dir = dir.normalize().scale(config.dodgeStrength.get().floatValue());
        player.setDeltaMovement(player.getDeltaMovement().add(dir.x, 0.18, dir.z));
        s.dodgeCooldown = config.dodgeCooldown.get();
        if (s.phase == Phase.WINDUP || s.phase == Phase.PARRY) s.reset();
        send(Payloads.Intent.DODGE, AttackType.RIGHT, 0);
    }

    /** With a camera mod's crosshair, the body keeps facing it while an attack, parry, kick, throw or couched lance lasts. */
    private static void followCrosshair(LocalPlayer player) {
        if (!CrosshairAim.active()) return;
        CombatState s = CombatHolder.of(player);
        WeaponClass weapon = s.weapon != null ? s.weapon : heldWeapon(player);
        double reach = weapon != null ? weapon.reach() : 3.0;
        if (s.throwing >= 0) CrosshairAim.face(player, 64.0, false);
        else if (s.kick >= 0) CrosshairAim.face(player, 3.0, false);
        else if (s.couched || s.phase == Phase.WINDUP || s.phase == Phase.RELEASE || s.phase == Phase.PARRY) CrosshairAim.face(player, reach, false);
    }

    private static void send(int kind, AttackType type, int angle) {
        if (ClientPlayNetworking.canSend(Payloads.Intent.TYPE)) ClientPlayNetworking.send(new Payloads.Intent(kind, type.ordinal(), angle));
    }

    // --- ticking and packets -------------------------------------------------------------------------------------

    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        AngleTracker.tick();
        if (player == null) return;
        followCrosshair(player);
        while (Keys.FEINT.consumeClick()) feint(player);
        while (Keys.DODGE.consumeClick()) dodge(player);
        while (Keys.KICK.consumeClick()) kick(player);
        while (Keys.THROW.consumeClick()) throwWeapon(player);
        while (Keys.STAB.consumeClick()) {
            WeaponClass weapon = heldWeapon(player);
            if (weapon != null) stab(player, weapon);
        }
        CombatState s = CombatHolder.of(player);
        // switching away from the weapon ends the attack (the server does the same)
        if ((s.phase.isAttack() || s.phase == Phase.PARRY) && heldWeapon(player) != s.weapon) s.reset();
        tickBuffer(player);
        if (exhausted && player.isUsingItem() && player.getUseItem().getItem() instanceof BowItem && !player.isCreative()) {
            player.stopUsingItem();
        }
    }

    public static void onSync(Minecraft mc, Payloads.Sync sync) {
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(sync.entityId());
        if (!(entity instanceof LivingEntity living)) return;
        boolean forced = (sync.flags() & Payloads.Sync.FORCED) != 0;
        if (living == mc.player && !forced) return;
        CombatState s = CombatHolder.of(living);
        Phase phase = Phase.byId(sync.phase());
        AttackType type = AttackType.byId(sync.attackType());
        if (!forced && smooth(s, phase, type, sync)) return;
        s.type = type;
        s.angle = sync.angle();
        s.riposte = (sync.flags() & Payloads.Sync.RIPOSTE) != 0;
        s.targetId = sync.targetId();
        s.weapon = WeaponClasses.client().get(living.getMainHandItem());
        s.setPhase(phase, sync.length());
        s.tick = sync.tick();
        s.bounced = (sync.flags() & Payloads.Sync.BOUNCED) != 0;
        s.impact = (sync.flags() & Payloads.Sync.SINK_POSE) != 0 ? CombatState.IMPACT_SINK
            : (sync.flags() & Payloads.Sync.BOUNCE_POSE) != 0 ? CombatState.IMPACT_BOUNCE : CombatState.IMPACT_NONE;
        s.bounceAt = sync.bounceAt();
        s.hold = sync.hold();
        s.anchorYaw = sync.anchorYaw();
        s.anchorPitch = sync.anchorPitch();
        s.sinkHold = sync.sinkHold();
        if (phase == Phase.IDLE && living == mc.player) s.hit.clear();
    }

    /**
     * Someone else's swing as this client already plays it: a sync that only says what this client worked out itself a
     * tick or two apart (it runs the same timers) is left out, so the swing isn't jerked back a frame or two by every
     * packet; one for the phase this client has just left is late, and ignored. Returns true when the sync was taken in
     * that way (nothing else in it changed).
     */
    private static boolean smooth(CombatState s, Phase phase, AttackType type, Payloads.Sync sync) {
        if (s.type != type || s.angle != sync.angle() || sync.hold() > 0) return false;
        boolean flagsSame = s.riposte == ((sync.flags() & Payloads.Sync.RIPOSTE) != 0) && s.bounced == ((sync.flags() & Payloads.Sync.BOUNCED) != 0)
            && s.targetId == sync.targetId();
        int impact = (sync.flags() & Payloads.Sync.SINK_POSE) != 0 ? CombatState.IMPACT_SINK
            : (sync.flags() & Payloads.Sync.BOUNCE_POSE) != 0 ? CombatState.IMPACT_BOUNCE : CombatState.IMPACT_NONE;
        if (!flagsSame || impact != s.impact || impact != CombatState.IMPACT_NONE) return false;
        if (s.phase == phase && s.length == sync.length() && Math.abs(s.tick - sync.tick()) <= 2) return true;
        boolean next = (phase == Phase.WINDUP && s.phase == Phase.RELEASE) || (phase == Phase.RELEASE && s.phase == Phase.RECOVERY);
        return next && s.tick <= 2 && sync.tick() >= sync.length() - 2;
    }

    public static void onStamina(Minecraft mc, Payloads.Stamina payload) {
        if (Math.abs(payload.stamina() - stamina) > 0.01f || payload.exhausted() != exhausted) {
            staminaChangedAt = mc.level != null ? mc.level.getGameTime() : 0;
        }
        stamina = payload.stamina();
        maxStamina = payload.max();
        exhausted = payload.exhausted();
        if (mc.player != null) {
            CombatState s = CombatHolder.of(mc.player);
            s.stamina = stamina;
            s.exhausted = exhausted;
            s.riposteTicks = payload.riposteTicks();
            if (payload.parryCooldown() == 0) s.parryCooldown = 0;
        }
    }

    public static void onClasses(Payloads.Classes payload) {
        try {
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(payload.json()).getAsJsonObject();
            WeaponClasses.client().set(WeaponClasses.fromJson(root.has("weapon_classes") ? root.get("weapon_classes").toString() : "{}"));
            ol1v3.skirmish.body.Anatomy.readJson(root);
        } catch (RuntimeException e) {
            ol1v3.skirmish.Skirmish.LOG.warn("Could not read the combat data the server sent", e);
        }
    }
}
