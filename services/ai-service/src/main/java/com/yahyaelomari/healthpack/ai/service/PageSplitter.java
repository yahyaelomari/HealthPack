package com.yahyaelomari.healthpack.ai.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Cuts a page into pieces. One vector stands for one piece, so a piece should be about one thing, and still be long
 * enough to make sense alone. Most pages of our own documents are one or two pieces.
 *
 * <p>It cuts at the end of a line, because a row of a table says nothing in halves. The last lines of a piece are also
 * the first of the next one, so that a sentence across the cut is whole in one of them.
 */
final class PageSplitter {

    static final int LONGEST = 1500;
    static final int REPEATED = 200;

    private PageSplitter() {}

    static List<String> split(String page) {
        List<String> pieces = new ArrayList<>();
        Deque<String> lines = new ArrayDeque<>();
        int length = 0;
        for (String line : linesOf(page)) {
            if (length + line.length() > LONGEST) {
                pieces.add(String.join("\n", lines));
                length = keepTheEnd(lines, LONGEST - line.length());
            }
            lines.add(line);
            length += line.length() + 1;
        }
        if (!lines.isEmpty()) {
            pieces.add(String.join("\n", lines));
        }
        return pieces;
    }

    /** @return the length of what is left */
    private static int keepTheEnd(Deque<String> lines, int room) {
        int length = lines.stream().mapToInt(line -> line.length() + 1).sum();
        while (length > Math.min(REPEATED, room)) {
            length -= lines.removeFirst().length() + 1;
        }
        return length;
    }

    /** Without empty ones, and none is too long. */
    private static List<String> linesOf(String page) {
        List<String> lines = new ArrayList<>();
        page.lines().map(String::strip).filter(line -> !line.isEmpty()).forEach(line -> {
            String rest = line;
            while (rest.length() > LONGEST) {
                int space = rest.lastIndexOf(' ', LONGEST);
                int end = space > 0 ? space : LONGEST;
                lines.add(rest.substring(0, end).strip());
                rest = rest.substring(end).strip();
            }
            lines.add(rest);
        });
        return lines;
    }
}
