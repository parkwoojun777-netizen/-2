package com.winlator.core;

import com.winlator.math.Mathf;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

/** Edits a registry file of Wine in memory: the file is read once and written once, by {@link #close()}. */
public class WineRegistryEditor implements Closeable {
    private static final int NOT_FOUND = -1;
    private final File file;
    /** The text of every key, from its "[" line up to the next one. The first item is the header of the file. */
    private final ArrayList<String> sections = new ArrayList<>();
    private boolean modified = false;
    private boolean createKeyIfNotExist = true;

    /** Position of a value inside the text of its key. */
    private static class ValueRange {
        private final int lineStart;
        private final int start;
        private final int end;

        private ValueRange(int lineStart, int start, int end) {
            this.lineStart = lineStart;
            this.start = start;
            this.end = end;
        }
    }

    public WineRegistryEditor(File file) {
        this.file = file;

        String content = "";
        if (file.isFile()) {
            byte[] data = FileUtils.read(file);
            if (data == null) return;
            content = new String(data, StandardCharsets.UTF_8);
        }

        int start = 0;
        int end = content.startsWith("[") ? 0 : findNextKey(content, 0);
        while (end != NOT_FOUND) {
            sections.add(content.substring(start, end));
            start = end;
            end = findNextKey(content, start);
        }
        sections.add(content.substring(start));
    }

    private static int findNextKey(String content, int start) {
        int index = content.indexOf("\n[", start);
        return index != -1 ? index + 1 : NOT_FOUND;
    }

    private static boolean isHexDigit(String str, int index) {
        return index < str.length() && str.charAt(index) < 128 && Character.digit(str.charAt(index), 16) != -1;
    }

    /** Wine keeps its files in ASCII: other characters are written as "\x" and their hexadecimal number. */
    private static String escape(String str) {
        StringBuilder result = new StringBuilder(str.length());
        for (int i = 0; i < str.length(); i++) {
            char chr = str.charAt(i);
            if (chr < 128) {
                if (chr == '\\' || chr == '"') result.append('\\');
                result.append(chr);
            }
            else result.append(String.format(Locale.ENGLISH, isHexDigit(str, i+1) ? "\\x%04x" : "\\x%x", (int)chr));
        }
        return result.toString();
    }

    private static String unescape(String str) {
        StringBuilder result = new StringBuilder(str.length());
        for (int i = 0; i < str.length(); i++) {
            char chr = str.charAt(i);
            char next = chr == '\\' && i+1 < str.length() ? str.charAt(i+1) : 0;
            if (next == '\\' || next == '"') {
                result.append(next);
                i++;
            }
            else if (next == 'x' && isHexDigit(str, i+2)) {
                int end = i + 3;
                while (end < i+6 && isHexDigit(str, end)) end++;
                result.append((char)Integer.parseInt(str.substring(i+2, end), 16));
                i = end - 1;
            }
            else result.append(chr);
        }
        return result.toString();
    }

