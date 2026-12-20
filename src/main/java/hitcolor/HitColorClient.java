package hitcolor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class HitColorClient implements ClientModInitializer {
    // 0.2 s at 20 ticks/s.
    private static final int WINDOW_TICKS = 4;

    private static KeyBinding toggleKey;
    private static boolean enabled = true;
    private static int restoreSlot = -1;
    private static int ticksLeft = 0;

    @Override
    public void onInitializeClient() {
        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("hitcolor", "main"));
        toggleKey = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("key.hitcolor.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, category));

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!world.isClient() || !enabled) return ActionResult.PASS;
            if (!(entity instanceof PlayerEntity target) || target == player) return ActionResult.PASS;
            if (!target.isBlocking()) return ActionResult.PASS;

            PlayerInventory inv = player.getInventory();
            int best = findBestHotbarSlot(inv);
            if (best < 0) return ActionResult.PASS;

            int current = inv.getSelectedSlot();
            if (best != current) {
                if (restoreSlot < 0) restoreSlot = current;
                selectSlot(inv, best);
            }
            ticksLeft = WINDOW_TICKS;
            return ActionResult.PASS;
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.wasPressed()) enabled = !enabled;

            if (client.player == null) {
                restoreSlot = -1;
                ticksLeft = 0;
                return;
            }
            if (ticksLeft > 0 && --ticksLeft == 0 && restoreSlot >= 0) {
                selectSlot(client.player.getInventory(), restoreSlot);
                restoreSlot = -1;
            }
        });
    }

    private static void selectSlot(PlayerInventory inv, int slot) {
        inv.setSelectedSlot(slot);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getNetworkHandler() != null) {
            mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(slot));
        }
    }

    // Axes outrank swords because only axes disable a shield in vanilla; within a class, higher tier wins.
    private static int findBestHotbarSlot(PlayerInventory inv) {
        int bestSlot = -1;
        int bestScore = -1;
        for (int i = 0; i < 9; i++) {
            int s = score(inv.getStack(i));
            if (s > bestScore) {
                bestScore = s;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private static int score(ItemStack stack) {
        if (stack.isEmpty()) return -1;
        int cls;
        if (stack.isIn(ItemTags.AXES)) cls = 100;
        else if (stack.isIn(ItemTags.SWORDS)) cls = 0;
        else return -1;
        String path = Registries.ITEM.getId(stack.getItem()).getPath();
        int tier;
        if (path.startsWith("netherite_")) tier = 6;
        else if (path.startsWith("diamond_")) tier = 5;
        else if (path.startsWith("iron_")) tier = 4;
        else if (path.startsWith("copper_")) tier = 3;
        else if (path.startsWith("stone_")) tier = 2;
        else if (path.startsWith("golden_")) tier = 1;
        else tier = 0;
        return cls + tier;
    }
}
