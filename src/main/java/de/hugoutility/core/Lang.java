package de.hugoutility.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import de.hugoutility.logic.Money;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.LanguageManager;

/** Texts are written in English in the code; German comes from translations/de.json. Not a vanilla language file, because the language can be chosen separately from the game. */
public final class Lang {
    private static final Map<String, String> GERMAN = load();
    private static volatile boolean german;

    private Lang() {}

    private static Map<String, String> load() {
        try (InputStream in = Lang.class.getResourceAsStream("/assets/hugoutility/translations/de.json")) {
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<Map<String, String>>() {}.getType());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Called every tick, so a language change in the game applies without a restart. */
    public static void update() {
        german = switch (Modules.LANGUAGE.value) {
            case "Deutsch" -> true;
            case "English" -> false;
            default -> {
                LanguageManager languages = Minecraft.getInstance().getLanguageManager(); // null while the game starts
                yield languages != null && languages.getSelected().startsWith("de_");
            }
        };
        Money.locale = german ? Locale.GERMANY : Locale.US;
    }

    /** Text in the current language; with args like String.format. */
    public static String t(String english, Object... args) {
        String s = german ? german(english) : english;
        return args.length == 0 ? s : String.format(Money.locale, s, args);
    }

    static String german(String english) {
        return GERMAN.getOrDefault(english, english);
    }

    /** Up to 1.4 choices were saved in German. */
    static String option(Iterable<String> options, String saved) {
        for (String o : options) if (o.equals(saved) || german(o).equals(saved)) return o;
        return null;
    }
}
