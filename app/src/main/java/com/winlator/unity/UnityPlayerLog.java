package com.winlator.unity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The log file in which a Unity game explains why it could not start. */
public abstract class UnityPlayerLog {
    private static final String[] NAMES = {"Player.log", "output_log.txt"};
    private static final int MAX_LINE_LENGTH = 180;
    private static final int MAX_START_LINES = 16;
    private static final int MAX_ERRORS = 8;
    private static final int MAX_CALLERS = 3;
    private static final int MAX_LAST_LINES = 8;
    private static final int MAX_FRAMES = 40;
    /** Tells with which version and graphics interface the engine runs, and how far it has come. */
    private static final Pattern START_PATTERN = Pattern.compile(
        "\\s*(Initialize engine version|Forcing GfxDevice|GfxDevice:|d3d1\\d|Direct3D|Vulkan|Version:|Renderer:|Driver:|Begin MonoManager|- |<RI> |UnloadTime).*");
    private static final Pattern ERROR_PATTERN = Pattern.compile(
        ".*(exception|error|fail|unable|could not|couldn't|cannot|can't|unsupported|not supported|denied|missing|invalid|out of memory).*", Pattern.CASE_INSENSITIVE);
    private static final Pattern CALLER_PATTERN = Pattern.compile("\\s+at (.*?)( \\[0x.*)?");
    /** The engine adds these lines to the messages of a game. */
    private static final Pattern SCRIPT_CALLER_PATTERN = Pattern.compile("[\\w.+/`<>\\[\\],]+:[\\w.<>|`]+ ?\\(.*\\).*");
    /** The engine writes these lines before every crash. */
    private static final Pattern CRASH_HEADER_PATTERN = Pattern.compile("=+|\\s*Native Crash Reporting|Got a .* while executing native code.*|a fatal error in the mono runtime.*|used by your application\\.");
    /** What the scripts of the game were doing during a crash. Unlike other errors, this is not repeated. */
    private static final String MANAGED_STACK_LINE = "Managed Stacktrace:";
    private static final int MAX_MANAGED_CALLERS = 12;
    private static final String CRASH_LINE = "Crash!!!";
    private static final Pattern MODULE_PATTERN = Pattern.compile(".*:([^:\\\\/]+) \\(([0-9A-Fa-f]{8,16})\\), size: (\\d+) .*");
    private static final Pattern FRAME_PATTERN = Pattern.compile("0x([0-9A-Fa-f]{8,16}) \\((.*?)\\) (.*)");

    private static class Error {
        private int count = 0;
        private final int maxCallers;
        private final ArrayList<String> callers = new ArrayList<>();

        private Error(int maxCallers) {
            this.maxCallers = maxCallers;
        }

        private void addCaller(String caller) {
            if (count <= 1 && callers.size() < maxCallers) callers.add(caller);
        }
    }

    private static class Module {
        private String name;
        private long size;
    }

    /** Returns the newest log file that has been written since the time in milliseconds, or null. */
    public static File find(File userDir, long since) {
        File result = null;
        for (File companyDir : listDirs(new File(userDir, "AppData/LocalLow"))) {
            for (File productDir : listDirs(companyDir)) {
                for (String name : NAMES) {
                    File file = new File(productDir, name);
                    if (file.lastModified() >= since && (result == null || file.lastModified() > result.lastModified())) result = file;
                }
            }
        }
        return result;
    }

    static File[] listDirs(File dir) {
        File[] files = dir.listFiles(File::isDirectory);
        return files != null ? files : new File[0];
    }

