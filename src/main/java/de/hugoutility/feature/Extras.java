package de.hugoutility.feature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import de.hugoutility.HugoUtility;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;

/**
 * What a schematic holds besides its blocks.
 *
 * @param things animals, minecarts, item frames…
 * @param inside items in hoppers, dispensers and the like, which a sorter does not work without
 * @param notes texts of the signs; builders often write there what a farm needs
 */
public record Extras(List<Thing> things, Map<String, Integer> inside, List<String> notes) {
    /** @param x inside the schematic, or not a number if the place is unknown */
    public record Thing(String id, double x, double y, double z) {
        public boolean placed() {
            return !Double.isNaN(x);
        }
    }

    static final Extras NONE = new Extras(List.of(), Map.of(), List.of());
    private static final int MAX_THINGS = 2000, MAX_NOTES = 30, MAX_NOTE = 120, DEPTH = 8;

    /** The formats only differ in names, so one reader fits all. Nothing in here may keep the blocks from being read. */
    static final class Reader {
        private final int version, w, h, l;
        private final List<Thing> things = new ArrayList<>();
        private final Map<String, Integer> inside = new TreeMap<>();
        private final Set<String> notes = new LinkedHashSet<>();

        Reader(int version, int w, int h, int l) {
            this.version = version;
            this.w = w;
            this.h = h;
            this.l = l;
        }

        Extras done() {
            return new Extras(List.copyOf(things), Collections.unmodifiableMap(inside), List.copyOf(notes));
        }

        /** @param shifts what may have to be added to a position; the first one that ends up inside is right */
        void entities(ListTag list, double[]... shifts) {
            for (int i = 0; i < list.size() && things.size() < MAX_THINGS; i++) {
                try {
                    CompoundTag e = list.getCompoundOrEmpty(i);
                    ListTag at = e.getListOrEmpty(e.contains("pos") ? "pos" : "Pos");
                    double[] place = {Double.NaN, Double.NaN, Double.NaN};
                    for (double[] s : shifts) {
                        double x = at.getDoubleOr(0, Double.NaN) + s[0], y = at.getDoubleOr(1, Double.NaN) + s[1], z = at.getDoubleOr(2, Double.NaN) + s[2];
                        if (!(x >= -1 && y >= -1 && z >= -1 && x <= w + 1 && y <= h + 1 && z <= l + 1)) continue;
                        place = new double[] {x, y, z};
                        break;
                    }
                    entity(e.getStringOr("Id", data(e).getStringOr("id", "")), data(e), place, 0);
                } catch (RuntimeException ex) {
                    HugoUtility.LOG.debug("Entity in a schematic", ex);
                }
            }
        }

        private void entity(String id, CompoundTag data, double[] at, int depth) {
            String name = id.replace("minecraft:", "");
            // One kind of boat for every wood since 1.21.2.
            if (name.equals("boat") || name.equals("chest_boat")) {
                String wood = data.getStringOr("Type", "oak");
                id = "minecraft:" + wood + "_" + (wood.equals("bamboo") ? name.replace("boat", "raft") : name);
            }
            Identifier full = Identifier.tryParse(name(id));
            if (full != null) things.add(new Thing(full.toString(), at[0], at[1], at[2]));
            ListTag riders = data.getListOrEmpty("Passengers");
            for (int i = 0; i < riders.size() && depth < DEPTH && things.size() < MAX_THINGS; i++) entity(riders.getCompoundOrEmpty(i).getStringOr("id", ""), riders.getCompoundOrEmpty(i), at, depth + 1);
        }

        private String name(String id) {
            int now = SharedConstants.getCurrentVersion().dataVersion().version();
            if (version >= now) return id;
            return DataFixers.getDataFixer().update(References.ENTITY_NAME, new Dynamic<Tag>(NbtOps.INSTANCE, StringTag.valueOf(id)), version, now).asString(id);
        }