    @Override
    public void close() {
        if (!modified) return;
        modified = false;
        File tempFile = FileUtils.createTempFile(file.getParentFile(), FileUtils.getBasename(file.getPath()));

        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tempFile), StandardCharsets.UTF_8), StreamUtils.BUFFER_SIZE)) {
            for (String section : sections) writer.write(section);
        }
        catch (IOException e) {
            tempFile.delete();
            return;
        }
        if (!tempFile.renameTo(file)) tempFile.delete();
    }

    public void setCreateKeyIfNotExist(boolean createKeyIfNotExist) {
        this.createKeyIfNotExist = createKeyIfNotExist;
    }

    /** Adds the key behind its closest parent and returns its position. */
    private int createKey(String key) {
        int parent = NOT_FOUND;
        for (int i = key.lastIndexOf("\\"); i != -1 && parent == NOT_FOUND; i = key.lastIndexOf("\\", i-1)) {
            parent = findKey(key.substring(0, i), true);
        }

        int end;
        if (parent != NOT_FOUND) {
            end = getContentEnd(parent) + 1;
        }
        else {
            parent = sections.size()-1;
            end = sections.get(parent).length();
        }

        long ticks1601To1970 = 86400L * (369 * 365 + 89) * 10000000;
        long currentTime = System.currentTimeMillis() + ticks1601To1970;
        String content = "["+escape(key)+"] "+((currentTime - ticks1601To1970) / 1000) +
                          String.format(Locale.ENGLISH, "\n#time=%x%08x", currentTime >> 32, (int)currentTime)+"\n";

        String parentText = sections.get(parent);
        sections.set(parent, parentText.substring(0, end)+"\n");
        sections.add(parent+1, content+parentText.substring(end));
        modified = true;
        return parent+1;
    }

    public String getStringValue(String key, String name) {
        return getStringValue(key, name, null);
    }

    public String getStringValue(String key, String name, String fallback) {
        String value = getRawValue(key, name);
        return value != null ? value.substring(1, value.length() - 1) : fallback;
    }

    public void setStringValue(String key, String name, String value) {
        setRawValue(key, name, value != null ? "\""+escape(value)+"\"" : "\"\"");
    }

    public void setStringValues(String key, String[]... items) {
        String[][] escapedItems = new String[items.length][];
        for (int i = 0; i < items.length; i++) {
            escapedItems[i] = new String[]{items[i][0], items[i][1] != null ? "\""+escape(items[i][1])+"\"" : "\"\""};
        }
        setRawValues(key, escapedItems);
    }

    public Integer getDwordValue(String key, String name) {
        return getDwordValue(key, name, null);
    }

    public Integer getDwordValue(String key, String name, Integer fallback) {
        String value = getRawValue(key, name);
        return value != null ? Integer.decode("0x" + value.substring(6)) : fallback;
    }

    public void setDwordValue(String key, String name, int value) {
        setRawValue(key, name, "dword:"+String.format("%08x", value));
    }

    public void setHexValue(String key, String name, String value) {
        int start = (int)Mathf.roundTo(name.length(), 2) + 7;
        StringBuilder lines = new StringBuilder();
        for (int i = 0, j = start; i < value.length(); i++) {
            if (i > 0 && (i % 2) == 0) lines.append(",");
            if (j++ > 56) {
                lines.append("\\\n  ");
                j = 8;
            }
            lines.append(value.charAt(i));
        }
        setRawValue(key, name, "hex:"+lines);
    }

    public void setHexValues(String key, String name, byte[] bytes) {
        StringBuilder data = new StringBuilder();
        for (byte b : bytes) data.append(String.format(Locale.ENGLISH, "%02x", Byte.toUnsignedInt(b)));
        setHexValue(key, name, data.toString());
    }

    public byte[] getHexValues(String key, String name) {
        String value = getRawValue(key, name);
        if (value != null && (value.startsWith("hex:") || value.startsWith("hex("))) {
            String[] items = value.replaceAll("hex[\\(\\)0-9]*:", "").replace("\\\n  ", "").split(",");
            byte[] bytes = new byte[items.length];
            for (int i = 0; i < items.length; i++) {
                try {
                    bytes[i] = Integer.decode("0x"+items[i]).byteValue();
                }
                catch (NumberFormatException e) {}
            }
            return bytes;
        }
        return null;
    }

    public String getSymlinkValue(String key, String name) {
        byte[] symlinkBytes = getHexValues(key, name);
        if (symlinkBytes != null) {
            CharBuffer buffer = ByteBuffer.wrap(symlinkBytes).order(ByteOrder.LITTLE_ENDIAN).asCharBuffer();
            return buffer.toString().replace("\\Registry\\Machine\\", "");
        }
        else return null;
    }

    private String getRawValue(String key, String name) {
        int index = findKey(key, false);
        if (index == NOT_FOUND) return null;

        ValueRange range = findValue(index, name);
        return range != null ? unescape(sections.get(index).substring(range.start, range.end)) : null;
    }

    private void setRawValue(String key, String name, String value) {
        if (sections.isEmpty()) return;
        int index = findKey(key, false);
        if (index == NOT_FOUND) {
            if (!createKeyIfNotExist) return;
            index = createKey(key);
        }

        String text = sections.get(index);
        ValueRange range = findValue(index, name);
        if (range != null) {
            text = text.substring(0, range.start)+value+text.substring(range.end);
        }
        else {
            int end = getContentEnd(index);
            text = text.substring(0, end)+"\n"+getValuePrefix(name)+value+text.substring(end);
        }

        sections.set(index, text);
        modified = true;
    }

    private void setRawValues(String key, String[]... items) {
        for (String[] item : items) setRawValue(key, item[0], item[1]);
    }

    public void removeValue(String key, String name) {
        int index = findKey(key, false);
        if (index == NOT_FOUND) return;

        ValueRange range = findValue(index, name);
        if (range == null) return;
        String text = sections.get(index);
        sections.set(index, text.substring(0, range.lineStart - 1)+text.substring(range.end));
        modified = true;
    }

    public boolean removeKey(String key) {
        return removeKey(key, false);
    }

    public boolean removeKey(String key, boolean removeTree) {
        boolean removed = false;
        int index;
        while ((index = findKey(key, removeTree)) != NOT_FOUND) {
            sections.remove(index);

            // The empty line in front of a key goes with it.
            String previous = sections.get(index-1);
            if (index == sections.size() && previous.endsWith("\n\n")) sections.set(index-1, previous.substring(0, previous.length()-1));

            modified = true;
            removed = true;
            if (!removeTree) break;
        }
        return removed;
    }

    private int findKey(String key, boolean keyAsPrefix) {
        String prefix = "["+escape(key)+(!keyAsPrefix ? "]" : "");
        for (int i = 1; i < sections.size(); i++) {
            if (sections.get(i).startsWith(prefix)) return i;
        }
        return NOT_FOUND;
    }

    /** Position of the line break behind the last value of a key. An empty line separates a key from the next one. */
    private int getContentEnd(int index) {
        String text = sections.get(index);
        if (!text.endsWith("\n")) return text.length();
        return text.length() - (index < sections.size()-1 && text.endsWith("\n\n") ? 2 : 1);
    }

    private static String getValuePrefix(String name) {
        return name != null ? "\""+escape(name)+"\"=" : "@=";
    }

    private ValueRange findValue(int index, String name) {
        String text = sections.get(index);
        String prefix = getValuePrefix(name);
        int contentEnd = getContentEnd(index);
        int valueLine = -1;
        int lineStart = text.indexOf('\n') + 1;

        // A value can continue on the following lines.
        while (lineStart > 0 && lineStart < contentEnd) {
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd == -1) lineEnd = text.length();

            if (valueLine == -1) {
                if (text.startsWith(prefix, lineStart)) valueLine = lineStart;
            }
            else if (lineHasName(text, lineStart, lineEnd)) break;
            lineStart = lineEnd + 1;
        }
        return valueLine != -1 ? new ValueRange(valueLine, valueLine + prefix.length(), lineStart - 1) : null;
    }

    private static boolean lineHasName(String text, int start, int end) {
        byte status = 0;
        for (int i = start; i < end; i++) {
            char chr = text.charAt(i);
            if (status == 0 && (chr == '"' || chr == '@')) {
                status = (byte)(chr != '@' ? 1 : 2);
            }
            else if (status == 1 && chr == '"') {
                status = 2;
            }
            else if (status == 2 && chr == '=') return true;
        }
        return false;
    }
}
