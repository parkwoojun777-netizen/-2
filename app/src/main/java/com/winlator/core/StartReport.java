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
 * Describes the device and the state of all parts of the app when a program does not start, as a text that the user can
 * read and send. Nothing is sent by the app itself.
 */
public abstract class StartReport {
    private static final int MAX_LENGTH = 7000;
    private static final int MAX_LINE_LENGTH = 200;
    private static final int MAX_OUTPUT_LINES = 15;
    private static final int MAX_PROCESSES = 14;
    private static final int MAX_STACK_DEPTH = 5;
    private static final ArrayDeque<String> output = new ArrayDeque<>();

    /** Remembers the last lines that the programs have written. */
    public static void addOutput(String line) {
        synchronized (output) {
            if (output.size() == MAX_OUTPUT_LINES) output.removeFirst();
            output.addLast(line);
        }
    }

    /** The log file of the program is added if it is not null. */
    public static String create(Context context, String session, XServer xServer, boolean usesVortek, File logFile) {
        ArrayList<String> lines = new ArrayList<>();
        lines.add(session);
        addPart(lines, () -> addDevice(lines, context));
        addPart(lines, () -> lines.add("X11: "+xServer.describeLastRequest()));
        if (usesVortek) addPart(lines, () -> lines.add("Vulkan: "+VortekRendererComponent.describeCurrentRequests()));
        addPart(lines, () -> addProcesses(lines, context));
        for (String entry : ErrorLog.getEntries()) lines.add("! "+entry);
        synchronized (output) {
            for (String line : output) lines.add("> "+line);
        }
        if (logFile != null) addPart(lines, () -> addLogFile(lines, logFile));
        addPart(lines, () -> addThreads(lines));

        StringBuilder report = new StringBuilder();
        for (String line : lines) {
            report.append(line, 0, Math.min(line.length(), line.startsWith("!") ? 3 * MAX_LINE_LENGTH : MAX_LINE_LENGTH)).append('\n');
        }
        return report.substring(0, Math.min(report.length(), MAX_LENGTH)).trim();
    }

    /** An incomplete report is better than none. */
    private static void addPart(List<String> lines, Runnable part) {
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

    private static void addDevice(List<String> lines, Context context) {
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

    private static void addProcesses(List<String> lines, Context context) {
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

    private static void addLogFile(List<String> lines, File logFile) {
        List<String> logLines = FileUtils.readLines(logFile);
        ArrayDeque<String> lastLines = new ArrayDeque<>();
        for (String line : logLines) {
            if (line.trim().isEmpty()) continue;
            if (lastLines.size() == MAX_OUTPUT_LINES) lastLines.removeFirst();
            lastLines.addLast(line.trim());
        }
        lines.add(logFile.getName()+": "+logLines.size()+" lines");
        for (String line : lastLines) lines.add("| "+line);
    }

    /** What the parts of the app are doing that answer the programs. */
    private static void addThreads(List<String> lines) {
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
