package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
import ol1v3.skirmish.combat.Swing;
import ol1v3.skirmish.config.SkirmishConfig;
import ol1v3.skirmish.weapon.WeaponClass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The only combat HUD: small marks by the crosshair. A white clock hand pointing where your next swing comes from
 * (gold while a riposte is ready), brackets while parrying, red hands pointing where an attack aimed at you comes from,
 * and a thin stamina bar under the crosshair while stamina isn't full.
 */
public final class CombatHud {
    private static final int WHITE = 0xE6FFFFFF;
    private static final int DIM = 0x80FFFFFF;
    private static final int GOLD = 0xF0FFC845;
    private static final int RED = 0xFF000000 | 0xE03A2E;

    private CombatHud() {
    }

    /** Where the HUD was last drawn round (GUI pixels), for the playtests. */
    public static final int[] lastCenter = new int[2];

    public static void extract(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.isSpectator()) return;
        // in third person only with a camera mod that keeps a crosshair (Shoulder Surfing): drawn where it draws it
        boolean camera = CrosshairAim.active();
        if (!mc.options.getCameraType().isFirstPerson() && !camera) return;
        SkirmishConfig.Client config = SkirmishConfig.client();
        float[] off = camera ? CrosshairAim.screenOffset() : new float[2];
        int cx = g.guiWidth() / 2 + Math.round(off[0]);
        int cy = g.guiHeight() / 2 + Math.round(off[1]);
        lastCenter[0] = cx;
        lastCenter[1] = cy;
        CombatState s = CombatHolder.of(player);
        WeaponClass weapon = ClientCombat.heldWeapon(player);

        if (config.showIndicator.get()) {
            if (weapon != null) {
                boolean attacking = s.phase.isAttack();
                int color = s.riposteTicks > 0 ? GOLD : (attacking || AngleTracker.isFresh()) ? WHITE : DIM;
                if (s.phase == Phase.PARRY) {
                    g.fill(cx - 10, cy - 3, cx - 9, cy + 4, WHITE);
                    g.fill(cx + 9, cy - 3, cx + 10, cy + 4, WHITE);
                } else if (s.phase != Phase.STAGGER) {
                    if (attacking && s.type == AttackType.STAB) {
                        stabMark(g, cx, cy, 6, color, 1);
                    } else {
                        hand(g, cx, cy, attacking ? s.angle : AngleTracker.current(), 4.5, 10.5, color, 1);
                    }
                }
            }
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof LivingEntity attacker) || attacker == player || attacker.distanceToSqr(player) > 100) continue;
                CombatState as = CombatHolder.of(attacker);
                if (as.phase != Phase.WINDUP) continue;
                if (as.targetId != player.getId() && !(attacker instanceof Player && aimsAt(attacker, player))) continue;
                float p = as.progress(0f);
                int alpha = (int) (130 + 125 * p);
                int red = (alpha << 24) | (RED & 0xFFFFFF);
                if (as.type == AttackType.STAB) {
                    stabMark(g, cx, cy, 9, red, 2);
                } else {
                    hand(g, cx, cy, Swing.mirrored(as.angle), 8, 15, red, 2);
                }
            }
        }

        if (config.showStamina.get()) {
            float max = Math.max(1f, ClientCombat.maxStamina);
            float frac = Math.clamp(ClientCombat.stamina / max, 0f, 1f);
            long since = mc.level.getGameTime() - ClientCombat.staminaChangedAt;
            if (frac < 0.999f || since < 20) {
                int width = 24;
                int x0 = cx - width / 2;
                int y0 = cy + 11;
                int fade = frac >= 0.999f ? (int) (0xC0 * Math.max(0f, 1f - since / 20f)) : 0xC0;
                g.fill(x0, y0, x0 + width, y0 + 1, (fade / 2) << 24);
                int fg = ClientCombat.exhausted ? (RED & 0xFFFFFF) : 0xFFFFFF;
                g.fill(x0, y0, x0 + Math.round(width * frac), y0 + 1, (fade << 24) | fg);
            }
        }
    }

    private static boolean aimsAt(LivingEntity attacker, LivingEntity target) {
        Vec3 look = attacker.getViewVector(1f);
        Vec3 to = target.getEyePosition().subtract(attacker.getEyePosition());
        return to.lengthSqr() < 36 && look.dot(to.normalize()) > 0.85;
    }

    /**
     * A clock hand: a short line from {@code r0} to {@code r1} pixels out from the crosshair, towards the clock angle
     * the attack comes from (0 up, 90 right). {@code t}: thickness.
     */
    private static void hand(GuiGraphicsExtractor g, int cx, int cy, int angle, double r0, double r1, int color, int t) {
        double a = Math.toRadians(angle);
        double sx = Math.sin(a), sy = -Math.cos(a);
        int lastX = Integer.MIN_VALUE, lastY = Integer.MIN_VALUE;
        for (double r = r0; r <= r1; r += 0.35) {
            int x = (int) Math.floor(cx + 0.5 + sx * r);
            int y = (int) Math.floor(cy + 0.5 + sy * r);
            if (x == lastX && y == lastY) continue;
            lastX = x;
            lastY = y;
            int o = (t - 1) / 2;
            g.fill(x - o, y - o, x - o + t, y - o + t, color);
        }
    }

    /** A stab: four corner dots around the crosshair. */
    private static void stabMark(GuiGraphicsExtractor g, int cx, int cy, int k, int color, int t) {
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
            g.fill(cx + sx * k - (sx < 0 ? t - 1 : 0), cy + sy * k - (sy < 0 ? t - 1 : 0),
                cx + sx * k + 1 + (sx > 0 ? t - 1 : 0), cy + sy * k + 1 + (sy > 0 ? t - 1 : 0), color);
        }
    }
}
