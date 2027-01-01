package com.winlator.core;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Writes TrueType fonts into one collection file and gives them other names. Many programs find a font only by the name
 * inside of its file, so a free font needs the names of the Windows fonts that it stands in for. Several names of the
 * same font share its glyphs, so they take no additional space.
 */
public class FontCollection {
    public static final int LANGUAGE_ENGLISH = 0x409;
    public static final int LANGUAGE_JAPANESE = 0x411;
    public static final int LANGUAGE_KOREAN = 0x412;
    private static final int TAG_COLLECTION = tag("ttcf");
    private static final int TAG_HEADER = tag("head");
    private static final int TAG_METRICS = tag("OS/2");
    private static final int TAG_NAME = tag("name");
    private static final int TAG_SIGNATURE = tag("DSIG");
    private static final int PLATFORM_WINDOWS = 3;
    private static final int NAME_COPYRIGHT = 0;
    private static final int NAME_FAMILY = 1;
    private static final int NAME_STYLE = 2;
    private static final int NAME_UNIQUE_ID = 3;
    private static final int NAME_FULL = 4;
    private static final int NAME_VERSION = 5;
    private static final int NAME_POSTSCRIPT = 6;
    private static final int NAME_DESCRIPTION = 10;
    /** The notices that have to stay with a font: copyright, version, manufacturer, designer, links and license. */
    private static final int[] KEPT_NAMES = {NAME_COPYRIGHT, NAME_VERSION, 8, 9, 11, 12, 13, 14};
    private final ArrayList<Face> faces = new ArrayList<>();

    /** A TrueType font file. */
    public static class Font {
        private final byte[] data;
        private final int version;
        private final ArrayList<Table> tables = new ArrayList<>();
        private final TreeMap<Integer, String> names = new TreeMap<>();

        public Font(byte[] data) throws IOException {
            this.data = data;
            try {
                ByteBuffer buffer = ByteBuffer.wrap(data);
                version = buffer.getInt();
                if (version != 0x00010000 && version != tag("true")) throw new IOException("not a TrueType font");

                int count = buffer.getShort(4);
                for (int i = 0; i < count; i++) {
                    int position = 12 + i * 16;
                    Table table = new Table(buffer.getInt(position), buffer.getInt(position + 4), data, buffer.getInt(position + 8), buffer.getInt(position + 12));
                    if (table.start < 0 || table.length < 0 || table.length > data.length - table.start) throw new IOException("the font is cut off");

                    if (table.tag == TAG_NAME) readNames(ByteBuffer.wrap(data, table.start, table.length).slice());
                    // The signature is not valid for a collection.
                    if (table.tag != TAG_SIGNATURE) tables.add(table);
                }
            }
            catch (BufferUnderflowException | IndexOutOfBoundsException | IllegalArgumentException e) {
                throw new IOException("the font is damaged", e);
            }
            if (!names.containsKey(NAME_FULL)) throw new IOException("the font has no name");
        }

        private void readNames(ByteBuffer buffer) {
            int count = buffer.getShort(2);
            int strings = Short.toUnsignedInt(buffer.getShort(4));
            for (int i = 0; i < count; i++) {
                int position = 6 + i * 12;
                if (buffer.getShort(position) != PLATFORM_WINDOWS || buffer.getShort(position + 4) != LANGUAGE_ENGLISH) continue;

                byte[] text = new byte[Short.toUnsignedInt(buffer.getShort(position + 8))];
                buffer.position(strings + Short.toUnsignedInt(buffer.getShort(position + 10)));
                buffer.get(text);
                names.put((int)buffer.getShort(position + 6), new String(text, StandardCharsets.UTF_16BE));
            }
        }

        private byte[] readTable(int tag, int minLength) throws IOException {
            for (Table table : tables) {
                if (table.tag == tag && table.length >= minLength) return Arrays.copyOfRange(data, table.start, table.start + table.length);
            }
            throw new IOException("the font is incomplete");
        }

        /** When a program asks for letters of a certain width, they are stretched by the difference to this one (1 = square). */
        public void setAverageWidth(float width) throws IOException {
            short unitsPerEm = ByteBuffer.wrap(readTable(TAG_HEADER, 54)).getShort(18);
            byte[] metrics = readTable(TAG_METRICS, 78);
            ByteBuffer.wrap(metrics).putShort(2, (short)(unitsPerEm * width));
            for (int i = 0; i < tables.size(); i++) {
                if (tables.get(i).tag == TAG_METRICS) tables.set(i, Table.create(TAG_METRICS, metrics));
            }
        }
    }

    private static class Table {
        private final int tag;
        private final int checksum;
        private final byte[] data;
        private final int start;
        private final int length;
        /** Position in the collection file. */
        private int offset;

        private Table(int tag, int checksum, byte[] data, int start, int length) {
            this.tag = tag;
            this.checksum = checksum;
            this.data = data;
            this.start = start;
            this.length = length;
        }

