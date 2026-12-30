package de.hugoutility.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/** How to get an item: recipes, drops and chests, read from the data files inside the game. */
public final class Origins {
    /** @param items everything that fits, the usual one first */
    public record Part(List<String> items, int count) {}

    /** @param kind crafting, smelting, stonecutting or smithing_transform */
    public record Recipe(String kind, List<Part> parts, int makes) {}

    /** @param kind block, entity, chest, trade, fishing, barter or other @param id what it is, e.g. minecraft:creeper */
    public record Source(String kind, String id) implements Comparable<Source> {
        @Override
        public int compareTo(Source o) {
            return Comparator.comparing(Source::kind).thenComparing(Source::id).compare(this, o);
        }
    }

    private static final List<String> KINDS = List.of("crafting", "smelting", "smithing_transform", "stonecutting");
    private static final int DEPTH = 12;

    private final Map<String, List<Recipe>> recipes = new HashMap<>();
    private final Map<String, Set<Source>> sources = new HashMap<>();
    private final Map<String, List<String>> tags = new HashMap<>();
    private final Map<String, Set<String>> homes = new HashMap<>();

    /** @param data the folder data/minecraft; what is missing or not readable is left out */
    public static Origins load(Path data) {
        Origins o = new Origins();
        o.each(data.resolve("tags/item"), (id, json) -> o.tags.put("minecraft:" + id, values(json.get("values"))));
        o.each(data.resolve("recipe"), (id, json) -> o.recipe(json));
        o.each(data.resolve("loot_table"), (id, json) -> o.loot(id, json));
        o.each(data.resolve("villager_trade"), (id, json) -> {
            if (json.get("gives") instanceof JsonObject gives && gives.has("id")) o.source(gives.get("id").getAsString(), new Source("trade", id.split("/")[0]));
        });
        o.each(data.resolve("worldgen/biome"), (id, json) -> {
            for (String key : List.of("spawners", "attributes")) if (json.has(key)) o.home(json.get(key), id); // The second one since 26.3.
        });
        // Undoing a block of nine is no way to get something, so that comes last.
        for (Map.Entry<String, List<Recipe>> e : o.recipes.entrySet()) e.getValue().sort(Comparator.comparing((Recipe r) -> o.circular(e.getKey(), r)).thenComparing(r -> KINDS.indexOf(r.kind))
                .thenComparing(r -> r.parts.getFirst().items.getFirst().endsWith("_ore"))); // Raw metal is what most have.
        return o;
    }

    private interface Reader {
        void read(String id, JsonObject json);
    }

