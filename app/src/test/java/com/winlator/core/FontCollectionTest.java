package com.winlator.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

public class FontCollectionTest {
    private static final int ENGLISH = FontCollection.LANGUAGE_ENGLISH;
    private static final int JAPANESE = FontCollection.LANGUAGE_JAPANESE;
    private static final int KOREAN = FontCollection.LANGUAGE_KOREAN;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    /** One font of a collection file, read the way a font engine does it. */
    private static class Face {
        private final Map<String, Integer> offsets = new LinkedHashMap<>();
        private final Map<String, byte[]> tables = new LinkedHashMap<>();
        private final Map<String, String> names = new LinkedHashMap<>();
    }

    /** A font with the tables that a program looks at first, whose content is made up. */
    static byte[] createFont(String name, int glyphSize) {
        byte[] glyphs = new byte[glyphSize];
        for (int i = 0; i < glyphSize; i++) glyphs[i] = (byte)(name.length() * 31 + i);

        String[] names = {"(c) "+name, name, "Regular", name+" Full", "Version 1.0", "License of "+name};
        int[] ids = {0, 1, 2, 4, 5, 13};
        byte[] allNames = String.join("", names).getBytes(StandardCharsets.UTF_16BE);
        ByteBuffer nameTable = ByteBuffer.allocate(6 + (ids.length + 1) * 12 + allNames.length);
        nameTable.putShort((short)0).putShort((short)(ids.length + 1)).putShort((short)(6 + (ids.length + 1) * 12));
        // The name for another system comes first and must not be taken.
        for (int value : new int[]{1, 0, 0, 1, 2, 0}) nameTable.putShort((short)value);
        int position = 0;
        for (int i = 0; i < ids.length; i++) {
            for (int value : new int[]{3, 1, ENGLISH, ids[i], names[i].length() * 2, position}) nameTable.putShort((short)value);
            position += names[i].length() * 2;
        }
        nameTable.put(allNames);

        Map<String, byte[]> tables = new LinkedHashMap<>();
        tables.put("DSIG", new byte[8]);
        tables.put("OS/2", ByteBuffer.allocate(96).putShort((short)4).putShort((short)1963).putShort((short)400).array());
        tables.put("cmap", new byte[]{1, 2, 3, 4, 5});
        tables.put("glyf", glyphs);
        tables.put("head", ByteBuffer.allocate(54).putShort(18, (short)2048).array());
        tables.put("name", nameTable.array());

        int size = 12 + tables.size() * 16;
        for (byte[] table : tables.values()) size += (table.length + 3) & ~3;
        ByteBuffer font = ByteBuffer.allocate(size);
        font.putInt(0x00010000).putShort((short)tables.size()).putShort((short)64).putShort((short)2).putShort((short)0);
        int offset = 12 + tables.size() * 16;
        for (Map.Entry<String, byte[]> table : tables.entrySet()) {
            font.put(table.getKey().getBytes(StandardCharsets.US_ASCII)).putInt(sum(table.getValue())).putInt(offset).putInt(table.getValue().length);
            ByteBuffer copy = font.duplicate();
            copy.position(offset);
            copy.put(table.getValue());
            offset += (table.getValue().length + 3) & ~3;
        }
        return font.array();
    }

    private static int sum(byte[] table) {
        int sum = 0;
        ByteBuffer words = ByteBuffer.wrap(Arrays.copyOf(table, (table.length + 3) & ~3));
        while (words.hasRemaining()) sum += words.getInt();
        return sum;
    }

    static Map<String, String>[] readNames(File file) throws IOException {
        Face[] faces = read(file);
        Map<String, String>[] names = new Map[faces.length];
        for (int i = 0; i < faces.length; i++) names[i] = faces[i].names;
        return names;
    }

    private static Face[] read(File file) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(Files.readAllBytes(file.toPath()));
        byte[] tag = new byte[4];
        buffer.get(tag);
        assertEquals("ttcf", new String(tag, StandardCharsets.US_ASCII));
        assertEquals(0x00010000, buffer.getInt());

