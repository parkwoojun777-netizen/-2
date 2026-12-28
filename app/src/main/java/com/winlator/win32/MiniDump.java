package com.winlator.win32;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads what is known about an error from the file that a crash handler of Windows has written. */
public abstract class MiniDump {
    private static final int SIGNATURE = 0x504d444d;
    private static final int MODULE_LIST_STREAM = 4;
    private static final int MEMORY_LIST_STREAM = 5;
    private static final int EXCEPTION_STREAM = 6;
    private static final int THREAD_NAMES_STREAM = 24;
    private static final int ACCESS_VIOLATION = 0xc0000005;
    /** The registers of a 64-bit program. */
    private static final int CONTEXT_SIZE = 1232;
    private static final int REGISTERS_OFFSET = 0x78;
    private static final String[] REGISTERS = {"rax", "rcx", "rdx", "rbx", "rsp", "rbp", "rsi", "rdi", "r8", "r9", "r10", "r11", "r12", "r13", "r14", "r15", "rip"};
    private static final int REGISTERS_PER_LINE = 6;
    private static final int RSP = 4;
    private static final int RIP = 16;
    private static final int MAX_CODE_BYTES = 16;
    private static final int MAX_STACK_SIZE = 4096;
    private static final int MAX_STACK_ENTRIES = 16;

    private static class Module {
        private long base;
        private long size;
        private String name;
    }

    /** Returns lines for a report, or none if this is no such file. A damaged file gives the lines up to the damage. */
    public static List<String> describe(byte[] content) {
        ArrayList<String> lines = new ArrayList<>();
        try {
            describe(ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN), lines);
        }
        catch (IndexOutOfBoundsException e) {
            lines.add("The dump is incomplete");
        }
        return lines;
    }

    private static void describe(ByteBuffer data, List<String> lines) {
        if (data.capacity() < 32 || data.getInt(0) != SIGNATURE) return;
        int exception = findStream(data, EXCEPTION_STREAM);
        if (exception == -1) return;
        List<Module> modules = readModules(data);

        int code = data.getInt(exception + 8);
        long address = data.getLong(exception + 24);
        String error = String.format(Locale.ENGLISH, "Error %08x", code);
        if (code == ACCESS_VIOLATION && data.getInt(exception + 32) >= 2) {
            long access = data.getLong(exception + 40);
            error += (access == 0 ? " reading " : access == 1 ? " writing " : " executing ")+Long.toHexString(data.getLong(exception + 48));
        }
        lines.add(error+" at "+describeAddress(address, modules)+", thread "+getThreadName(data, data.getInt(exception)));

        int contextSize = data.getInt(exception + 160);
        int context = data.getInt(exception + 164);
        if (contextSize != CONTEXT_SIZE) return;

        long[] registers = new long[REGISTERS.length];
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < registers.length; i++) {
            registers[i] = data.getLong(context + REGISTERS_OFFSET + 8 * i);
            line.append(line.length() > 0 ? " " : "").append(REGISTERS[i]).append(' ').append(describeAddress(registers[i], modules));
            if (i % REGISTERS_PER_LINE == REGISTERS_PER_LINE - 1 || i == registers.length - 1) {
                lines.add(line.toString());
                line.setLength(0);
            }
        }

        int memory = findMemory(data, registers[RIP]);
        if (memory != -1) lines.add("Code"+describeBytes(data, memory, getMemoryEnd(data, registers[RIP])));

        // Without a module, the error is in code that the program has made itself, and the addresses of its callers help.
        if (findModule(address, modules) == null) lines.add("Stack"+describeStack(data, registers[RSP], modules));
    }

    private static int findStream(ByteBuffer data, int type) {
        int directory = data.getInt(12);
        for (int i = 0, count = data.getInt(8); i < count; i++) {
            if (data.getInt(directory + 12 * i) == type) return data.getInt(directory + 12 * i + 8);
        }
        return -1;
    }

    private static List<Module> readModules(ByteBuffer data) {
        ArrayList<Module> modules = new ArrayList<>();
        int stream = findStream(data, MODULE_LIST_STREAM);
        if (stream == -1) return modules;
        for (int i = 0, count = data.getInt(stream); i < count; i++) {
            int offset = stream + 4 + 108 * i;
            Module module = new Module();
            module.base = data.getLong(offset);
            module.size = data.getInt(offset + 8) & 0xffffffffL;
            String path = readString(data, data.getInt(offset + 20));
            module.name = path.substring(path.lastIndexOf('\\') + 1);
            modules.add(module);
        }
        return modules;
    }

    private static String getThreadName(ByteBuffer data, int threadId) {
        int stream = findStream(data, THREAD_NAMES_STREAM);
        if (stream != -1) {
            for (int i = 0, count = data.getInt(stream); i < count; i++) {
                int offset = stream + 4 + 12 * i;
                if (data.getInt(offset) == threadId) return readString(data, (int)data.getLong(offset + 4));
            }
        }
        return String.valueOf(threadId);
    }

    private static String readString(ByteBuffer data, int offset) {
        int length = data.getInt(offset);
        if (length < 0 || length > data.capacity() - offset - 4) throw new IndexOutOfBoundsException();
        return new String(data.array(), offset + 4, length, StandardCharsets.UTF_16LE);
    }

    private static Module findModule(long address, List<Module> modules) {
        for (Module module : modules) if (address >= module.base && address < module.base + module.size) return module;
        return null;
    }

    private static String describeAddress(long address, List<Module> modules) {
        Module module = findModule(address, modules);
        return module != null ? module.name+"+"+Long.toHexString(address - module.base) : Long.toHexString(address);
    }

    /** Returns the entry of the saved part of the memory that contains the address, or -1. */
    private static int findMemoryEntry(ByteBuffer data, long address) {
        int stream = findStream(data, MEMORY_LIST_STREAM);
        if (stream == -1) return -1;
        for (int i = 0, count = data.getInt(stream); i < count; i++) {
            int entry = stream + 4 + 16 * i;
            long start = data.getLong(entry);
            if (address >= start && address < start + (data.getInt(entry + 8) & 0xffffffffL)) return entry;
        }
        return -1;
    }

    /** Returns where the memory at the address is in the file, or -1. */
    private static int findMemory(ByteBuffer data, long address) {
        int entry = findMemoryEntry(data, address);
        return entry != -1 ? data.getInt(entry + 12) + (int)(address - data.getLong(entry)) : -1;
    }

    private static int getMemoryEnd(ByteBuffer data, long address) {
        int entry = findMemoryEntry(data, address);
        return data.getInt(entry + 12) + data.getInt(entry + 8);
    }

    private static String describeBytes(ByteBuffer data, int offset, int end) {
        StringBuilder result = new StringBuilder();
        for (int i = offset; i < Math.min(end, offset + MAX_CODE_BYTES); i++) result.append(String.format(Locale.ENGLISH, " %02x", data.get(i)));
        return result.toString();
    }

    private static String describeStack(ByteBuffer data, long address, List<Module> modules) {
        int offset = findMemory(data, address);
        if (offset == -1) return " not saved";
        int end = Math.min(getMemoryEnd(data, address), offset + MAX_STACK_SIZE);
        StringBuilder result = new StringBuilder();
        for (int i = offset, count = 0; i + 8 <= end && count < MAX_STACK_ENTRIES; i += 8) {
            long value = data.getLong(i);
            if (findModule(value, modules) == null) continue;
            result.append(' ').append(describeAddress(value, modules));
            count++;
        }
        return result.toString();
    }
}
