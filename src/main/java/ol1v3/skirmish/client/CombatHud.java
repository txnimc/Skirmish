package ol1v3.skirmish.client;

import ol1v3.skirmish.combat.AttackType;
import ol1v3.skirmish.combat.CombatHolder;
import ol1v3.skirmish.combat.CombatState;
import ol1v3.skirmish.combat.Phase;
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
 * The only combat HUD: small marks by the crosshair. A white mark on the side your next swing comes from (gold
 * while a riposte is ready), brackets while parrying, red marks on the side an attack aimed at you comes from, and a
 * thin stamina bar under the crosshair while stamina isn't full.
 */
public final class CombatHud {
    private static final int WHITE = 0xE6FFFFFF;
    private static final int DIM = 0x80FFFFFF;
    private static final int GOLD = 0xF0FFC845;
    private static final int RED = 0xFF000000 | 0xE03A2E;

    private CombatHud() {
    }

    public static void extract(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.isSpectator()) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;
        SkirmishConfig.Client config = SkirmishConfig.client();
        int cx = g.guiWidth() / 2;
        int cy = g.guiHeight() / 2;
        CombatState s = CombatHolder.of(player);
        WeaponClass weapon = ClientCombat.heldWeapon(player);

        if (config.showIndicator.get()) {
            if (weapon != null) {
                AttackType dir = s.phase.isAttack() ? s.type : DirectionTracker.current();
                int color = s.riposteTicks > 0 ? GOLD : (s.phase.isAttack() || DirectionTracker.isFresh()) ? WHITE : DIM;
                if (s.phase == Phase.PARRY) {
                    g.fill(cx - 10, cy - 3, cx - 9, cy + 4, WHITE);
                    g.fill(cx + 9, cy - 3, cx + 10, cy + 4, WHITE);
                } else if (s.phase != Phase.STAGGER) {
                    mark(g, cx, cy, dir, 9, color);
                }
            }
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof LivingEntity attacker) || attacker == player || attacker.distanceToSqr(player) > 100) continue;
                CombatState as = CombatHolder.of(attacker);
                if (as.phase != Phase.WINDUP) continue;
                if (as.targetId != player.getId() && !(attacker instanceof Player && aimsAt(attacker, player))) continue;
                float p = as.progress(0f);
                int alpha = (int) (130 + 125 * p);
                mark(g, cx, cy, as.type.mirrored(), 13, (alpha << 24) | (RED & 0xFFFFFF), 4, 2);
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

    private static void mark(GuiGraphicsExtractor g, int cx, int cy, AttackType dir, int d, int color) {
        mark(g, cx, cy, dir, d, color, 2, 1);
    }

    /** A short bar on the side of the crosshair the attack comes from: half length {@code h}, thickness {@code t}. */
    private static void mark(GuiGraphicsExtractor g, int cx, int cy, AttackType dir, int d, int color, int h, int t) {
        switch (dir) {
            case OVERHEAD -> g.fill(cx - h, cy - d - t + 1, cx + h + 1, cy - d + 1, color);
            case UNDERHAND -> g.fill(cx - h, cy + d, cx + h + 1, cy + d + t, color);
            case LEFT -> g.fill(cx - d - t + 1, cy - h, cx - d + 1, cy + h + 1, color);
            case RIGHT -> g.fill(cx + d, cy - h, cx + d + t, cy + h + 1, color);
            case STAB -> {
                int k = d - 4;
                for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
                    g.fill(cx + sx * k - (sx < 0 ? t - 1 : 0), cy + sy * k - (sy < 0 ? t - 1 : 0),
                        cx + sx * k + 1 + (sx > 0 ? t - 1 : 0), cy + sy * k + 1 + (sy > 0 ? t - 1 : 0), color);
                }
            }
        }
    }

}
