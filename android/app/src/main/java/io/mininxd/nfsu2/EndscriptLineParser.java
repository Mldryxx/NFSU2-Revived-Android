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
}
