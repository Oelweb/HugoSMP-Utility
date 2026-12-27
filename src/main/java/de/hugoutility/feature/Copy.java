package de.hugoutility.feature;

import de.hugoutility.core.Modules;
import de.hugoutility.logic.Money;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Block- und Itemnamen kopieren oder direkt suchen. */
public final class Copy {
    private static final Map<String, Language> LANGUAGES = new HashMap<>();

    private Copy() {}

    private static String translate(String key) {
        String code = switch (Modules.COPY_LANG.value) {
            case "Deutsch" -> "de_de";
            case "Englisch" -> "en_us";
            default -> null;
        };
        if (code == null) return Language.getInstance().getOrDefault(key);
        // en_us als Basis, falls eine Übersetzung fehlt.
        return LANGUAGES.computeIfAbsent(code, c -> ClientLanguage.loadFrom(
                Minecraft.getInstance().getResourceManager(), List.of("en_us", c), false)).getOrDefault(key);
    }

    private static String lookedAtBlock() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            Toasts.info("Kein Block im Blick");
            return null;
        }
        return translate(mc.level.getBlockState(hit.getBlockPos()).getBlock().getDescriptionId());
    }

    private static void clipboard(String text, String shown) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        Toasts.info("Kopiert: " + shown);
    }

    public static void block() {
        String name = lookedAtBlock();
        if (name != null) clipboard(name, name);
    }

    public static void item(ItemStack stack, boolean everything) {
        String name = itemName(stack);
        if (!everything) {
            clipboard(name, name);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String all = stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream()
                .map(Component::getString).collect(Collectors.joining("\n"));
        clipboard(all, name + " mit Beschreibung");
    }

    /** Bei umbenannten Items (z. B. Server-Items) der angezeigte Name, sonst der Name in der gewählten Sprache. */
    public static String itemName(ItemStack stack) {
        return stack.has(DataComponents.CUSTOM_NAME) ? Money.clean(stack.getHoverName().getString()) : translate(stack.getItem().getDescriptionId());
    }

    public static void searchBlock(String command) {
        String name = lookedAtBlock();
        if (name != null) send(command + " " + name);
    }

    public static void search(String command, ItemStack stack) {
        send(searchCommand(command, stack));
    }

    static String searchCommand(String command, ItemStack stack) {
        return command + " " + translate(stack.getItem().getDescriptionId());
    }

    /** Schickt einen Befehl so, als hätte man ihn selbst eingetippt. */
    public static void send(String command) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.connection.sendCommand(command);
    }
}