        void tiles(ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                try {
                    tile(list.getCompoundOrEmpty(i));
                } catch (RuntimeException ex) {
                    HugoUtility.LOG.debug("Block data in a schematic", ex);
                }
            }
        }

        private void tile(CompoundTag t) {
            CompoundTag data = data(t);
            String id = t.getStringOr("Id", data.getStringOr("id", "")).toLowerCase(Locale.ROOT);
            if (id.contains("sign")) {
                for (String side : List.of("front_text", "back_text")) note(data.getCompoundOrEmpty(side).getListOrEmpty("messages"));
                ListTag old = new ListTag();
                for (int i = 1; i <= 4; i++) if (data.contains("Text" + i)) old.add(data.get("Text" + i));
                note(old);
            } else if (List.of("hopper", "dispenser", "dropper", "crafter", "trap").stream().anyMatch(id::endsWith)) {
                ListTag items = data.getListOrEmpty("Items");
                for (int i = 0; i < items.size(); i++) {
                    CompoundTag item = items.getCompoundOrEmpty(i);
                    int count = Math.clamp(item.getIntOr("count", item.getIntOr("Count", 1)), 0, 99);
                    if (Identifier.tryParse(item.getStringOr("id", "")) instanceof Identifier name && count > 0) inside.merge(name.toString(), count, Integer::sum);
                }
            }
        }

        private void note(ListTag lines) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < lines.size(); i++) all.append(' ').append(plain(lines.get(i), 0));
            note(all.toString());
        }

        void note(String text) {
            String s = text.replaceAll("§.", "").replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
            if (!s.isEmpty() && notes.size() < MAX_NOTES) notes.add(s.substring(0, Math.min(MAX_NOTE, s.length())));
        }

        /** Texts were JSON in a string until 1.21.4, later they are stored directly. */
        private static String plain(Tag t, int depth) {
            if (depth > DEPTH) return "";
            if (t instanceof CompoundTag c) return c.getStringOr("text", c.getStringOr("", "")) + (c.contains("extra") ? plain(c.get("extra"), depth + 1) : "");
            if (t instanceof ListTag list) {
                StringBuilder all = new StringBuilder();
                for (int i = 0; i < list.size(); i++) all.append(plain(list.get(i), depth + 1));
                return all.toString();
            }
            String s = t.asString().orElse("");
            if (!s.startsWith("\"") && !s.startsWith("{") && !s.startsWith("[")) return s;
            try {
                return plain(JsonParser.parseString(s), 0);
            } catch (JsonParseException e) {
                return s;
            }
        }

        private static String plain(JsonElement e, int depth) {
            if (depth > DEPTH || e.isJsonNull()) return "";
            if (e.isJsonPrimitive()) return e.getAsString();
            StringBuilder all = new StringBuilder();
            if (e instanceof JsonArray list) {
                for (JsonElement i : list) all.append(plain(i, depth + 1));
            } else if (e instanceof JsonObject o) {
                if (o.has("text")) all.append(plain(o.get("text"), depth + 1));
                if (o.has("extra")) all.append(plain(o.get("extra"), depth + 1));
            }
            return all.toString();
        }

        /** .nbt and newer .schem files keep the actual data one level deeper. */
        private static CompoundTag data(CompoundTag t) {
            return t.contains("nbt") ? t.getCompoundOrEmpty("nbt") : t.contains("Data") ? t.getCompoundOrEmpty("Data") : t;
        }
    }

    /** Like {@link Blueprint#turned}. @param w size before turning */
    Extras turned(int q, boolean mirrored, int w, int l) {
        return new Extras(things.stream().map(i -> {
            double x = mirrored ? w - i.x : i.x, z = i.z;
            return new Thing(i.id, q == 0 ? x : q == 1 ? l - z : q == 2 ? w - x : z, i.y, q == 0 ? z : q == 1 ? x : q == 2 ? l - z : w - x);
        }).toList(), inside, notes);
    }
}
