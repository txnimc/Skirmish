package ol1v3.skirmish.playtest;

import ol1v3.skirmish.combat.Strikes;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import ol1v3.comparator.api.CheckSet;
import ol1v3.skirmish.Skirmish;
import ol1v3.skirmish.client.ClientCombat;
import ol1v3.skirmish.client.DebugPose;
import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.combat.TurnCap;
import ol1v3.skirmish.client.AngleTracker;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.weapon.WeaponClass;
import ol1v3.skirmish.weapon.WeaponClasses;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Skirmish's playtest checks, run from dev/playtest/client/*.txt with `java <name> [argument]`.
 */
public final class Checks implements CheckSet {
    private static boolean attackOnBlock, attackHook;
    private static final String[] ITEMS = {"greatsword", "halberd", "mace"};
    private static final String[] TIERS = {"copper", "iron", "diamond", "netherite"};

    @Override
    public void register() {
        new MpChecks().register();
        new PerfChecks().register();
        if (ol1v3.skirmish.platform.Platform.get().isModLoaded("shouldersurfing")) {
            try {
                ((ol1v3.comparator.api.CheckSet) Class.forName("ol1v3.skirmish.playtest.SsrChecks").getDeclaredConstructor().newInstance()).register();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        ol1v3.comparator.api.Checks.register("items_registered", () -> {
            StringBuilder missing = new StringBuilder();
            for (String item : ITEMS) for (String tier : TIERS) {
                Identifier id = Skirmish.id(tier + "_" + item);
                if (!BuiltInRegistries.ITEM.containsKey(id)) missing.append(' ').append(id);
            }
            return ol1v3.comparator.api.Checks.result(missing.isEmpty(), missing.isEmpty() ? "all 8 weapons registered" : "missing:" + missing);
        });

        // java weapon_class minecraft:iron_sword skirmish:sword  (server side lookup)
        ol1v3.comparator.api.Checks.registerWithArgument("weapon_class", arg -> {
            String[] parts = arg.trim().split("\\s+");
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(parts[0])));
            WeaponClass weapon = WeaponClasses.server().get(stack);
            Identifier id = weapon == null ? null : WeaponClasses.server().idOf(weapon);
            String got = id == null ? "none" : id.toString();
            return ol1v3.comparator.api.Checks.result(got.equals(parts[1]), parts[0] + " -> " + got);
        });

        // the client got the weapon classes from the server
        ol1v3.comparator.api.Checks.register("client_classes", () -> {
            int n = WeaponClasses.client().all().size();
            return ol1v3.comparator.api.Checks.result(n >= 5, n + " weapon classes on the client");
        });

        // java swing 45 | java swing stab | java swing right: starts an attack the way a click does (prediction + intent)
        ol1v3.comparator.api.Checks.registerWithArgument("swing", arg -> {
            Minecraft mc = Minecraft.getInstance();
            swingServerTick = mc.getSingleplayerServer() == null ? 0 : mc.getSingleplayerServer().getTickCount();
            sawRiposte = false;
            WeaponClass weapon = ClientCombat.heldWeapon(mc.player);
            if (weapon == null) return ol1v3.comparator.api.Checks.result(false, "no weapon class for " + mc.player.getMainHandItem());
            String a = arg.trim().toLowerCase(Locale.ROOT);
            if (a.equals("stab")) {
                ClientCombat.attack(mc.player, weapon, AttackType.STAB, 0);
            } else {
                ClientCombat.swing(mc.player, weapon, angleOf(a));
            }
            CombatState s = CombatHolder.of(mc.player);
            return ol1v3.comparator.api.Checks.result(s.phase == Phase.WINDUP || ClientCombat.buffering(), "client phase " + s.phase + " " + s.type + " " + s.angle + (ClientCombat.buffering() ? " (buffered)" : ""));
        });

        // java mouse_angle 120: as if the mouse just moved towards that clock angle (for the HUD)
        ol1v3.comparator.api.Checks.registerWithArgument("mouse_angle", arg -> {
            AngleTracker.force(Double.parseDouble(arg.trim()));
            return ol1v3.comparator.api.Checks.result(true, "angle " + AngleTracker.current());
        });

        // every clock angle maps to one a swing can have: the top wedge to the overhead, the bottom one to its edges
        ol1v3.comparator.api.Checks.register("angle_sectors", () -> {
            for (int raw = 0; raw < 360; raw++) {
                int a = Swing.clampAngle(raw);
                boolean ok = Swing.validAngle(a) && a % 5 == 0
                    && (raw >= 30 && raw <= 330 || a == 0)
                    && (!(raw > 150 && raw < 210) || a == 150 || a == 210);
                if (!ok) return ol1v3.comparator.api.Checks.result(false, raw + " -> " + a);
            }
            return ol1v3.comparator.api.Checks.result(true, "0..359 all in the sectors");
        });

        // java turn_caps on|off: the turn caps (server config; the client gets the same rules at once)
        ol1v3.comparator.api.Checks.registerWithArgument("turn_caps", arg -> {
            SkirmishConfig.common().turnCaps.set(arg.trim().equals("on"));
            TurnCap.setClient(TurnCap.fromConfig());
            return ol1v3.comparator.api.Checks.result(true, "turn caps " + arg.trim());
        });

        // java bounce_rule on|off: blades bouncing off blocks
        ol1v3.comparator.api.Checks.registerWithArgument("bounce_rule", arg -> {
            SkirmishConfig.common().bounceOffBlocks.set(arg.trim().equals("on"));
            TurnCap.setClient(TurnCap.fromConfig());
            return ol1v3.comparator.api.Checks.result(true, "bounce " + arg.trim());
        });

        // java turn 90 capped|free|any: turns the local player as the mouse would (one frame) and checks the cap applied
        ol1v3.comparator.api.Checks.registerWithArgument("turn", arg -> {
            String[] parts = arg.trim().split("\\s+");
            Minecraft mc = Minecraft.getInstance();
            double want = Double.parseDouble(parts[0]);
            float before = mc.player.getYRot();
            ol1v3.skirmish.client.TurnLimiter.mouseTurn(mc.player, want / 0.15, 0, mc.player::turn);
            float moved = mc.player.getYRot() - before;
            boolean capped = Math.abs(moved) < Math.abs(want) * 0.5;
            boolean expectCapped = parts.length > 1 && parts[1].equals("capped");
            boolean any = parts.length > 1 && parts[1].equals("any");
            return ol1v3.comparator.api.Checks.result(any || capped == expectCapped, "asked " + want + ", turned " + moved + " in " + CombatHolder.of(mc.player).phase);
        });

        // java state: prints the local player's combat state (always passes)
        ol1v3.comparator.api.Checks.register("state", () -> {
            CombatState c = CombatHolder.of(Minecraft.getInstance().player);
            CombatState sv = CombatHolder.of(serverPlayer());
            return ol1v3.comparator.api.Checks.result(true, "client " + c.phase + " " + c.tick + "/" + c.length + (c.bounced ? " bounced@" + c.bounceAt : "")
                + " | server " + sv.phase + " " + sv.tick + "/" + sv.length + (sv.bounced ? " bounced@" + sv.bounceAt : "") + " aim " + sv.aimYaw + " yaw " + Minecraft.getInstance().player.getYRot());
        });

        // java bounced yes|no: whether the player's swings bounced off a block since the last check (server)
        ol1v3.comparator.api.Checks.registerWithArgument("bounced", arg -> {
            CombatState s = CombatHolder.of(serverPlayer());
            int n = s.bounces;
            s.bounces = 0;
            boolean want = arg.trim().equals("yes");
            return ol1v3.comparator.api.Checks.result(arg.trim().equals("reset") || (n > 0) == want, n + " bounces");
        });

        // java sunk yes|no: whether the player's swings stuck in a target or in wood since the last check (server)
        ol1v3.comparator.api.Checks.registerWithArgument("sunk", arg -> {
            CombatState s = CombatHolder.of(serverPlayer());
            int n = s.sinks;
            s.sinks = 0;
            boolean want = arg.trim().equals("yes");
            return ol1v3.comparator.api.Checks.result(arg.trim().equals("reset") || (n > 0) == want, n + " sinks");
        });

        // java hurt_count minecraft:cow 1: how many of those near the player lost health
        ol1v3.comparator.api.Checks.registerWithArgument("hurt_count", arg -> {
            String[] parts = arg.trim().split("\\s+");
            LivingEntity player = serverPlayer();
            long n = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(16),
                e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(parts[0]) && e.getHealth() < e.getMaxHealth()).size();
            return ol1v3.comparator.api.Checks.result(n == Integer.parseInt(parts[1]), n + " hurt");
        });

