package com.winlator.core;

import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.system.Os;
import android.system.OsConstants;

import androidx.preference.PreferenceManager;

import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.unity.UnityCrashHandler;
import com.winlator.unity.UnityGame;
import com.winlator.unity.UnityGameScanner;
import com.winlator.unity.UnityGraphicsAPI;
import com.winlator.unity.UnityPlayerLog;
import com.winlator.win32.MiniDump;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xserver.XServer;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Describes the device, the program and the state of all parts of the app when a program does not start or crashes, as
 * a text that the user can read and send. Nothing is sent by the app itself.
 */
public class StartReport {
    private static final int MAX_LENGTH = 12000;
    private static final int MAX_LINE_LENGTH = 200;
    private static final int MAX_OUTPUT_LINES = 25;
    private static final int MAX_PROCESSES = 14;
    private static final int MAX_STACK_DEPTH = 5;
    private static final ArrayDeque<String> output = new ArrayDeque<>();
    private final ArrayList<String> lines = new ArrayList<>();

    public StartReport(String session) {
        lines.add(session);
    }

    /** Remembers the last lines that the programs have written. */
    public static void addOutput(String line) {
        synchronized (output) {
            if (output.size() == MAX_OUTPUT_LINES) output.removeFirst();
            output.addLast(line);
        }
    }

    @Override
    public String toString() {
        StringBuilder report = new StringBuilder();
        for (String line : lines) {
            report.append(line, 0, Math.min(line.length(), line.startsWith("!") ? 3 * MAX_LINE_LENGTH : MAX_LINE_LENGTH)).append('\n');
        }
        return report.substring(0, Math.min(report.length(), MAX_LENGTH)).trim();
    }

    /** An incomplete report is better than none. */
    private void addPart(Runnable part) {
        try {
            part.run();
        }
        catch (RuntimeException | LinkageError e) {
            lines.add("? "+e);
        }
    }

