package de.hugoutility.logic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Commands of the wheel, separated by commas. A ? at the end means: open the chat to keep typing instead of sending. */
public final class CommandList {
    public static final int MAX = 12;

    private CommandList() {}

    public static List<String> parse(String list) {
        return Arrays.stream(list.split(",")).map(s -> s.strip().replaceFirst("^/", "")).filter(s -> !plain(s).isEmpty()).toList();
    }

    public static boolean asks(String command) {
        return command.endsWith("?");
    }

    public static String plain(String command) {
        return asks(command) ? command.substring(0, command.length() - 1).strip() : command;
    }

    /** @return the list with the other behavior for one command */
    public static String toggle(String list, int index) {
        List<String> all = new ArrayList<>(parse(list));
        String c = all.get(index);
        all.set(index, asks(c) ? plain(c) : c + " ?");
        return "/" + String.join(", /", all);
    }
}