    private void each(Path folder, Reader reader) {
        if (!Files.isDirectory(folder)) return;
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".json")).sorted()::iterator) {
                String id = folder.relativize(f).toString().replace('\\', '/').replaceFirst("\\.json$", "");
                try {
                    reader.read(id, JsonParser.parseString(Files.readString(f)).getAsJsonObject());
                } catch (JsonParseException | IllegalStateException | NullPointerException | UnsupportedOperationException e) {
                    // One recipe in an unknown form must not cost all the others.
                }
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static List<String> values(JsonElement e) {
        if (e == null) return List.of();
        if (!e.isJsonArray()) return List.of(value(e));
        List<String> out = new ArrayList<>();
        for (JsonElement i : e.getAsJsonArray()) out.add(value(i));
        return out;
    }

    private static String value(JsonElement e) {
        if (e instanceof JsonObject o) return o.has("id") ? o.get("id").getAsString() : o.has("item") ? o.get("item").getAsString() : "#" + o.get("tag").getAsString();
        return e.getAsString();
    }

    private List<String> items(JsonElement e) {
        List<String> out = new ArrayList<>();
        for (String v : values(e)) expand(v, out, 0);
        return out;
    }

    private void expand(String value, List<String> out, int depth) {
        if (!value.startsWith("#")) {
            if (!out.contains(value)) out.add(value);
        } else if (depth < 8) {
            for (String v : tags.getOrDefault(value.substring(1), List.of())) expand(v, out, depth + 1);
        }
    }

    private void recipe(JsonObject json) {
        String type = json.get("type").getAsString().replace("minecraft:", "");
        Map<List<String>, Integer> parts = new LinkedHashMap<>();
        switch (type) {
            case "crafting_shaped" -> {
                JsonObject key = json.getAsJsonObject("key");
                for (JsonElement line : json.getAsJsonArray("pattern")) {
                    for (char c : line.getAsString().toCharArray()) if (c != ' ') parts.merge(items(key.get(String.valueOf(c))), 1, Integer::sum);
                }
            }
            case "crafting_shapeless" -> {
                for (JsonElement i : json.getAsJsonArray("ingredients")) parts.merge(items(i), 1, Integer::sum);
            }
            case "smelting", "stonecutting" -> parts.put(items(json.get("ingredient")), 1);
            case "smithing_transform" -> List.of("template", "base", "addition").forEach(p -> parts.merge(items(json.get(p)), 1, Integer::sum));
            default -> {
                return;
            }
        }
        if (parts.keySet().stream().anyMatch(List::isEmpty)) return;
        JsonObject result = json.getAsJsonObject("result");
        int makes = result.has("count") ? result.get("count").getAsInt() : 1;
        recipes.computeIfAbsent(result.get("id").getAsString(), k -> new ArrayList<>())
                .add(new Recipe(type.startsWith("crafting") ? "crafting" : type, parts.entrySet().stream().map(p -> new Part(p.getKey(), p.getValue())).toList(), makes));
    }

    private void loot(String id, JsonObject json) {
        int slash = id.indexOf('/');
        String folder = slash < 0 ? id : id.substring(0, slash), rest = id.substring(slash + 1);
        Source s = switch (folder) {
            case "blocks" -> new Source("block", "minecraft:" + rest);
            case "entities", "shearing" -> new Source("entity", "minecraft:" + rest.split("/")[0]);
            case "chests" -> new Source("chest", rest);
            case "gameplay" -> rest.startsWith("fishing") ? new Source("fishing", "") : rest.startsWith("piglin_bartering") ? new Source("barter", "") : new Source("other", rest);
            default -> new Source("other", id);
        };
        drops(json, s);
    }

    private void drops(JsonElement e, Source s) {
        if (e instanceof JsonArray list) {
            for (JsonElement i : list) drops(i, s);
        } else if (e instanceof JsonObject o) {
            if (o.has("name") && o.has("type") && o.get("type").getAsString().endsWith("item") && o.get("name").isJsonPrimitive()) source(o.get("name").getAsString(), s);
            for (String part : List.of("pools", "entries", "children")) if (o.has(part)) drops(o.get(part), s);
        }
    }

    private void source(String item, Source s) {
        sources.computeIfAbsent(item, k -> new TreeSet<>()).add(s);
    }

    private void home(JsonElement e, String biome) {
        if (e instanceof JsonArray list) {
            for (JsonElement i : list) home(i, biome);
        } else if (e instanceof JsonObject o) {
            if (o.has("type") && o.has("weight")) homes.computeIfAbsent(o.get("type").getAsString(), k -> new TreeSet<>()).add(biome);
            else for (Map.Entry<String, JsonElement> i : o.entrySet()) home(i.getValue(), biome);
        }
    }

    /** Biomes where an animal or monster lives. */
    public List<String> homes(String mob) {
        return List.copyOf(homes.getOrDefault(mob, Set.of()));
    }

    /** What an animal is bred with. */
    public List<String> food(String mob) {
        List<String> out = new ArrayList<>();
        expand("#" + mob + "_food", out, 0);
        return out;
    }

    /** Block of nine back to ingots, or ingots from nuggets: possible, but nobody gets them that way. */
    private boolean circular(String item, Recipe r) {
        boolean back = r.parts.stream().anyMatch(p -> p.items.contains(item)
                || recipes.getOrDefault(p.items.getFirst(), List.of()).stream().anyMatch(i -> i.parts.stream().anyMatch(q -> q.items.contains(item))));
        return back && (r.makes > 1 || r.parts.stream().map(p -> p.items.getFirst()).anyMatch(i -> i.equals(item) || i.endsWith("_block") || i.endsWith("_nugget")));
    }

    /** The most useful one first. */
    public List<Recipe> recipes(String item) {
        return recipes.getOrDefault(item, List.of());
    }

    public List<Source> sources(String item) {
        return List.copyOf(sources.getOrDefault(item, Set.of()));
    }

    /**
     * What has to be collected to craft everything.
     *
     * @param have what is there already; it is used up on the way
     */
    public Map<String, Long> raw(Map<String, Long> need, Map<String, Long> have) {
        Map<String, Long> out = new LinkedHashMap<>(), stock = new HashMap<>(have);
        need.forEach((item, count) -> raw(item, count, stock, out, new HashSet<>()));
        return out;
    }

    private void raw(String item, long count, Map<String, Long> stock, Map<String, Long> out, Set<String> path) {
        long used = Math.min(count, stock.getOrDefault(item, 0L));
        stock.merge(item, -used, Long::sum);
        count -= used;
        if (count == 0) return;
        Recipe r = recipes(item).stream().filter(i -> !circular(item, i) && (i.kind.equals("crafting") || i.kind.equals("smelting") && !mined(i))).findFirst().orElse(null);
        if (r == null || path.size() >= DEPTH || !path.add(item)) {
            out.merge(item, count, Long::sum);
            return;
        }
        long times = (count + r.makes - 1) / r.makes;
        for (Part p : r.parts) {
            // Take what is there already, otherwise the usual one.
            String best = p.items.stream().filter(i -> stock.getOrDefault(i, 0L) > 0).findFirst().orElse(p.items.getFirst());
            raw(best, times * p.count, stock, out, path);
        }
        path.remove(item);
        stock.merge(item, times * r.makes - count, Long::sum); // Left over from the last time.
    }

    /** Ingots are what people collect, not the ore. */
    private static boolean mined(Recipe r) {
        return r.parts.getFirst().items.stream().anyMatch(i -> i.contains("raw_") || i.endsWith("_ore") || i.contains("debris"));
    }
}