    /**
     * Returns the lines that help to find out what went wrong. The whole file can have thousands of lines, but a person
     * should be able to send the result as a message.
     */
    public static List<String> summarize(File file) {
        ArrayList<String> startLines = new ArrayList<>();
        LinkedHashMap<String, Error> errors = new LinkedHashMap<>();
        ArrayDeque<String> lastLines = new ArrayDeque<>();
        TreeMap<Long, Module> modules = new TreeMap<>();
        ArrayList<Matcher> frames = new ArrayList<>();
        boolean crashed = false;
        int lineCount = 0, otherErrorCount = 0;
        Error managedStack = new Error(MAX_MANAGED_CALLERS), lastError = null;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; lineCount++) {
                if (crashed) {
                    readCrashLine(line, modules, frames);
                    continue;
                }
                if (line.equals(CRASH_LINE)) {
                    crashed = true;
                    continue;
                }
                if (line.trim().isEmpty()) lastError = null;
                if (line.trim().isEmpty() || CRASH_HEADER_PATTERN.matcher(line).matches()) continue;
                if (line.trim().equals(MANAGED_STACK_LINE)) {
                    lastError = managedStack;
                    continue;
                }

                Matcher caller = CALLER_PATTERN.matcher(line);
                if (caller.matches()) {
                    if (lastError != null) lastError.addCaller(caller.group(1));
                    continue;
                }
                if (SCRIPT_CALLER_PATTERN.matcher(line).matches()) {
                    if (lastError != null && !line.startsWith("UnityEngine.")) lastError.addCaller(line);
                    continue;
                }

                if (ERROR_PATTERN.matcher(line).matches()) {
                    lastError = errors.get(line);
                    if (lastError == null && errors.size() < MAX_ERRORS) errors.put(line, lastError = new Error(MAX_CALLERS));
                    if (lastError != null) {
                        lastError.count++;
                    }
                    else otherErrorCount++;
                }
                else if (START_PATTERN.matcher(line).matches() && startLines.size() < MAX_START_LINES) startLines.add(line);

                if (lastLines.size() == MAX_LAST_LINES) lastLines.removeFirst();
                lastLines.addLast(line);
            }
        }
        catch (IOException e) {
            lastLines.addLast(e.toString());
        }

        ArrayList<String> result = new ArrayList<>();
        result.add(file.getName()+": "+lineCount+" lines"+(crashed ? ", crashed" : ""));
        for (String line : startLines) result.add("| "+shorten(line));
        for (Map.Entry<String, Error> entry : errors.entrySet()) {
            Error error = entry.getValue();
            result.add("! "+(error.count > 1 ? error.count+"x " : "")+shorten(entry.getKey()));
            for (String caller : error.callers) result.add("    "+shorten(caller));
        }
        if (otherErrorCount > 0) result.add("! "+otherErrorCount+" more");
        result.add("Last lines:");
        for (String line : lastLines) result.add("| "+shorten(line));
        if (!managedStack.callers.isEmpty()) result.add("Scripts:");
        for (String caller : managedStack.callers) result.add("    "+shorten(caller));
        addStack(result, modules, frames);
        return result;
    }

    private static String shorten(String line) {
        line = line.trim();
        return line.length() > MAX_LINE_LENGTH ? line.substring(0, MAX_LINE_LENGTH) : line;
    }

    /** After an error, the engine writes where all modules are and which functions were active. */
    private static void readCrashLine(String line, Map<Long, Module> modules, List<Matcher> frames) {
        Matcher frame = FRAME_PATTERN.matcher(line);
        if (frame.matches()) {
            if (frames.size() < MAX_FRAMES) frames.add(frame);
            return;
        }
        Matcher matcher = MODULE_PATTERN.matcher(line);
        if (!matcher.matches()) return;
        Module module = new Module();
        module.name = matcher.group(1);
        module.size = Long.parseLong(matcher.group(3));
        modules.put(Long.parseUnsignedLong(matcher.group(2), 16), module);
    }

    /** The names of the functions are not known here, but they can be found from their positions in the modules. */
    private static void addStack(List<String> result, TreeMap<Long, Module> modules, List<Matcher> frames) {
        StringBuilder stack = new StringBuilder("Stack:");
        Module lastModule = null;
        for (Matcher frame : frames) {
            long address = Long.parseUnsignedLong(frame.group(1), 16);
            Map.Entry<Long, Module> entry = modules.floorEntry(address);
            Module module = entry != null && address - entry.getKey() < entry.getValue().size ? entry.getValue() : null;
            String function = frame.group(3);

            String description;
            if (module != null) {
                description = (module != lastModule ? module.name : "")+"+"+Long.toHexString(address - entry.getKey());
            }
            else description = function.startsWith("(function-name") ? Long.toHexString(address) : function.trim();
            lastModule = module;

            if (stack.length() + 1 + description.length() > MAX_LINE_LENGTH) {
                result.add(stack.toString());
                stack = new StringBuilder("      ");
            }
            stack.append(' ').append(description);
        }
        if (!frames.isEmpty()) result.add(stack.toString());
    }
}