        Face[] faces = new Face[buffer.getInt()];
        for (int i = 0; i < faces.length; i++) {
            Face face = faces[i] = new Face();
            buffer.position(buffer.getInt(12 + i * 4));
            assertEquals(0x00010000, buffer.getInt());
            int count = buffer.getShort();
            int searchRange = buffer.getShort();
            assertTrue(searchRange <= count * 16 && searchRange * 2 > count * 16);
            assertEquals(searchRange / 16, 1 << buffer.getShort());
            assertEquals(count * 16 - searchRange, buffer.getShort());

            String previous = "";
            for (int j = 0; j < count; j++) {
                buffer.get(tag);
                String name = new String(tag, StandardCharsets.US_ASCII);
                assertTrue(name.compareTo(previous) > 0);
                previous = name;
                int checksum = buffer.getInt();
                int offset = buffer.getInt();
                byte[] table = new byte[buffer.getInt()];
                assertEquals(0, offset % 4);
                ByteBuffer copy = buffer.duplicate();
                copy.position(offset);
                copy.get(table);
                face.offsets.put(name, offset);
                face.tables.put(name, table);

                assertEquals(sum(table), checksum);
                if (name.equals("name")) readNames(ByteBuffer.wrap(table), face.names);
            }
        }
        return faces;
    }

    private static void readNames(ByteBuffer table, Map<String, String> names) {
        int strings = table.getShort(4);
        long previous = -1;
        for (int i = 0; i < table.getShort(2); i++) {
            table.position(6 + i * 12);
            assertEquals(3, table.getShort());
            assertEquals(1, table.getShort());
            int language = table.getShort();
            int id = table.getShort();
            assertTrue(((long)language << 16 | id) > previous);
            previous = (long)language << 16 | id;
            byte[] text = new byte[table.getShort()];
            table.position(strings + table.getShort());
            table.get(text);
            names.put(Integer.toHexString(language)+" "+id, new String(text, StandardCharsets.UTF_16BE));
        }
    }

    @Test
    public void givesFontsOtherNames() throws IOException {
        FontCollection.Font free = new FontCollection.Font(createFont("Free", 1001));
        FontCollection.Font other = new FontCollection.Font(createFont("Other", 64));
        FontCollection collection = new FontCollection();
        collection.add(free, "First Name", "첫 이름", KOREAN);
        collection.add(free, "Second");
        collection.add(other, "Third", "三", JAPANESE);
        File file = new File(folder.getRoot(), "fonts.ttc");
        collection.write(file);

        Face[] faces = read(file);
        assertEquals(3, faces.length);
        assertEquals("First Name", faces[0].names.get("409 1"));
        assertEquals("Regular", faces[0].names.get("409 2"));
        assertEquals("First Name", faces[0].names.get("409 4"));
        assertEquals("FirstName", faces[0].names.get("409 6"));
        assertEquals("첫 이름", faces[0].names.get("412 1"));
        assertEquals("첫 이름", faces[0].names.get("412 4"));
        assertEquals("Second", faces[1].names.get("409 1"));
        assertNull(faces[1].names.get("412 1"));
        assertEquals("Third", faces[2].names.get("409 1"));
        assertEquals("三", faces[2].names.get("411 1"));
        assertNotEquals(faces[0].names.get("409 3"), faces[1].names.get("409 3"));

        // The notices of the authors stay.
        assertEquals("(c) Free", faces[1].names.get("409 0"));
        assertEquals("Version 1.0", faces[1].names.get("409 5"));
        assertEquals("License of Free", faces[1].names.get("409 13"));
        assertEquals("License of Other", faces[2].names.get("409 13"));
        assertTrue(faces[1].names.get("409 10").startsWith("Free Full "));
    }

    @Test
    public void sharesTheGlyphsOfTheSameFont() throws IOException {
        byte[] data = createFont("Free", 100001);
        FontCollection.Font font = new FontCollection.Font(data);
        FontCollection collection = new FontCollection();
        for (int i = 0; i < 3; i++) collection.add(font, "Name "+i);
        collection.add(new FontCollection.Font(createFont("Other", 33)), "Name 3");
        File file = new File(folder.getRoot(), "fonts.ttc");
        collection.write(file);

        Face[] faces = read(file);
        for (Face face : faces) assertEquals("[OS/2, cmap, glyf, head, name]", face.tables.keySet().toString());
        for (int i = 1; i < 3; i++) {
            assertEquals(faces[0].offsets.get("glyf"), faces[i].offsets.get("glyf"));
            assertEquals(faces[0].offsets.get("cmap"), faces[i].offsets.get("cmap"));
            assertNotEquals(faces[0].offsets.get("name"), faces[i].offsets.get("name"));
        }
        assertNotEquals(faces[0].offsets.get("glyf"), faces[3].offsets.get("glyf"));
        int glyphs = 12 + 6 * 16 + 8 + 96 + 8;
        assertArrayEquals(Arrays.copyOfRange(data, glyphs, glyphs + 100001), faces[2].tables.get("glyf"));
        assertEquals(33, faces[3].tables.get("glyf").length);
        assertTrue(file.length() < data.length + 3000);
        assertEquals(1, folder.getRoot().list().length);
    }

    @Test
    public void changesOnlyTheAverageWidth() throws IOException {
        byte[] data = createFont("Free", 50);
        byte[] unchanged = data.clone();
        FontCollection.Font font = new FontCollection.Font(data);
        font.setAverageWidth(0.5f);
        FontCollection collection = new FontCollection();
        collection.add(font, "Narrow");
        collection.add(new FontCollection.Font(data), "Wide");
        File file = new File(folder.getRoot(), "fonts.ttc");
        collection.write(file);

        Face[] faces = read(file);
        ByteBuffer narrow = ByteBuffer.wrap(faces[0].tables.get("OS/2"));
        ByteBuffer wide = ByteBuffer.wrap(faces[1].tables.get("OS/2"));
        assertEquals(1024, narrow.getShort(2));
        assertEquals(1963, wide.getShort(2));
        narrow.putShort(2, (short)1963);
        assertEquals(wide, narrow);
        assertArrayEquals(unchanged, data);

        byte[] incomplete = data.clone();
        incomplete[12 + 16] = 'X';
        assertThrows(IOException.class, () -> new FontCollection.Font(incomplete).setAverageWidth(0.5f));
    }

    @Test
    public void rejectsDamagedFonts() {
        byte[] data = createFont("Free", 5000);
        for (int length : new int[]{0, 3, 11, 20, 70, 3000, data.length - 4}) {
            assertThrows(IOException.class, () -> new FontCollection.Font(Arrays.copyOf(data, length)));
        }
        byte[] otherFormat = data.clone();
        otherFormat[0] = 'O';
        assertThrows(IOException.class, () -> new FontCollection.Font(otherFormat));
        byte[] withoutName = data.clone();
        withoutName[12 + 5 * 16] = 'x';
        assertThrows(IOException.class, () -> new FontCollection.Font(withoutName));
        for (int i = 0; i < data.length; i += 7) {
            byte[] damaged = data.clone();
            damaged[i] ^= (byte)0xff;
            try {
                new FontCollection.Font(damaged);
            }
            catch (IOException e) {}
        }
    }

    @Test
    public void leavesNoIncompleteFile() throws IOException {
        FontCollection collection = new FontCollection();
        collection.add(new FontCollection.Font(createFont("Free", 10)), "Name");
        File file = new File(folder.newFolder("fonts"), "fonts.ttc");
        assertTrue(new File(file, "in the way").mkdirs());
        assertThrows(IOException.class, () -> collection.write(file));
        assertEquals("[fonts.ttc]", Arrays.toString(file.getParentFile().list()));
        assertThrows(IOException.class, () -> collection.write(new File(folder.getRoot(), "missing/fonts.ttc")));
        assertFalse(new File(folder.getRoot(), "missing").exists());
    }
}