    public static void copyToClipboard(Context context, String report) {
        ClipboardManager clipboardManager = (ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboardManager.setPrimaryClip(ClipData.newPlainText("UniRun", report));
        AppUtils.showToast(context, R.string.start_report_copied);
    }

    public void addDevice(Context context) {
        addPart(() -> describeDevice(context));
    }

    /** The version, the graphics interfaces and the plugins of a Unity game decide what the app has to support. */
    public void addGame(Shortcut shortcut) {
        addPart(() -> {
            File executable = new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container));
            UnityGame game = UnityGameScanner.inspect(executable);
            lines.add("Game: "+(game != null ? "Unity "+game.unityVersion+", "+game.architecture+", "+game.scriptingBackend+", "+UnityGraphicsAPI.describe(executable)+", " : "")+
                shortcut.getExtra("execArgs"));

            StringBuilder line = new StringBuilder("Plugins:");
            for (String plugin : UnityGameScanner.findPlugins(executable)) {
                if (line.length() + 1 + plugin.length() > MAX_LINE_LENGTH) {
                    lines.add(line.toString());
                    line = new StringBuilder("  ");
                }
                line.append(' ').append(plugin);
            }
            if (line.toString().contains(" ")) lines.add(line.toString());
        });
    }

    /** What the program itself has saved about its start, or about its crash. */
    public void addGameFiles(File userDir, long since) {
        addPart(() -> {
            File logFile = UnityPlayerLog.find(userDir, since);
            if (logFile != null) lines.addAll(UnityPlayerLog.summarize(logFile));
        });
        addPart(() -> {
            File dumpFile = UnityCrashHandler.findDump(userDir, since);
            byte[] dump = dumpFile != null ? FileUtils.read(dumpFile) : null;
            if (dump != null) lines.addAll(MiniDump.describe(dump));
        });
    }

    /** What the programs and the app have reported. */
    public void addOutput() {
        for (String entry : ErrorLog.getEntries()) lines.add("! "+entry);
        synchronized (output) {
            for (String line : output) lines.add("> "+line);
        }
    }

    /** What the programs and the parts of the app that answer them are doing right now. */
    public void addState(Context context, XServer xServer, boolean usesVortek) {
        addPart(() -> lines.add("X11: "+xServer.describeLastRequest()));
        if (usesVortek) addPart(() -> lines.add("Vulkan: "+VortekRendererComponent.describeCurrentRequests()));
        addPart(() -> addProcesses(context));
        addPart(this::addThreads);
    }

    private void describeDevice(Context context) {
        String device = "UniRun "+getVersionName(context)+", "+Build.MANUFACTURER+" "+Build.MODEL+", Android "+Build.VERSION.RELEASE;
        int samsungVersion = getSamsungVersion();
        if (samsungVersion > 0) device += ", One UI "+samsungVersion / 10000+"."+samsungVersion % 10000 / 100;
        lines.add(device+", Linux "+System.getProperty("os.version")+", page size "+Os.sysconf(OsConstants._SC_PAGESIZE));

        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String chip = Build.HARDWARE+" / "+Build.BOARD;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) chip += " / "+Build.SOC_MODEL;
        lines.add(chip+", "+Runtime.getRuntime().availableProcessors()+" CPUs, "+preferences.getString("gpu_renderer", "?")+
            ", "+preferences.getString("gpu_version", "?"));

        ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
        ((ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memoryInfo);
        lines.add("RAM "+(memoryInfo.availMem >> 20)+" of "+(memoryInfo.totalMem >> 20)+" MB free"+
            (memoryInfo.lowMemory ? " (low)" : "")+", storage "+(context.getFilesDir().getUsableSpace() >> 20)+" MB free");
    }

    private static String getVersionName(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        }
        catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** For example 60100 for One UI 6.1, or 0 on the devices of other manufacturers. */
    private static int getSamsungVersion() {
        try {
            return Build.VERSION.class.getDeclaredField("SEM_PLATFORM_INT").getInt(null) - 90000;
        }
        catch (Exception e) {
            return 0;
        }
    }

    private void addProcesses(Context context) {
        File box64File = GuestProgramLauncherComponent.getBox64File(RootFS.find(context));
        List<ProcessHelper.PStat> processes = ProcessHelper.getChildProcesses();
        lines.add("Processes: "+processes.size()+(box64File.canExecute() ? "" : ", Box64 not executable ("+box64File.length()+" bytes)"));

        for (int i = 0; i < Math.min(processes.size(), MAX_PROCESSES); i++) {
            ProcessHelper.PStat process = processes.get(i);
            String name = process.name.substring(process.name.lastIndexOf('\\') + 1);
            String line = String.format(Locale.ENGLISH, "- %s %s %.1f s", name, process.state, process.cpuTicks / 100.0f);

            // Shows what the main thread waits for. Not every device lets an app read these files.
            String wchan = readProcFile(process.pid, "wchan");
            String syscall = readProcFile(process.pid, "syscall");
            if (wchan.length() > 1) line += " "+wchan;
            if (!syscall.isEmpty()) line += " #"+syscall.split(" ")[0];
            lines.add(line);
        }
    }

    private static String readProcFile(int pid, String name) {
        byte[] content = FileUtils.read(new File("/proc/"+pid+"/"+name));
        return content != null ? new String(content).trim() : "";
    }

    private void addThreads() {
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            if (entry.getKey() == Thread.currentThread()) continue;
            StackTraceElement[] stackTrace = entry.getValue();
            StringBuilder line = new StringBuilder("# "+entry.getKey().getName());
            boolean ownCode = false;
            for (int i = 0; i < Math.min(stackTrace.length, MAX_STACK_DEPTH); i++) {
                String className = stackTrace[i].getClassName();
                ownCode |= className.startsWith("com.winlator");
                line.append(" < ").append(className.substring(className.lastIndexOf('.') + 1)).append('.').append(stackTrace[i].getMethodName()).append(':').append(stackTrace[i].getLineNumber());
            }
            if (ownCode) lines.add(line.toString());
        }
    }
}