        // java attack_click swing|mine: a left click at what the crosshair is on swings (taken by the combat) or mines
        ol1v3.comparator.api.Checks.registerWithArgument("attack_click", arg -> {
            Minecraft mc = Minecraft.getInstance();
            boolean swung = ClientCombat.onAttackClick(mc);
            boolean want = arg.trim().equals("swing");
            return ol1v3.comparator.api.Checks.result(swung == want, (swung ? "swung" : "left to vanilla") + " at " + mc.hitResult);
        });

        // java marks <n>: at least n impact marks are shown on the client
        ol1v3.comparator.api.Checks.registerWithArgument("marks", arg -> {
            java.util.List<String> marks = ol1v3.skirmish.client.ImpactMarks.describe();
            return ol1v3.comparator.api.Checks.result(marks.size() >= Integer.parseInt(arg.trim()), marks.size() + " marks: " + marks);
        });

        // java no_stab: the held weapon can't stab (the stab key does nothing, the scroll wheel stays the hotbar's)
        ol1v3.comparator.api.Checks.register("no_stab", () -> {
            Minecraft mc = Minecraft.getInstance();
            WeaponClass weapon = ClientCombat.heldWeapon(mc.player);
            if (weapon == null) return ol1v3.comparator.api.Checks.result(false, "no weapon");
            ClientCombat.stab(mc.player, weapon);
            boolean scrollTaken = ClientCombat.onScroll(mc, 1.0);
            CombatState s = CombatHolder.of(mc.player);
            return ol1v3.comparator.api.Checks.result(s.phase == Phase.IDLE && !scrollTaken && !weapon.canStab(),
                "phase " + s.phase + ", scroll taken " + scrollTaken);
        });

        // java impact_frame <n>: poses the local player's weapon as frame n of the server's last impact, one frame a
        // tick: 4 frames of the release up to the contact, then the recovery tick by tick
        ol1v3.comparator.api.Checks.registerWithArgument("impact_frame", arg -> {
            CombatState sv = CombatHolder.of(serverPlayer());
            int n = Integer.parseInt(arg.trim());
            if (sv.lastImpact == CombatState.IMPACT_NONE) return ol1v3.comparator.api.Checks.result(false, "no impact yet");
            if (n == 0) {
                lastImpact = new int[] {sv.type.ordinal(), sv.angle, sv.lastImpact, sv.impactLength};
                lastImpactAt = sv.lastImpactAt;
            }
            AttackType type = AttackType.values()[lastImpact[0]];
            if (n < 4) {
                DebugPose.set(Phase.RELEASE, type, lastImpact[1], lastImpactAt * (n + 1) / 4f);
            } else {
                DebugPose.set(Phase.RECOVERY, type, lastImpact[1], (n - 4) / (float) lastImpact[3]);
                DebugPose.bounceAt = lastImpactAt;
                DebugPose.impact = lastImpact[2];
                DebugPose.impactLength = lastImpact[3];
            }
            return ol1v3.comparator.api.Checks.result(true, "impact " + lastImpact[2] + " at " + lastImpactAt + " frame " + n);
        });

        // java debug_trace on|off: the server's spark trace of every swing
        ol1v3.comparator.api.Checks.registerWithArgument("debug_trace", arg -> {
            SkirmishConfig.common().debugTrace.set(arg.trim().equals("on"));
            return ol1v3.comparator.api.Checks.result(true, "trace " + arg.trim());
        });

