package de.hugoutility.feature;

import static de.hugoutility.core.Lang.t;

import de.hugoutility.logic.Origins;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.locale.Language;

/** How to get an item, in words. The data comes from the game itself. */
public final class Guide {
    private static final List<String> ORDER = List.of("block", "entity", "trade", "chest", "barter", "fishing", "other");
    private static Origins origins;
    private static boolean loading;

    private Guide() {}

    /** @return null while it is being read for the first time */
    public static Origins origins() {
        if (origins == null && !loading) {
            loading = true;
            Builds.work(() -> FabricLoader.getInstance().getModContainer("minecraft").flatMap(m -> m.findPath("data/minecraft")).map(Origins::load).orElseGet(Origins::new),
                    o -> origins = o, e -> origins = new Origins());
        }
        return origins;
    }

    /** One line per way, e.g. "Mine: Stone, Cobblestone". */
    public static List<String> sources(String item) {
        if (origins() == null) return List.of();
        Map<String, List<String>> kinds = new LinkedHashMap<>();
        ORDER.forEach(k -> kinds.put(k, new ArrayList<>()));
        boolean made = !origins.recipes(item).isEmpty();
        for (Origins.Source s : origins.sources(item)) {
            if (s.kind().equals("other") && s.id().startsWith("harvest")) continue; // Same as breaking it.
            // Everything drops itself; that only helps if there is no other way.
            if (s.kind().equals("block") && s.id().equals(item) && made) continue;
            List<String> names = kinds.get(s.kind());
            String name = name(s);
            if (names == null || names.contains(name)) continue;
            if (s.id().equals(item)) names.addFirst(name);
            else names.add(name);
        }
        List<String> out = new ArrayList<>();
        kinds.forEach((kind, names) -> {
            if (names.isEmpty()) return;
            String list = names.stream().limit(4).collect(Collectors.joining(", ")) + (names.size() > 4 ? " …" : "");
            out.add(switch (kind) {
                case "block" -> t("Mine: %s", list);
                case "entity" -> t("From mobs: %s", list);
                case "trade" -> t("Trade: %s", list);
                case "chest" -> t("In chests: %s", list);
                case "barter" -> t("Trade gold with piglins");
                case "fishing" -> t("Go fishing");
                default -> t("Other: %s", list);
            });
        });
        String extra = switch (item) {
            case "minecraft:water_bucket", "minecraft:lava_bucket" -> t("Fill an empty bucket");
            case "minecraft:dirt_path", "minecraft:farmland" -> t("Use a shovel or hoe on dirt");
            default -> null;
        };
        if (extra != null) out.addFirst(extra);
        return out;
    }

    private static String name(Origins.Source s) {
        String path = s.id().replace("minecraft:", "");
        Language names = Language.getInstance();
        return switch (s.kind()) {
            case "block" -> names.getOrDefault("block.minecraft." + path, plain(path));
            case "entity" -> names.getOrDefault("entity.minecraft." + path, plain(path));
            case "trade" -> names.getOrDefault("entity.minecraft.villager." + path, names.getOrDefault("entity.minecraft." + path, plain(path)));
            default -> plain(path);
        };
    }

    private static String plain(String id) {
        String s = id.substring(id.lastIndexOf('/') + 1).replace('_', ' ');
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
