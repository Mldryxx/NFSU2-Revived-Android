package io.mininxd.nfsu2;

import java.util.ArrayList;
import java.util.List;

/** Read-only tokenizer for Endscript command lines. It never executes commands. */
final class EndscriptLineParser {
    private EndscriptLineParser() {}

    static List<String> split(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder token = new StringBuilder();
        boolean quoted = false;
        boolean started = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                token.append('"');
                i++;
                started = true;
            } else if (c == '"') {
                quoted = !quoted;
                started = true;
            } else if (Character.isWhitespace(c) && !quoted) {
                if (started) {
                    result.add(token.toString());
                    token.setLength(0);
                    started = false;
                }
            } else {
                token.append(c);
                started = true;
            }
        }

        if (quoted) throw new IllegalArgumentException("Unclosed quote in Endscript command.");
        if (started) result.add(token.toString());
        return result;
    }
    static void collectFileTargets(List<String> args, java.util.Set<String> targets) {
        if (args.isEmpty()) return;
        String command = args.get(0).toLowerCase(java.util.Locale.ROOT);
        try {
            if ((command.equals("import") || command.equals("import_all")) && args.size() == 5) {
                targets.add("DATABASE " + args.get(2).toUpperCase(java.util.Locale.ROOT)
                        + " <= PACKAGE " + safePath(args.get(4)));
            } else if (command.equals("create_file") && args.size() == 4) {
                targets.add(target(args.get(2), args.get(3)));
            } else if ((command.equals("create_folder") || command.equals("erase_file")
                    || command.equals("erase_folder")) && (args.size() == 2 || args.size() == 3)) {
                targets.add(target(args.get(1), args.size() == 3 ? args.get(2) : ""));
            } else if ((command.equals("move_file") || command.equals("move_folder")) && args.size() == 6) {
                targets.add("MOVE " + target(args.get(2), args.get(4))
                        + " -> " + target(args.get(3), args.get(5)));
            } else if (command.equals("delete") && args.size() == 2) {
                targets.add("DATABASE " + args.get(1).toUpperCase(java.util.Locale.ROOT));
            }
        } catch (IllegalArgumentException error) {
            targets.add("UNSAFE " + command + ": " + error.getMessage());
        }
    }

    private static String target(String type, String path) {
        String safe = safePath(path);
        if (type.equalsIgnoreCase("relative")) return "PACKAGE " + safe;
        if (type.equalsIgnoreCase("absolute")) return "GAME " + safe;
        throw new IllegalArgumentException("unknown path type " + type);
    }

    private static String safePath(String value) {
        if (value == null) throw new IllegalArgumentException("missing path");
        String path = value.trim().replace('\\', '/');
        if (path.startsWith("/") || path.matches("^[A-Za-z]:.*"))
            throw new IllegalArgumentException("host absolute path blocked");
        for (String part : path.split("/"))
            if (part.equals("..")) throw new IllegalArgumentException("parent traversal blocked");
        return path.isEmpty() ? "." : path;
    }

}
