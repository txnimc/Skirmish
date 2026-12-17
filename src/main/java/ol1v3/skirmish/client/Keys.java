package ol1v3.skirmish.client;

import com.mojang.blaze3d.platform.InputConstants;
import ol1v3.skirmish.Skirmish;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** The combat keys, in their own group of the controls screen. Attack and parry stay on the mouse buttons. */
public final class Keys {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Skirmish.id("combat"));
    public static KeyMapping FEINT;
    public static KeyMapping DODGE;
    public static KeyMapping STAB;
    public static KeyMapping KICK;
    public static KeyMapping THROW;

    private Keys() {
    }

    public static void register() {
        FEINT = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skirmish.feint", InputConstants.KEY_Z, CATEGORY));
        DODGE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skirmish.dodge", InputConstants.KEY_LALT, CATEGORY));
        KICK = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skirmish.kick", InputConstants.KEY_V, CATEGORY));
        THROW = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skirmish.throw", InputConstants.KEY_H, CATEGORY));
        STAB = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.skirmish.stab", InputConstants.UNKNOWN.getValue(), CATEGORY));
    }
}