        // java lag <ms>: pretend every player has this much more ping (for the lag compensation)
        ol1v3.comparator.api.Checks.registerWithArgument("lag", arg -> {
            SkirmishConfig.common().debugLatency.set(Integer.parseInt(arg.trim()));
            return ol1v3.comparator.api.Checks.result(true, "latency +" + arg.trim() + " ms");
        });
        // java step_aside <entity id> <dz>: the nearest such entity steps aside the tick before the player's release
        ol1v3.comparator.api.Checks.registerWithArgument("step_aside", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity e = nearest(p[0]);
            if (e == null) return ol1v3.comparator.api.Checks.result(false, "no " + p[0]);
            asideTarget = e;
            asideBy = Double.parseDouble(p[1]);
            if (!asideHook) {
                asideHook = true;
                net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.START_SERVER_TICK.register(server -> {
                    LivingEntity t = asideTarget;
                    if (t == null || !t.isAlive()) return;
                    LivingEntity pl = serverPlayer();
                    if (pl == null) return;
                    CombatState cs = CombatHolder.of(pl);
                    if (cs.phase == Phase.WINDUP && cs.tick >= cs.length - 2) {
                        t.teleportTo(t.getX(), t.getY(), t.getZ() + asideBy);
                        asideTarget = null;
                    }
                });
            }
            return ol1v3.comparator.api.Checks.result(true, "armed");
        });
        // java lag_comp <text>|none: the last swing traced back in time (contains the text), or none since reset
        ol1v3.comparator.api.Checks.registerWithArgument("lag_comp", arg -> {
            String last = ol1v3.skirmish.combat.LagCompensation.last;
            String a = arg.trim();
            if (a.equals("reset")) {
                ol1v3.skirmish.combat.LagCompensation.last = "";
                return ol1v3.comparator.api.Checks.result(true, "reset");
            }
            boolean ok = a.equals("none") ? last.isEmpty() : last.contains(a);
            return ol1v3.comparator.api.Checks.result(ok, last.isEmpty() ? "none" : last);
        });

        ol1v3.comparator.api.Checks.register("parry", () -> {
            Minecraft mc = Minecraft.getInstance();
            WeaponClass weapon = ClientCombat.heldWeapon(mc.player);
            if (weapon == null) return ol1v3.comparator.api.Checks.result(false, "no weapon");
            ClientCombat.parry(mc.player, weapon);
            CombatState s = CombatHolder.of(mc.player);
            return ol1v3.comparator.api.Checks.result(s.phase == Phase.PARRY, "client phase " + s.phase);
        });

        // java server_phase idle: the server's state for the player
        ol1v3.comparator.api.Checks.registerWithArgument("server_phase", arg -> {
            LivingEntity player = serverPlayer();
            Phase phase = CombatHolder.of(player).phase;
            return ol1v3.comparator.api.Checks.result(phase.name().equalsIgnoreCase(arg.trim()), "server phase " + phase);
        });

        // java strike <entity id> <head|torso|arm|leg|any> [reset]: the last strike that hurt something hit that part of
        // that entity ("strike reset" forgets it)
        ol1v3.comparator.api.Checks.registerWithArgument("strike", arg -> {
            String[] parts = arg.trim().split("\\s+");
            String last = ol1v3.skirmish.combat.Strikes.last;
            if (parts[0].equals("reset")) {
                ol1v3.skirmish.combat.Strikes.last = "";
                return ol1v3.comparator.api.Checks.result(true, "forgot " + last);
            }
            String[] got = last.split(" ");
            boolean ok = got.length >= 2 && got[0].equals(parts[0]) && (parts[1].equals("any") || got[1].equals(parts[1]));
            return ol1v3.comparator.api.Checks.result(ok, "last strike: " + (last.isEmpty() ? "none" : last)
                + (ok ? "" : " | trace " + ol1v3.skirmish.combat.SwingTrace.lastNotes));
        });

        // java tooltip <item id> <text>: the mod's tooltip line for the item contains the text
        ol1v3.comparator.api.Checks.registerWithArgument("tooltip", arg -> {
            String[] parts = arg.trim().split("\\s+", 2);
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(parts[0]));
            java.util.List<net.minecraft.network.chat.Component> lines = new java.util.ArrayList<>();
            lines.add(net.minecraft.network.chat.Component.literal("name"));
            ol1v3.skirmish.client.Tooltips.append(new net.minecraft.world.item.ItemStack(item), net.minecraft.world.item.Item.TooltipContext.EMPTY,
                net.minecraft.world.item.TooltipFlag.NORMAL, lines);
            String text = lines.size() > 1 ? lines.get(1).getString() : "(none)";
            return ol1v3.comparator.api.Checks.result(text.contains(parts[1]), parts[0] + ": " + text);
        });

        // java severed <entity id> <head|crushed|right_arm|left_arm|right_leg|left_leg|arm|leg|none>: what the nearest such
        // entity has lost, on the server and as the client draws it
        ol1v3.comparator.api.Checks.registerWithArgument("severed", arg -> {
            String[] parts = arg.trim().split("\\s+");
            LivingEntity target = nearest(parts[0]);
            if (target == null) return ol1v3.comparator.api.Checks.result(false, "no " + parts[0] + " near the player");
            int server = CombatHolder.of(target).severed;
            int client = ol1v3.skirmish.client.Wounds.severed(target.getId());
            int want = switch (parts[1]) {
                case "head" -> ol1v3.skirmish.body.Severing.HEAD;
                case "crushed" -> ol1v3.skirmish.body.Severing.HEAD_CRUSHED;
                case "right_arm" -> ol1v3.skirmish.body.Severing.RIGHT_ARM;
                case "left_arm" -> ol1v3.skirmish.body.Severing.LEFT_ARM;
                case "right_leg" -> ol1v3.skirmish.body.Severing.RIGHT_LEG;
                case "left_leg" -> ol1v3.skirmish.body.Severing.LEFT_LEG;
                case "arm" -> ol1v3.skirmish.body.Severing.RIGHT_ARM | ol1v3.skirmish.body.Severing.LEFT_ARM;
                case "leg" -> ol1v3.skirmish.body.Severing.LEGS;
                default -> 0;
            };
            boolean ok = want == 0 ? server == 0 && client == 0 : (server & want) != 0 && (client & want) != 0;
            return ol1v3.comparator.api.Checks.result(ok, "server " + server + ", client " + client + " (" + Strikes.last + ")");
        });

        // java gibs <n>: at least n severed parts lie about; java splats <n>: at least n blood splashes on blocks
        ol1v3.comparator.api.Checks.registerWithArgument("gibs", arg -> {
            int n = ol1v3.skirmish.client.Gibs.count();
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(arg.trim()), n + " severed parts");
        });
        ol1v3.comparator.api.Checks.registerWithArgument("splats", arg -> {
            int n = ol1v3.skirmish.client.ImpactMarks.splats();
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(arg.trim()), n + " blood splashes, " + ol1v3.skirmish.client.Wounds.hits + " hits seen");
        });

        // java chop_progress <x y z> <n>: chops counted on that block now (0: none, or forgotten)
        ol1v3.comparator.api.Checks.registerWithArgument("chop_progress", arg -> {
            String[] p = arg.trim().split("\\s+");
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            int n = ol1v3.skirmish.combat.Chopping.progress(serverPlayer().level(), pos);
            return ol1v3.comparator.api.Checks.result(n == Integer.parseInt(p[3]), n + " chops on " + pos.toShortString()
                + " (" + serverPlayer().level().getBlockState(pos).getBlock() + ")");
        });
        // java chop_age <ticks>: as if that long had passed since every chop
        ol1v3.comparator.api.Checks.registerWithArgument("chop_age", arg -> {
            ol1v3.skirmish.combat.Chopping.age(Integer.parseInt(arg.trim()));
            return ol1v3.comparator.api.Checks.result(true, "aged " + arg.trim());
        });
        // java chops <reset|n>: chops the player's swings made since the last reset
        ol1v3.comparator.api.Checks.registerWithArgument("chops", arg -> {
            CombatState s = CombatHolder.of(serverPlayer());
            int n = s.chops;
            if (arg.trim().equals("reset")) {
                s.chops = 0;
                return ol1v3.comparator.api.Checks.result(true, n + " chops before");
            }
            return ol1v3.comparator.api.Checks.result(n == Integer.parseInt(arg.trim()), n + " chops");
        });
        // java gash <x y z> <depth> <area>: the client shows a gash on that block at least that deep and that many texels
        ol1v3.comparator.api.Checks.registerWithArgument("gash", arg -> {
            String[] p = arg.trim().split("\\s+");
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            int d = ol1v3.skirmish.client.Gashes.depth(pos), a = ol1v3.skirmish.client.Gashes.area(pos);
            return ol1v3.comparator.api.Checks.result(d >= Integer.parseInt(p[3]) && a >= Integer.parseInt(p[4]), "depth " + d + ", " + a + " texels");
        });
        // java tier_windups: the wind-up of each tier for a sword's slash (from the config), for the report
        ol1v3.comparator.api.Checks.register("tier_windups", () -> {
            StringBuilder b = new StringBuilder();
            for (ol1v3.skirmish.fighter.Tier t : ol1v3.skirmish.fighter.Tier.values()) {
                b.append(t.getSerializedName()).append(' ').append(Math.max(4, Math.round(7 * t.windup()))).append(' ');
            }
            b.append("unarmed ").append(Math.round(ol1v3.skirmish.config.SkirmishConfig.common().mobWindup.get() * Math.max(1f, ol1v3.skirmish.fighter.Tier.FODDER.windup())));
            return ol1v3.comparator.api.Checks.result(true, b.toString().trim());
        });
        // java wood_mark x y z puncture|slash|none: which kind of cut the block shows (a stab's hole or a swing's gash)
        ol1v3.comparator.api.Checks.registerWithArgument("wood_mark", arg -> {
            String[] p = arg.trim().split("\\s+");
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            boolean hole = ol1v3.skirmish.client.Gashes.punctured(pos), slash = ol1v3.skirmish.client.Gashes.slashed(pos);
            boolean ok = switch (p[3]) {
                case "puncture" -> hole && !slash;
                case "slash" -> slash && !hole;
                default -> !hole && !slash;
            };
            return ol1v3.comparator.api.Checks.result(ok, "puncture " + hole + ", slash " + slash);
        });
        // java no_gash x y z: no gash on that block (on the client)
        ol1v3.comparator.api.Checks.registerWithArgument("no_gash", arg -> {
            String[] p = arg.trim().split("\\s+");
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            int a = ol1v3.skirmish.client.Gashes.area(pos);
            return ol1v3.comparator.api.Checks.result(a == 0, a + " texels");
        });
        // java held <mainhand id|empty>: what the player holds now (an axe worn out, a block felled into the hand...)
        ol1v3.comparator.api.Checks.registerWithArgument("damaged", arg -> {
            ItemStack stack = serverPlayer().getMainHandItem();
            int damage = stack.getDamageValue();
            return ol1v3.comparator.api.Checks.result(damage >= Integer.parseInt(arg.trim()), stack + " damage " + damage);
        });
        // java anchor mark|same <tolerance>|moved: the first-person blade's tip in the world, marked, then compared
        ol1v3.comparator.api.Checks.registerWithArgument("anchor", arg -> {
            String[] p = arg.trim().split("\\s+");
            net.minecraft.world.phys.Vec3 tip = drawnTip();
            if (tip == null) return ol1v3.comparator.api.Checks.result(false, "no weapon pose");
            if (p[0].equals("mark")) {
                anchorMark = tip;
                CombatState s = CombatHolder.of(Minecraft.getInstance().player);
                return ol1v3.comparator.api.Checks.result(s.stuck() || ol1v3.skirmish.client.HeldPose.anchorWeight(s, 0f) > 0, "tip " + tip
                    + ", phase " + s.phase + " tick " + s.tick + " stuck " + s.stuck());
            }
            double moved = anchorMark == null ? -1 : tip.distanceTo(anchorMark);
            boolean ok = p[0].equals("same") ? moved >= 0 && moved <= Double.parseDouble(p[1]) : moved > Double.parseDouble(p.length > 1 ? p[1] : "0.2");
            return ol1v3.comparator.api.Checks.result(ok, String.format(Locale.ROOT, "tip moved %.3f", moved));
        });

        // java shields reset | <stat> <min>: what shields, kicks and bashes did (blocks perfect breaks kicks bashes landed)
        ol1v3.comparator.api.Checks.registerWithArgument("shields", arg -> {
            String[] p = arg.trim().split("\\s+");
            String all = ol1v3.skirmish.combat.Shields.describe();
            if (p[0].equals("reset")) {
                ol1v3.skirmish.combat.Shields.resetStats();
                return ol1v3.comparator.api.Checks.result(true, all);
            }
            int n = switch (p[0]) {
                case "blocks" -> ol1v3.skirmish.combat.Shields.blocks;
                case "perfect" -> ol1v3.skirmish.combat.Shields.perfects;
                case "breaks" -> ol1v3.skirmish.combat.Shields.breaks;
                case "kicks" -> ol1v3.skirmish.combat.Shields.kicks;
                case "bashes" -> ol1v3.skirmish.combat.Shields.bashes;
                case "landed" -> ol1v3.skirmish.combat.Shields.kickHits;
                case "ripostes" -> ol1v3.skirmish.combat.Shields.ripostes;
                default -> -1;
            };
            boolean ok = p.length > 2 && p[2].equals("max") ? n <= Integer.parseInt(p[1]) : n >= Integer.parseInt(p[1]);
            return ol1v3.comparator.api.Checks.result(ok, all);
        });
        // java raise_shield <entity id> [lower]: the nearest such mob raises (or lowers) its shield
        ol1v3.comparator.api.Checks.registerWithArgument("raise_shield", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity e = nearest(p[0]);
            if (e == null) return ol1v3.comparator.api.Checks.result(false, "no " + p[0]);
            if (p.length > 1) {
                e.stopUsingItem();
                return ol1v3.comparator.api.Checks.result(true, "lowered");
            }
            boolean ok = ol1v3.skirmish.combat.Shields.raise(e);
            return ol1v3.comparator.api.Checks.result(ok, "raising " + ol1v3.skirmish.combat.Shields.raising(e) + " (offhand " + e.getOffhandItem()
                + ", down " + CombatHolder.of(e).shieldDown + ", using " + e.isUsingItem() + " " + e.getUseItem() + ", id " + e.getId() + ")");
        });
        // java shield_state <entity id|player> <raised|down|broken|up>: the shield of the nearest such entity (or the player)
        ol1v3.comparator.api.Checks.registerWithArgument("shield_state", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity e = p[0].equals("player") ? serverPlayer() : nearest(p[0]);
            if (e == null) return ol1v3.comparator.api.Checks.result(false, "no " + p[0]);
            CombatState cs = ol1v3.skirmish.combat.CombatHolder.of(e);
            boolean raised = ol1v3.skirmish.combat.Shields.raising(e);
            boolean ok = switch (p[1]) {
                case "raised" -> raised;
                case "down" -> !raised;
                case "broken" -> cs.shieldDown > 0;
                default -> cs.shieldDown <= 0;
            };
            return ol1v3.comparator.api.Checks.result(ok, "raising " + raised + " broken for " + cs.shieldDown + " stamina " + Math.round(cs.stamina)
                + " riposte " + cs.riposteTicks + " phase " + cs.phase + (cs.riposte ? " (riposte)" : ""));
        });
        // java attack_on_block: the next time a block opens the riposte window (shield still up), click attack once
        ol1v3.comparator.api.Checks.register("attack_on_block", () -> {
            attackOnBlock = true;
            if (!attackHook) {
                attackHook = true;
                net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                    if (!attackOnBlock || mc.player == null) return;
                    CombatState cs = ol1v3.skirmish.combat.CombatHolder.of(mc.player);
                    if (cs.riposteTicks > 0 && ol1v3.skirmish.combat.Shields.raising(mc.player)) {
                        attackOnBlock = false;
                        net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(mc.options.keyAttack.saveString()));
                    }
                });
            }
            return ol1v3.comparator.api.Checks.result(true, "armed");
        });
        // java move_pose kick|bash <lift 0-1> | off: every mob drawn frozen in a kick or a shield bash
        ol1v3.comparator.api.Checks.registerWithArgument("move_pose", arg -> {
            String[] p = arg.trim().split("\\s+");
            if (p[0].equals("off")) {
                ol1v3.skirmish.client.Moves.debugLift = null;
            } else {
                ol1v3.skirmish.client.Moves.debugBash = p[0].equals("bash");
                ol1v3.skirmish.client.Moves.debugLift = p.length > 1 ? Float.parseFloat(p[1]) : 1f;
            }
            return ol1v3.comparator.api.Checks.result(true, arg.trim());
        });
        // java riposting: the player's current attack is a riposte
        // java riposting: the player's attack went on as a riposte since the last "java swing" (watched on the server's
        // ticks: by the time the script looks, a busy server may have played the riposte out already)
        ol1v3.comparator.api.Checks.register("riposting", () -> {
            CombatState cs = ol1v3.skirmish.combat.CombatHolder.of(serverPlayer());
            return ol1v3.comparator.api.Checks.result(sawRiposte, (sawRiposte ? "riposted" : "no riposte") + "; now " + cs.phase + " riposte " + cs.riposte);
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getPlayerList().getPlayers().isEmpty()) return;
            CombatState cs = CombatHolder.of(server.getPlayerList().getPlayers().getFirst());
            if (cs.riposte && cs.phase.isAttack()) sawRiposte = true;
        });

        // java mounted reset | <couches|lance|dismounts> <min> [max]: mounted combat counts
        ol1v3.comparator.api.Checks.registerWithArgument("mounted", arg -> {
            String[] p = arg.trim().split("\\s+");
            if (p[0].equals("reset")) {
                ol1v3.skirmish.combat.Mounted.resetStats();
                return ol1v3.comparator.api.Checks.result(true, "reset");
            }
            int n = switch (p[0]) {
                case "couches" -> ol1v3.skirmish.combat.Mounted.couches;
                case "lance" -> ol1v3.skirmish.combat.Mounted.lanceHits;
                default -> ol1v3.skirmish.combat.Mounted.dismounts;
            };
            int min = Integer.parseInt(p[1]);
            int max = p.length > 2 ? Integer.parseInt(p[2]) : Integer.MAX_VALUE;
            return ol1v3.comparator.api.Checks.result(n >= min && n <= max, ol1v3.skirmish.combat.Mounted.describe());
        });
        // java couched yes|no: the player's lance is couched on the server right now
        ol1v3.comparator.api.Checks.registerWithArgument("couched", arg -> {
            LivingEntity p = serverPlayer();
            CombatState cs = CombatHolder.of(p);
            boolean on = cs.couch > 0 && cs.phase == Phase.RELEASE;
            return ol1v3.comparator.api.Checks.result(on == arg.trim().equals("yes"), "couch " + cs.couch + " phase " + cs.phase + " tick " + cs.tick + "/" + cs.length
                + ", speed " + String.format(Locale.ROOT, "%.1f", ol1v3.skirmish.combat.Mounted.velocity(p).horizontalDistance()) + " b/s, pitch " + p.getXRot() + " aim " + cs.aimPitch + " client pitch " + Minecraft.getInstance().player.getXRot() + ", riding " + p.getVehicle());
        });
        // java attack_near <entity id> <distance> <angle|stab>: swings (on the client) once that entity is this close
        ol1v3.comparator.api.Checks.registerWithArgument("attack_near", arg -> {
            String[] p = arg.trim().split("\\s+");
            nearType = p[0];
            nearDistance = Double.parseDouble(p[1]);
            nearAttack = p[2];
            if (!nearHook) {
                nearHook = true;
                net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                    if (nearAttack == null || mc.player == null || mc.level == null) return;
                    var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.parse(nearType));
                    for (var e : mc.level.entitiesForRendering()) {
                        if (e.getType() != type || e.distanceTo(mc.player) > nearDistance) continue;
                        WeaponClass weapon = ClientCombat.heldWeapon(mc.player);
                        if (weapon != null) {
                            if (nearAttack.equals("stab")) ClientCombat.attack(mc.player, weapon, AttackType.STAB, 0);
                            else ClientCombat.swing(mc.player, weapon, angleOf(nearAttack));
                        }
                        nearAttack = null;
                        break;
                    }
                });
            }
            return ol1v3.comparator.api.Checks.result(true, "armed");
        });
        // java momentum above|below <x>: the momentum multiplier of the last blow that landed
        ol1v3.comparator.api.Checks.registerWithArgument("momentum", arg -> {
            String[] p = arg.trim().split("\\s+");
            float x = ol1v3.skirmish.combat.Mounted.lastBonus, want = Float.parseFloat(p[1]);
            return ol1v3.comparator.api.Checks.result(p[0].equals("above") ? x > want : x < want, ol1v3.skirmish.combat.Mounted.describe());
        });
        // java multiplier_above|multiplier_below <x>: the last strike's damage multiplier
        ol1v3.comparator.api.Checks.registerWithArgument("multiplier_above", arg -> multiplier(arg, true));
        ol1v3.comparator.api.Checks.registerWithArgument("multiplier_below", arg -> multiplier(arg, false));

        // java throws reset | <thrown|hits|head|stuck|bounces> <min> [max]: thrown weapon counts
        ol1v3.comparator.api.Checks.registerWithArgument("throws", arg -> {
            String[] p = arg.trim().split("\\s+");
            String all = ol1v3.skirmish.throwing.ThrownWeapon.describe();
            if (p[0].equals("reset")) {
                ol1v3.skirmish.throwing.ThrownWeapon.resetStats();
                return ol1v3.comparator.api.Checks.result(true, all);
            }
            int n = switch (p[0]) {
                case "thrown" -> ol1v3.skirmish.throwing.ThrownWeapon.thrown;
                case "hits" -> ol1v3.skirmish.throwing.ThrownWeapon.hits;
                case "head" -> ol1v3.skirmish.throwing.ThrownWeapon.headHits;
                case "stuck" -> ol1v3.skirmish.throwing.ThrownWeapon.sticks;
                case "bounces" -> ol1v3.skirmish.throwing.ThrownWeapon.bounces;
                case "bodies" -> ol1v3.skirmish.throwing.ThrownWeapon.inBodies;
                case "pulled" -> ol1v3.skirmish.throwing.ThrownWeapon.pulled;
                case "fell" -> ol1v3.skirmish.throwing.ThrownWeapon.fellOut;
                case "parried" -> ol1v3.skirmish.throwing.ThrownWeapon.parried;
                case "dodged" -> ol1v3.skirmish.throwing.ThrownWeapon.dodged;
                default -> -1;
            };
            boolean ok = n >= Integer.parseInt(p[1]) && (p.length < 3 || n <= Integer.parseInt(p[2]));
            return ol1v3.comparator.api.Checks.result(ok, all);
        });
        // java thrown_weapons <flying|stuck|lying|any> <min> [max]: thrown weapons near the player in that state
        ol1v3.comparator.api.Checks.registerWithArgument("thrown_weapons", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity player = serverPlayer();
            var all = player.level().getEntitiesOfClass(ol1v3.skirmish.throwing.ThrownWeapon.class, player.getBoundingBox().inflate(32));
            StringBuilder out = new StringBuilder();
            int n = 0;
            for (var t : all) {
                String mode = switch (t.mode()) {
                    case ol1v3.skirmish.throwing.ThrownWeapon.STUCK -> "stuck";
                    case ol1v3.skirmish.throwing.ThrownWeapon.LYING -> "lying";
                    case ol1v3.skirmish.throwing.ThrownWeapon.BODY -> "body";
                    default -> "flying";
                };
                out.append(BuiltInRegistries.ITEM.getKey(t.item().getItem()).getPath()).append(' ').append(mode)
                    .append(String.format(Locale.ROOT, " %.1f %.1f %.1f; ", t.getX(), t.getY(), t.getZ()));
                if (p[0].equals("any") || p[0].equals(mode)) n++;
            }
            boolean ok = n >= Integer.parseInt(p[1]) && (p.length < 3 || n <= Integer.parseInt(p[2]));
            return ol1v3.comparator.api.Checks.result(ok, n + " " + p[0] + ": " + out);
        });
        // java thrown_roundtrip <n>: at least n thrown weapons near the player, each saved and loaded again (as a world
        // reload does) keeps its item (enchantments, wear), its state and, in a body, its place
        ol1v3.comparator.api.Checks.registerWithArgument("thrown_roundtrip", arg -> {
            LivingEntity player = serverPlayer();
            var level = (net.minecraft.server.level.ServerLevel) player.level();
            var all = level.getEntitiesOfClass(ol1v3.skirmish.throwing.ThrownWeapon.class, player.getBoundingBox().inflate(32));
            StringBuilder out = new StringBuilder();
            boolean ok = all.size() >= Integer.parseInt(arg.trim());
            for (var t : all) {
                var collector = new net.minecraft.util.ProblemReporter.Collector();
                var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(collector, level.registryAccess());
                t.saveWithoutId(output);
                var copy = new ol1v3.skirmish.throwing.ThrownWeapon(ol1v3.skirmish.registry.ModEntities.THROWN_WEAPON, level);
                copy.load(net.minecraft.world.level.storage.TagValueInput.create(collector, level.registryAccess(), output.buildResult()));
                boolean same = ItemStack.matches(t.item(), copy.item()) && t.mode() == copy.mode();
                ok &= same;
                out.append(t.item().getItem()).append(t.item().getComponents().has(net.minecraft.core.component.DataComponents.ENCHANTMENTS)
                    && !t.item().getEnchantments().isEmpty() ? " enchanted" : "").append(" wear ").append(t.item().getDamageValue())
                    .append(" mode ").append(t.mode()).append(same ? " kept; " : " CHANGED to " + copy.item() + " mode " + copy.mode() + "; ");
            }
            return ol1v3.comparator.api.Checks.result(ok, all.size() + ": " + out);
        });
        // java guard_incoming parry|dodge <distance>: parries (or dodges) once a thrown weapon flies at the player this close
        ol1v3.comparator.api.Checks.registerWithArgument("guard_incoming", arg -> {
            String[] p = arg.trim().split("\\s+");
            incomingAction = p[0];
            incomingDistance = Double.parseDouble(p[1]);
            if (!incomingHook) {
                incomingHook = true;
                net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc -> {
                    if (incomingAction == null || mc.player == null || mc.level == null) return;
                    for (var e : mc.level.entitiesForRendering()) {
                        if (!(e instanceof ol1v3.skirmish.throwing.ThrownWeapon w) || w.mode() != ol1v3.skirmish.throwing.ThrownWeapon.FLYING) continue;
                        if (w.getOwner() == mc.player || w.distanceTo(mc.player) > incomingDistance) continue;
                        if (incomingAction.equals("dodge")) {
                            ClientCombat.dodge(mc.player);
                        } else {
                            WeaponClass weapon = ClientCombat.heldWeapon(mc.player);
                            if (weapon != null) ClientCombat.parry(mc.player, weapon);
                        }
                        incomingAction = null;
                        break;
                    }
                });
            }
            return ol1v3.comparator.api.Checks.result(true, "armed");
        });
        // java freeze_hold on|off: held mob throws stay held
        ol1v3.comparator.api.Checks.registerWithArgument("freeze_hold", arg -> {
            ol1v3.skirmish.throwing.Throws.debugFreezeHold = arg.trim().equals("on");
            return ol1v3.comparator.api.Checks.result(true, arg.trim());
        });
        // java throw_hold <entity id>: the nearest such mob is holding a throw drawn back (its tell)
        ol1v3.comparator.api.Checks.registerWithArgument("throw_hold", arg -> {
            LivingEntity e = nearest(arg.trim());
            if (e == null) return ol1v3.comparator.api.Checks.result(false, "none");
            CombatState cs = CombatHolder.of(e);
            return ol1v3.comparator.api.Checks.result(cs.throwing >= 0, "throwing " + cs.throwing + " hold " + cs.throwHold + ", holding " + e.getMainHandItem());
        });
        // java holding <item id|empty>: the player's main hand
        ol1v3.comparator.api.Checks.registerWithArgument("holding", arg -> {
            ItemStack held = serverPlayer().getMainHandItem();
            String id = held.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
            return ol1v3.comparator.api.Checks.result(id.equals(arg.trim()), "holding " + id);
        });
        // java inventory_has <item id> <count>
        ol1v3.comparator.api.Checks.registerWithArgument("inventory_has", arg -> {
            String[] p = arg.trim().split("\\s+");
            var inv = ((net.minecraft.world.entity.player.Player) serverPlayer()).getInventory();
            int n = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && BuiltInRegistries.ITEM.getKey(st.getItem()).toString().equals(p[0])) n += st.getCount();
            }
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(p[1]), n + " " + p[0]);
        });
        // java chambers reset | <min> [mobs <min>]: chambers so far (all, and by fighters)
        ol1v3.comparator.api.Checks.registerWithArgument("chambers", arg -> {
            String[] p = arg.trim().split("\\s+");
            String all = "chambers " + ol1v3.skirmish.combat.Chambers.count + " by mobs " + ol1v3.skirmish.combat.Chambers.byMobs + ": " + ol1v3.skirmish.combat.Chambers.last;
            if (p[0].equals("reset")) {
                ol1v3.skirmish.combat.Chambers.reset();
                return ol1v3.comparator.api.Checks.result(true, all);
            }
            boolean ok = ol1v3.skirmish.combat.Chambers.count >= Integer.parseInt(p[0]);
            if (p.length > 2) ok &= ol1v3.skirmish.combat.Chambers.byMobs >= Integer.parseInt(p[2]);
            if (p.length > 1 && p[1].equals("max")) ok = ol1v3.skirmish.combat.Chambers.count <= Integer.parseInt(p[0]);
            return ol1v3.comparator.api.Checks.result(ok, all);
        });
        // java mob_chambers always|normal: fighters that can chamber always do
        ol1v3.comparator.api.Checks.registerWithArgument("mob_chambers", arg -> {
            ol1v3.skirmish.combat.Chambers.always = arg.trim().equals("always");
            return ol1v3.comparator.api.Checks.result(true, arg.trim());
        });
        // java force_attack <entity id> <angle|stab>: the nearest such mob starts that attack at the player
        ol1v3.comparator.api.Checks.registerWithArgument("force_attack", arg -> {
            String[] p = arg.trim().split("\\s+");
            // on the server thread, between its ticks
            String result = Minecraft.getInstance().getSingleplayerServer().submit(() -> startMobAttack(p[0], p[1])).join();
            return ol1v3.comparator.api.Checks.result(!result.startsWith("no "), result);
        });
        // java force_feint <entity>: the nearest one's wind-up is feinted
        ol1v3.comparator.api.Checks.registerWithArgument("force_feint", arg -> {
            String result = Minecraft.getInstance().getSingleplayerServer().submit(() -> {
                LivingEntity e = nearest(arg.trim());
                if (e == null) return "no " + arg.trim();
                CombatState cs = CombatHolder.of(e);
                if (!cs.canFeint()) return "no feint from " + cs.phase;
                cs.feint();
                ol1v3.skirmish.combat.ServerCombat.broadcast(e, cs, false);
                return "feinted";
            }).join();
            return ol1v3.comparator.api.Checks.result(!result.startsWith("no "), result);
        });
        // java force_move <entity> kick|throw: the nearest one kicks (bashes with a shield up) or throws its weapon
        ol1v3.comparator.api.Checks.registerWithArgument("force_move", arg -> {
            String[] p = arg.trim().split("\\s+");
            String result = Minecraft.getInstance().getSingleplayerServer().submit(() -> {
                LivingEntity e = nearest(p[0]);
                if (e == null) return "no " + p[0];
                CombatState cs = CombatHolder.of(e);
                cs.targetId = serverPlayer().getId();
                if (e instanceof net.minecraft.world.entity.Mob mob) mob.setAggressive(true);
                boolean ok = p[1].equals("throw") ? ol1v3.skirmish.throwing.Throws.start(e, cs, 0) : ol1v3.skirmish.combat.Kicks.start(e, cs);
                return ok ? p[1] + " started" : "no " + p[1] + " from " + cs.phase;
            }).join();
            return ol1v3.comparator.api.Checks.result(!result.startsWith("no "), result);
        });
        // java server_since_swing <ticks>: holds the script until the integrated server is that many ticks past the last
        // "java swing". Script waits count client ticks and a busy machine lets the server fall behind them, so a check
        // after "wait 20" could look before the swing had landed on the server. Put a client wait first (the client's
        // own swing has to play out too: it doesn't tick while this holds).
        ol1v3.comparator.api.Checks.registerWithArgument("server_since_swing", arg -> {
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            int target = swingServerTick + Integer.parseInt(arg.trim());
            int behind = target - server.getTickCount();
            long deadline = System.currentTimeMillis() + 30000;
            while (server.getTickCount() < target && System.currentTimeMillis() < deadline) {
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    break;
                }
            }
            return ol1v3.comparator.api.Checks.result(server.getTickCount() >= target,
                "server " + (server.getTickCount() - swingServerTick) + " ticks past the swing" + (behind > 0 ? " (waited for " + behind + ")" : ""));
        });
        // java force_attack_on_swing <entity id> <stab|angle> <offset>: when the server next starts the player's attack,
        // the nearest such mob attacks too, on the server's own tick: offset > 0 as if it had started that many ticks
        // before the player, offset < 0 that many ticks after (no race between the script's client ticks and the server)
        ol1v3.comparator.api.Checks.registerWithArgument("force_attack_on_swing", arg -> {
            String[] p = arg.trim().split("\\s+");
            onSwingMob = p[0];
            onSwingAttack = p[1];
            onSwingOffset = Integer.parseInt(p[2]);
            onSwingDelay = -1;
            if (!onSwingHook) {
                onSwingHook = true;
                net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
                    if (onSwingMob == null || server.getPlayerList().getPlayers().isEmpty()) return;
                    CombatState ps = CombatHolder.of(server.getPlayerList().getPlayers().getFirst());
                    if (onSwingDelay < 0) {
                        if (!ps.phase.isAttack()) return;
                        onSwingDelay = Math.max(0, -onSwingOffset);
                    }
                    if (onSwingDelay-- > 0) return;
                    String result = startMobAttack(onSwingMob, onSwingAttack);
                    LivingEntity e = nearest(onSwingMob);
                    if (e != null && onSwingOffset > 0) {
                        CombatState cs = CombatHolder.of(e);
                        int ahead = Math.min(onSwingOffset, cs.length - 1);
                        cs.tick += ahead;
                        cs.attackTicks += ahead;
                        ol1v3.skirmish.combat.ServerCombat.broadcast(e, cs, true);
                    }
                    Skirmish.LOG.info("[playtest] forced on swing: {} (player {} {} ticks in)", result, ps.phase, ps.attackTicks);
                    onSwingMob = null;
                });
            }
            return ol1v3.comparator.api.Checks.result(true, "armed: " + arg.trim());
        });
        // java two_handed reset|refused <min>: off-hand uses refused by the two-handed lock (both sides)
        ol1v3.comparator.api.Checks.registerWithArgument("two_handed", arg -> {
            String[] p = arg.trim().split("\\s+");
            int n = ol1v3.skirmish.combat.TwoHanded.refused;
            if (p[0].equals("reset")) {
                ol1v3.skirmish.combat.TwoHanded.refused = 0;
                return ol1v3.comparator.api.Checks.result(true, n + " refused");
            }
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(p[1]), n + " refused");
        });
        // java offhand_count <item id> <n>: the player's off hand holds exactly n of that item (server)
        ol1v3.comparator.api.Checks.registerWithArgument("offhand_count", arg -> {
            String[] p = arg.trim().split("\\s+");
            ItemStack off = serverPlayer().getOffhandItem();
            String id = off.isEmpty() ? "empty" : BuiltInRegistries.ITEM.getKey(off.getItem()).toString();
            return ol1v3.comparator.api.Checks.result(id.equals(p[0]) && off.getCount() == Integer.parseInt(p[1]), off.getCount() + " " + id);
        });
        // java using_item yes|no: whether the player is using an item (server), and which
        ol1v3.comparator.api.Checks.registerWithArgument("using_item", arg -> {
            LivingEntity pl = serverPlayer();
            return ol1v3.comparator.api.Checks.result(pl.isUsingItem() == arg.trim().equals("yes"), "using " + pl.isUsingItem() + " " + pl.getUseItem());
        });
        // java mob_raise_refused <entity id>: the nearest such mob tries to raise its shield and can't
        ol1v3.comparator.api.Checks.registerWithArgument("mob_raise_refused", arg -> {
            LivingEntity e = nearest(arg.trim());
            if (e == null) return ol1v3.comparator.api.Checks.result(false, "no " + arg.trim());
            String result = Minecraft.getInstance().getSingleplayerServer().submit(() -> {
                ol1v3.skirmish.combat.Shields.raise(e);
                e.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
                return e.isUsingItem() ? "raised " + e.getUseItem() : "refused";
            }).join();
            return ol1v3.comparator.api.Checks.result(result.equals("refused"), result + " (offhand " + e.getOffhandItem() + ")");
        });
        // java mob_stance <entity id> parry|stagger|idle: the nearest such mob takes that phase now
        ol1v3.comparator.api.Checks.registerWithArgument("mob_stance", arg -> {
            String[] p = arg.trim().split("\\s+");
            MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
            String r = server.submit(() -> mobStance(p[0], p[1])).join();
            return ol1v3.comparator.api.Checks.result(!r.startsWith("no "), r);
        });

        // java mob_phase <entity id> <phase>: the nearest such mob's server phase
        ol1v3.comparator.api.Checks.registerWithArgument("mob_phase", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity e = nearest(p[0]);
            if (e == null) return ol1v3.comparator.api.Checks.result(false, "no " + p[0]);
            Phase phase = CombatHolder.of(e).phase;
            return ol1v3.comparator.api.Checks.result(phase.name().equalsIgnoreCase(p[1]), p[0] + " " + phase);
        });
        // java buffered <min>: attacks clicked early and thrown at their moment
        ol1v3.comparator.api.Checks.registerWithArgument("buffered", arg -> {
            int n = ClientCombat.bufferedThrown;
            CombatState cs = CombatHolder.of(Minecraft.getInstance().player);
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(arg.trim()), "thrown " + n + ", client " + cs.phase + " " + cs.type + " " + cs.angle);
        });
        // java fighter_class <entity id> <class path>: the nearest such entity is a fighter of that class
        ol1v3.comparator.api.Checks.registerWithArgument("fighter_class", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity e = nearest(p[0]);
            if (!(e instanceof net.minecraft.world.entity.Mob mob)) return ol1v3.comparator.api.Checks.result(false, "no " + p[0]);
            var data = ol1v3.skirmish.fighter.Fighters.data(mob);
            String id = data == null ? "none" : data.id().getPath();
            return ol1v3.comparator.api.Checks.result(id.equals(p[1]), id + " holding " + mob.getMainHandItem());
        });
        // java fighters reset | <stat> <min>: what fighters did (attacks guards parries feints morphs dodges combos ripostes holds)
        ol1v3.comparator.api.Checks.registerWithArgument("fighters", arg -> {
            String[] p = arg.trim().split("\\s+");
            String all = ol1v3.skirmish.fighter.FighterStats.describe();
            if (p[0].equals("reset")) {
                ol1v3.skirmish.fighter.FighterStats.reset();
                return ol1v3.comparator.api.Checks.result(true, all);
            }
            int n = 0;
            for (String kind : p[0].split("\\+")) n += ol1v3.skirmish.fighter.FighterStats.get(kind); // guards+parries: the sum
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(p[1]), all);
        });
        // java fighter_count <entity id> <min>: of those near the player, at least that many are fighters
        ol1v3.comparator.api.Checks.registerWithArgument("fighter_count", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity player = serverPlayer();
            var all = player.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, player.getBoundingBox().inflate(32),
                e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(p[0]));
            java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
            int n = 0;
            for (var mob : all) {
                var data = ol1v3.skirmish.fighter.Fighters.data(mob);
                kinds.merge(data == null ? "plain" : data.id().getPath(), 1, Integer::sum);
                if (data != null) n++;
            }
            return ol1v3.comparator.api.Checks.result(n >= Integer.parseInt(p[1]), n + " of " + all.size() + ": " + kinds);
        });
        // java squad <min size> <max tokens> <min spread>: the squad after the player: big enough, at most that many
        // swinging at once, and its places at least that many degrees apart (polearms behind count apart)
        ol1v3.comparator.api.Checks.registerWithArgument("squad", arg -> {
            String[] p = arg.trim().split("\\s+");
            LivingEntity player = serverPlayer();
            ol1v3.skirmish.fighter.Squad squad = null;
            for (var sq : ol1v3.skirmish.fighter.Squad.all()) if (sq.target == player) squad = sq;
            if (squad == null) return ol1v3.comparator.api.Checks.result(false, "no squad");
            int size = squad.size(), tokens = squad.tokensOut();
            float spread = 360f;
            StringBuilder places = new StringBuilder();
            var members = squad.members();
            for (int i = 0; i < members.size(); i++) {
                var a = members.get(i);
                places.append(String.format(Locale.ROOT, " %s@%.0f/%.1f%s", a.goal.doing(), net.minecraft.util.Mth.wrapDegrees(a.bearing - player.getYHeadRot()), a.radius, a.token ? "*" : ""));
                for (int j = i + 1; j < members.size(); j++) {
                    var b = members.get(j);
                    if (Math.abs(a.radius - b.radius) > 0.6f) continue;
                    spread = Math.min(spread, Math.abs(net.minecraft.util.Mth.wrapDegrees(a.bearing - b.bearing)));
                }
            }
            boolean ok = size >= Integer.parseInt(p[0]) && tokens <= Integer.parseInt(p[1]) && spread >= Float.parseFloat(p[2]);
            return ol1v3.comparator.api.Checks.result(ok, String.format(Locale.ROOT, "%d fighters, %d swinging, closest %.0f deg:%s", size, tokens, spread, places));
        });
        // java fighter_state <entity id>: the nearest such fighter's inner state (always passes, for the log)
        ol1v3.comparator.api.Checks.registerWithArgument("fighter_state", arg -> {
            LivingEntity e = nearest(arg.trim());
            StringBuilder out = new StringBuilder();
            if (e instanceof net.minecraft.world.entity.Mob mob) {
                for (var g : ((ol1v3.skirmish.mixin.MobAccessor) mob).skirmish$goals().getAvailableGoals()) {
                    out.append(g.getPriority()).append(':').append(g.getGoal().getClass().getSimpleName()).append(g.isRunning() ? "* " : " ");
                    if (g.getGoal() instanceof ol1v3.skirmish.fighter.FighterGoal f) out.append('[').append(f.explain()).append("] ");
                }
                out.append(" mobTarget=").append(mob.getTarget());
            }
            return ol1v3.comparator.api.Checks.result(true, out.toString());
        });
        // java debug_fighters on|off
        ol1v3.comparator.api.Checks.registerWithArgument("debug_fighters", arg -> {
            SkirmishConfig.common().debugFighters.set(arg.trim().equals("on"));
            return ol1v3.comparator.api.Checks.result(true, "debug fighters " + arg.trim());
        });
        // java ai_skill <x>
        ol1v3.comparator.api.Checks.registerWithArgument("ai_skill", arg -> {
            SkirmishConfig.common().aiSkill.set((double) Float.parseFloat(arg.trim()));
            return ol1v3.comparator.api.Checks.result(true, "ai skill " + arg.trim());
        });

        // java hurt <entity id> <yes|no>: whether the nearest such entity to the player lost health
        ol1v3.comparator.api.Checks.registerWithArgument("hurt", arg -> {
            String[] parts = arg.trim().split("\\s+");
            LivingEntity target = nearest(parts[0]);
            if (target == null) return ol1v3.comparator.api.Checks.result(false, "no " + parts[0] + " near the player");
            boolean hurt = target.getHealth() < target.getMaxHealth();
            boolean want = parts.length < 2 || parts[1].equals("yes");
            return ol1v3.comparator.api.Checks.result(hurt == want, parts[0] + " health " + target.getHealth() + "/" + target.getMaxHealth());
        });

        // java stamina_below 100: the client's stamina mirror after spending
        ol1v3.comparator.api.Checks.registerWithArgument("stamina_below", arg -> {
            float stamina = ClientCombat.stamina;
            return ol1v3.comparator.api.Checks.result(stamina < Float.parseFloat(arg.trim()), "stamina " + stamina);
        });

        // java pose 90 RELEASE 0.4 | java pose stab RELEASE 0.4 | java pose off: freezes the local player's weapon pose
        ol1v3.comparator.api.Checks.registerWithArgument("pose", arg -> {
            String[] parts = arg.trim().split("\\s+");
            if (parts[0].equals("off")) {
                DebugPose.off();
                return ol1v3.comparator.api.Checks.result(true, "pose released");
            }
            Phase phase = Phase.valueOf(parts[1].toUpperCase(Locale.ROOT));
            float p = Float.parseFloat(parts[2]);
            if (parts[0].equalsIgnoreCase("stab")) {
                DebugPose.set(phase, AttackType.STAB, 0, p);
            } else {
                int angle = Swing.clampAngle(angleOf(parts[0].toLowerCase(Locale.ROOT)));
                DebugPose.set(phase, Swing.category(angle), angle, p);
            }
            // a fourth argument: a bounce's recovery, the release having hit a block at that point
            if (parts.length > 3) DebugPose.bounceAt = Float.parseFloat(parts[3]);
            // a fifth: "sink" for a blade stuck in what it hit
            if (parts.length > 4) DebugPose.impact = parts[4].equals("sink") ? CombatState.IMPACT_SINK : CombatState.IMPACT_BOUNCE;
            return ol1v3.comparator.api.Checks.result(true, "pose " + arg.trim());
        });
    }

    private static int[] lastImpact = {0, 90, 1, 13};
    private static float lastImpactAt = -1;

    private static int angleOf(String a) {
        return switch (a) {
            case "overhead" -> 0;
            case "right" -> 90;
            case "left" -> 270;
            case "underhand" -> 150;
            default -> Integer.parseInt(a);
        };
    }

    private static net.minecraft.world.phys.Vec3 anchorMark;

    /** Where the first-person weapon's tip is drawn, in the world (as FirstPersonAnimation poses it). */
    private static net.minecraft.world.phys.Vec3 drawnTip() {
        Minecraft mc = Minecraft.getInstance();
        WeaponClass weapon = ClientCombat.heldWeapon(mc.player);
        if (weapon == null) return null;
        CombatState s = CombatHolder.of(mc.player);
        ol1v3.skirmish.client.HeldPose rest = ol1v3.skirmish.client.HeldPose.cocked(AttackType.STAB, 0, weapon.reach());
        ol1v3.skirmish.client.HeldPose pose = ol1v3.skirmish.client.HeldPose.anchored(s, 0f, rest, weapon.reach(), null,
            mc.player.getViewYRot(1f), mc.player.getViewXRot(1f), false);
        if (pose == null) return null;
        var basis = Swing.basis(mc.player.getViewYRot(1f), mc.player.getViewXRot(1f));
        return Swing.toWorld(mc.player.getEyePosition(1f), basis, pose.pose().tip());
    }

    private static String incomingAction;
    private static double incomingDistance;
    private static boolean incomingHook;
    private static LivingEntity asideTarget;
    private static double asideBy;
    private static boolean asideHook;
    private static String nearType, nearAttack;
    private static double nearDistance;
    private static boolean nearHook;

    private static ol1v3.comparator.api.Checks.Result multiplier(String arg, boolean above) {
        String last = ol1v3.skirmish.combat.Strikes.last;
        String[] got = last.split(" ");
        float x = got.length > 2 && got[2].startsWith("x") ? Float.parseFloat(got[2].substring(1)) : Float.NaN;
        float want = Float.parseFloat(arg.trim());
        return ol1v3.comparator.api.Checks.result(above ? x > want : x < want, "last strike: " + last);
    }

    private static int swingServerTick;
    private static volatile boolean sawRiposte;
    private static String onSwingMob, onSwingAttack;
    private static int onSwingOffset, onSwingDelay;
    private static boolean onSwingHook;

    /** Server thread: the nearest such mob starts an attack at the player. */
    /** java mob_stance <entity> parry|stagger|idle: puts the nearest such mob in that phase now (server thread). */
    private static String mobStance(String type, String stance) {
        LivingEntity e = nearest(type);
        if (e == null) return "no " + type;
        WeaponClass w = WeaponClasses.of(e.level(), e.getMainHandItem());
        CombatState cs = CombatHolder.of(e);
        cs.reset();
        switch (stance) {
            case "parry" -> {
                if (w == null) return "no weapon class for " + e.getMainHandItem();
                cs.startParry(w);
            }
            case "stagger" -> cs.stagger(20);
            default -> {
            }
        }
        ol1v3.skirmish.combat.ServerCombat.broadcast(e, cs, true);
        return type + " " + cs.phase + " for " + cs.length;
    }

    private static String startMobAttack(String type, String attack) {
        LivingEntity e = nearest(type);
        if (e == null) return "no " + type;
        WeaponClass w = WeaponClasses.of(e.level(), e.getMainHandItem());
        if (w == null) return "no weapon class for " + e.getMainHandItem();
        CombatState cs = CombatHolder.of(e);
        cs.ensureStamina();
        boolean stab = attack.equals("stab");
        int angle = stab ? 0 : ol1v3.skirmish.combat.Swing.clampAngle(Integer.parseInt(attack));
        cs.reset();
        cs.startAttack(w, stab ? AttackType.STAB : ol1v3.skirmish.combat.Swing.category(angle), angle);
        cs.targetId = serverPlayer().getId();
        // as a fighter on a target is (a vindicator draws its weapon only then)
        if (e instanceof net.minecraft.world.entity.Mob mob) mob.setAggressive(true);
        // a fighter's wind-up as its tier makes it
        if (e instanceof net.minecraft.world.entity.Mob mob && ol1v3.skirmish.fighter.Fighters.classOf(mob) != null) {
            cs.length = Math.max(4, Math.round(cs.length * ol1v3.skirmish.fighter.Fighters.classOf(mob).tier().windup()));
        }
        ol1v3.skirmish.combat.ServerCombat.broadcast(e, cs, true);
        return type + " " + cs.type + " " + cs.angle + " windup " + cs.length;
    }

    private static LivingEntity serverPlayer() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static LivingEntity nearest(String type) {
        LivingEntity player = serverPlayer();
        ServerLevel level = (ServerLevel) player.level();
        List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(16),
            e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().equals(type));
        return found.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
    }
}
