package de.rehleiin.furniture.client;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.resources.Identifier;

/** Makes readable names out of what players of a CIT pack type at the anvil, such as "ipattern:*oak planks_largetable3*". */
final class Names {
    private static final Pattern KIND = Pattern.compile("^(ipattern|pattern|iregex|regex|exact):");
    private static final Pattern CAMEL = Pattern.compile("(?<=[a-z])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern ENDING = Pattern.compile("\\.zip$", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAIN_ID = Pattern.compile("[a-z0-9_.:/-]+");
    /** Items that have another name today. */
    private static final Map<String, String> RENAMED = Map.of("grass", "short_grass", "scute", "turtle_scute",
            "grass_path", "dirt_path", "sign", "oak_sign", "potion", "glass_bottle", "chain", "iron_chain");
    /** Only these say which of many alike it is, longer ones first. */
    private static final List<String> KINDS = List.of("light_blue", "light_gray", "dark_oak", "pale_oak", "white", "orange", "magenta",
            "yellow", "lime", "pink", "gray", "cyan", "purple", "blue", "brown", "green", "red", "black", "oak", "spruce", "birch",
            "jungle", "acacia", "mangrove", "cherry", "bamboo", "crimson", "warped");

    /** By letters, but with numbers in the order people count them. */
    static final Comparator<String> ORDER = Comparator.comparing(name ->
            NUMBER.matcher(name.toLowerCase(Locale.ROOT)).replaceAll(match -> "0".repeat(Math.max(0, 6 - match.group().length())) + match.group()));

    private Names() {
    }

    static Identifier material(String items) {
        String first = items.trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        Identifier id = PLAIN_ID.matcher(first).matches() ? Identifier.tryParse(first) : null;
        if (id == null) {
            return Identifier.withDefaultNamespace("air");
        }
        return RENAMED.containsKey(id.getPath()) ? id.withPath(RENAMED.get(id.getPath())) : id;
    }

    static String of(String pattern, Identifier material) {
        String text = KIND.matcher(pattern.trim()).replaceFirst("");
        text = text.replaceAll("[*?]|\\.\\*", " ").replace('_', ' ');
        Matcher choice = Pattern.compile("\\(([^|()]*)\\|[^()]*\\)").matcher(text);
        text = choice.replaceAll(match -> Matcher.quoteReplacement(match.group(1)));
        text = CAMEL.matcher(text).replaceAll(" ").replaceAll("\\s+", " ").trim();
        String kind = kind(material);
        if (!kind.isEmpty() && !containsWords(text, kind)) {
            text = kind + " " + text;
        }
        StringBuilder name = new StringBuilder();
        for (String word : text.split(" ")) {
            if (!word.isEmpty()) {
                name.append(name.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return name.length() > 80 ? name.substring(0, 80) : name.isEmpty() ? "?" : name.toString();
    }

    /** Packs often use one name for every colour and wood, so the item has to tell them apart. */
    private static String kind(Identifier material) {
        String path = material.getPath();
        return KINDS.stream().filter(kind -> path.startsWith(kind + "_")).findFirst().orElse("").replace('_', ' ');
    }

    private static boolean containsWords(String text, String words) {
        return text.toLowerCase(Locale.ROOT).replace(" ", "").contains(words.replace(" ", ""));
    }

    static String pack(String file) {
        return ENDING.matcher(file).replaceFirst("").replaceAll("§.", "");
    }

    static String search(String text) {
        return CAMEL.matcher(text).replaceAll(" ").toLowerCase(Locale.ROOT).replace('_', ' ').replace("*", " ");
    }
}