        private static Table create(int tag, byte[] data) {
            int checksum = 0;
            for (int i = 0; i < data.length; i++) checksum += (data[i] & 0xff) << (24 - (i % 4) * 8);
            return new Table(tag, checksum, data, 0, data.length);
        }
    }

    private static class Face {
        private final int version;
        private final ArrayList<Table> tables = new ArrayList<>();

        private Face(Font font, Table nameTable) {
            version = font.version;
            for (Table table : font.tables) tables.add(table.tag != TAG_NAME ? table : nameTable);
        }
    }

    private static int tag(String text) {
        return ByteBuffer.wrap(text.getBytes(StandardCharsets.US_ASCII)).getInt();
    }

    public void add(Font font, String name) throws IOException {
        add(font, name, null, 0);
    }

    /** @param localName name of the font in a Windows of the given language, or null */
    public void add(Font font, String name, String localName, int language) throws IOException {
        TreeMap<Integer, TreeMap<Integer, String>> languages = new TreeMap<>();
        TreeMap<Integer, String> names = new TreeMap<>();
        for (int id : KEPT_NAMES) if (font.names.containsKey(id)) names.put(id, font.names.get(id));
        names.put(NAME_FAMILY, name);
        names.put(NAME_STYLE, "Regular");
        names.put(NAME_UNIQUE_ID, name+" ("+font.names.get(NAME_FULL)+")");
        names.put(NAME_FULL, name);
        names.put(NAME_POSTSCRIPT, name.replace(" ", ""));
        names.put(NAME_DESCRIPTION, font.names.get(NAME_FULL)+" with the name that programs for Windows look for");
        languages.put(LANGUAGE_ENGLISH, names);

        if (localName != null) {
            TreeMap<Integer, String> localNames = new TreeMap<>();
            localNames.put(NAME_FAMILY, localName);
            localNames.put(NAME_STYLE, "Regular");
            localNames.put(NAME_FULL, localName);
            languages.put(language, localNames);
        }
        faces.add(new Face(font, Table.create(TAG_NAME, createNameTable(languages))));
    }

    private static byte[] createNameTable(TreeMap<Integer, TreeMap<Integer, String>> languages) throws IOException {
        int count = 0;
        for (TreeMap<Integer, String> names : languages.values()) count += names.size();

        ByteArrayOutputStream records = new ByteArrayOutputStream();
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        try (DataOutputStream outStream = new DataOutputStream(records)) {
            outStream.writeShort(0);
            outStream.writeShort(count);
            outStream.writeShort(6 + count * 12);
            for (Map.Entry<Integer, TreeMap<Integer, String>> language : languages.entrySet()) {
                for (Map.Entry<Integer, String> name : language.getValue().entrySet()) {
                    byte[] text = name.getValue().getBytes(StandardCharsets.UTF_16BE);
                    for (int value : new int[]{PLATFORM_WINDOWS, 1, language.getKey(), name.getKey(), text.length, strings.size()}) outStream.writeShort(value);
                    strings.write(text);
                }
            }
            strings.writeTo(outStream);
        }
        return records.toByteArray();
    }

    /** All or nothing: the file appears only when it is complete. */
    public void write(File target) throws IOException {
        // The positions of all tables have to be known before the first one can be written.
        ArrayList<Table> tables = new ArrayList<>();
        int offset = 12 + faces.size() * 4;
        for (Face face : faces) offset += 12 + face.tables.size() * 16;
        for (Face face : faces) {
            for (Table table : face.tables) {
                if (tables.contains(table)) continue;
                table.offset = offset;
                offset += align(table.length);
                tables.add(table);
            }
        }

        File tempFile = new File(target.getPath()+".tmp");
        try (DataOutputStream outStream = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tempFile), StreamUtils.BUFFER_SIZE))) {
            outStream.writeInt(TAG_COLLECTION);
            outStream.writeInt(0x00010000);
            outStream.writeInt(faces.size());
            int directory = 12 + faces.size() * 4;
            for (Face face : faces) {
                outStream.writeInt(directory);
                directory += 12 + face.tables.size() * 16;
            }

            for (Face face : faces) {
                int count = face.tables.size();
                int searchRange = Integer.highestOneBit(count) * 16;
                outStream.writeInt(face.version);
                outStream.writeShort(count);
                outStream.writeShort(searchRange);
                outStream.writeShort(Integer.numberOfTrailingZeros(searchRange / 16));
                outStream.writeShort(count * 16 - searchRange);

                for (Table table : face.tables) {
                    outStream.writeInt(table.tag);
                    outStream.writeInt(table.checksum);
                    outStream.writeInt(table.offset);
                    outStream.writeInt(table.length);
                }
            }

            for (Table table : tables) {
                outStream.write(table.data, table.start, table.length);
                outStream.write(new byte[4], 0, align(table.length) - table.length);
            }
        }
        catch (IOException e) {
            tempFile.delete();
            throw e;
        }

        if (!tempFile.renameTo(target)) {
            tempFile.delete();
            throw new IOException(String.format(Locale.ENGLISH, "could not write %s", target.getName()));
        }
    }

    private static int align(int length) {
        return (length + 3) & ~3;
    }
}
