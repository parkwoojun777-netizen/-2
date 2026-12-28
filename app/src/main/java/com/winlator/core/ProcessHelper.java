package com.winlator.core;

import android.os.Process;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import androidx.annotation.NonNull;

import com.winlator.MainActivity;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public abstract class ProcessHelper {
    public enum PState {RUNNING, SLEEPING, WAITING, ZOMBIE, STOPPED, DEAD, OTHER}
    private static final ArrayList<Callback<String>> debugCallbacks = new ArrayList<>();

    public static class PStat {
        public int pid = 0;
        public String name = "";
        public String shortName = "";
        public PState state = PState.OTHER;
        public int parentPID = 0;
        /** The CPU time that it has used so far, in units of 10 ms. */
        public long cpuTicks = 0;
        public boolean guestProcess = false;

        @NonNull
        @Override
        public String toString() {
            return pid+" "+name+" "+state+" "+parentPID+" "+guestProcess;
        }
    }

    public static void suspendProcess(int pid) {
        Process.sendSignal(pid, OsConstants.SIGSTOP);
    }

    public static void resumeProcess(int pid) {
        Process.sendSignal(pid, OsConstants.SIGCONT);
    }

    public static void killProcess(int pid) {
        Process.sendSignal(pid, OsConstants.SIGKILL);
    }

    /**
     * Ends a Windows program after Box64 has saved the code that it has translated. If another thread than the main one
     * received the signal, only this thread would end and the program would go on.
     */
    public static void quitProcess(int pid) {
        Signals.sendToMainThread(pid, OsConstants.SIGQUIT);
    }

    /** Ends wineserver after it has saved the registry. */
    public static void terminateProcess(int pid) {
        Process.sendSignal(pid, OsConstants.SIGTERM);
    }

    public static int exec(String command) {
        return exec(command, null);
    }

    public static int exec(String command, EnvVars envVars) {
        return exec(command, envVars, null);
    }

    public static int exec(String command, EnvVars envVars, File workingDir) {
        return exec(command, envVars, workingDir, null);
    }

    public static int exec(String command, EnvVars envVars, File workingDir, Callback<Integer> terminationCallback) {
        int pid = -1;
        try {
            ProcessBuilder processBuilder = (new ProcessBuilder(splitCommand(command))).directory(workingDir);
            if (debugCallbacks.isEmpty()) processBuilder.redirectOutput(new File("/dev/null")).redirectErrorStream(true);

            Map<String, String> environment = processBuilder.environment();
            for (String name : envVars) environment.put(name, envVars.get(name));

            java.lang.Process process = start(processBuilder);
            Field pidField = process.getClass().getDeclaredField("pid");
            pidField.setAccessible(true);
            pid = pidField.getInt(process);
            pidField.setAccessible(false);

            if (!debugCallbacks.isEmpty()) {
                createDebugThread(process.getInputStream());
                createDebugThread(process.getErrorStream());
            }

            if (terminationCallback != null) createWaitForThread(process, terminationCallback);
        }
        catch (Exception e) {
            ErrorLog.add("exec", e);
        }
        return pid;
    }

    /** Tells what keeps the device from starting a program although the file is there. */
    public static String describeFailedExec(File file) {
        File loader = new File(ElfHelper.getInterpreter(file));
        return "user "+Process.myUid() / 100000+" "+getSecurityLabel(Process.myPid())+", program "+describeFile(file)+" "+tryExec(file, "--version")+
            ", loader "+loader+" "+describeFile(loader)+" "+tryExec(loader, "--version")+", system "+tryExec(new File("/system/bin/true"));
    }

    private static String getSecurityLabel(int pid) {
        byte[] content = FileUtils.read(new File("/proc/"+pid+"/attr/current"));
        return content != null ? new String(content).trim() : "?";
    }

    private static String describeFile(File file) {
        try {
            String path = file.getPath();
            StructStat stat = Os.stat(path);
            String mountFlags = Long.toHexString(Os.statvfs(path).f_flag);
            return Integer.toOctalString(stat.st_mode)+" "+stat.st_uid+" "+(new String(Os.getxattr(path, "security.selinux"))).trim()+" "+mountFlags;
        }
        catch (ErrnoException e) {
            return OsConstants.errnoName(e.errno);
        }
    }

    private static String tryExec(File file, String... arguments) {
        ArrayList<String> command = new ArrayList<>();
        command.add(file.getPath());
        Collections.addAll(command, arguments);
        try {
            java.lang.Process process = (new ProcessBuilder(command)).redirectErrorStream(true).redirectOutput(new File("/dev/null")).start();
            if (process.waitFor(2, TimeUnit.SECONDS)) return "= "+process.exitValue();
            process.destroy();
            return "= running";
        }
        catch (IOException e) {
            return "= "+(e.getCause() != null ? e.getCause() : e).getMessage();
        }
        catch (InterruptedException e) {
            return "= ?";
        }
    }

    /**
     * Android blocks SIGQUIT in all threads of an app, and so it would be in Wine. But wineserver ends threads and
     * processes with this signal, and Box64 saves the translated code when it arrives.
     */
    private static java.lang.Process start(ProcessBuilder processBuilder) throws IOException {
        boolean blocked = Signals.setBlocked(OsConstants.SIGQUIT, false);
        try {
            return processBuilder.start();
        }
        finally {
            if (blocked) Signals.setBlocked(OsConstants.SIGQUIT, true);
        }
    }

    private static void createDebugThread(final InputStream inputStream) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (debugCallbacks) {
                        if (!debugCallbacks.isEmpty()) {
                            for (Callback<String> callback : debugCallbacks) callback.call(line);
                        }
                        else if (MainActivity.DEBUG_MODE) System.out.println(line);
                    }
                }
            }
            catch (IOException e) {}
        });
    }

    private static void createWaitForThread(java.lang.Process process, final Callback<Integer> terminationCallback) {
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                int status = process.waitFor();
                terminationCallback.call(status);
            }
            catch (InterruptedException e) {}
        });
    }

    public static void removeAllDebugCallbacks() {
        synchronized (debugCallbacks) {
            debugCallbacks.clear();
        }
    }

    public static void addDebugCallback(Callback<String> callback) {
        synchronized (debugCallbacks) {
            if (!debugCallbacks.contains(callback)) debugCallbacks.add(callback);
        }
    }

    public static void removeDebugCallback(Callback<String> callback) {
        synchronized (debugCallbacks) {
            debugCallbacks.remove(callback);
        }
    }

    public static String[] splitCommand(String command) {
        ArrayList<String> result = new ArrayList<>();
        boolean startedQuotes = false;
        String value = "";
        char currChar, nextChar;
        for (int i = 0, count = command.length(); i < count; i++) {
            currChar = command.charAt(i);

            if (startedQuotes) {
                if (currChar == '"') {
                    startedQuotes = false;
                    if (!value.isEmpty()) {
                        value += '"';
                        result.add(value);
                        value = "";
                    }
                }
                else value += currChar;
            }
            else if (currChar == '"') {
                startedQuotes = true;
                value += '"';
            }
            else {
                nextChar = i < count-1 ? command.charAt(i+1) : '\0';
                if (currChar == ' ' || (currChar == '\\' && nextChar == ' ')) {
                    if (currChar == '\\') {
                        value += ' ';
                        i++;
                    }
                    else if (!value.isEmpty()) {
                        result.add(value);
                        value = "";
                    }
                }
                else {
                    value += currChar;
                    if (i == count-1) {
                        result.add(value);
                        value = "";
                    }
                }
            }
        }

        return result.toArray(new String[0]);
    }

    public static String getAffinityMaskAsHexString(String cpuList) {
        String[] values = cpuList.split(",");
        int affinityMask = 0;
        for (String value : values) {
            byte index = Byte.parseByte(value);
            affinityMask |= (int)Math.pow(2, index);
        }
        return Integer.toHexString(affinityMask);
    }

    public static int getAffinityMask(String cpuList) {
        if (cpuList == null || cpuList.isEmpty()) return 0;
        String[] values = cpuList.split(",");
        int affinityMask = 0;
        for (String value : values) {
            byte index = Byte.parseByte(value);
            affinityMask |= (int)Math.pow(2, index);
        }
        return affinityMask;
    }

    public static int getAffinityMask(boolean[] cpuList) {
        int affinityMask = 0;
        for (int i = 0; i < cpuList.length; i++) {
            if (cpuList[i]) affinityMask |= (int)Math.pow(2, i);
        }
        return affinityMask;
    }

    public static int getAffinityMask(int from, int to) {
        int affinityMask = 0;
        for (int i = from; i < to; i++) affinityMask |= (int)Math.pow(2, i);
        return affinityMask;
    }

    public static long getMemoryUsage(int pid) {
        try (Scanner scanner = new Scanner(new FileInputStream("/proc/"+pid+"/statm"))) {
            byte index = 0;
            long vmSize = 0;
            long resident = 0;

            while (scanner.hasNext() && index < 2) {
                byte column = index++;
                if (column == 0) {
                    vmSize = scanner.nextLong();
                }
                else resident = scanner.nextLong();
            }

            return (resident * Os.sysconf(OsConstants._SC_PAGESIZE));
        }
        catch (Exception e) {
            return 0;
        }
    }

    public static String getProcessName(int pid) {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/"+pid+"/cmdline"))) {
            StringBuilder result = new StringBuilder();
            int chr;
            while ((chr = reader.read()) != -1 && chr != 0) {
                result.append((char)chr);
            }
            return result.length() > 0 && result.charAt(0) == '/' ? FileUtils.getName(result.toString()) : result.toString();
        }
        catch (IOException e) {
            return "";
        }
    }

    public static List<String> getProcessCmdLine(int pid) {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/"+pid+"/cmdline"))) {
            StringBuilder sb = new StringBuilder();
            ArrayList<String> result = new ArrayList<>();

            int charsRead;
            char[] chars = new char[64];
            while ((charsRead = reader.read(chars)) != -1) {
                for (int i = 0; i < charsRead; i++) {
                    if (chars[i] == '\0') {
                        if (sb.length() == 0) break;
                        result.add(sb.toString());
                        sb = new StringBuilder();
                    }
                    else sb.append(chars[i]);
                }
            }
            return result;
        }
        catch (IOException e) {
            return Collections.emptyList();
        }
    }

    /** The processes that Android shows to this app, which are only its own ones. */
    private static List<PStat> getProcesses() {
        String[] names = (new File("/proc")).list((file, name) -> name.matches("[0-9]+"));
        ArrayList<PStat> result = new ArrayList<>();
        if (names != null) {
            for (String name : names) {
                PStat pstat = getProcess(Integer.parseInt(name));
                if (pstat != null) result.add(pstat);
            }
        }
        return result;
    }

    /** Returns null if there is no such process. */
    public static PStat getProcess(int pid) {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/"+pid+"/stat"))) {
            // pid (name) state parentPID ... - the name can contain spaces and parentheses
            String line = reader.readLine();
            int nameStart = line.indexOf('(') + 1;
            int nameEnd = line.lastIndexOf(')');
            String[] values = line.substring(nameEnd + 2).split(" ");

            PStat pstat = new PStat();
            pstat.pid = pid;
            pstat.shortName = line.substring(nameStart, nameEnd);
            pstat.parentPID = Integer.parseInt(values[1]);
            pstat.cpuTicks = Long.parseLong(values[11]) + Long.parseLong(values[12]);

            switch (values[0]) {
                case "R":
                    pstat.state = PState.RUNNING;
                    break;
                case "S":
                    pstat.state = PState.SLEEPING;
                    break;
                case "D":
                    pstat.state = PState.WAITING;
                    break;
                case "Z":
                    pstat.state = PState.ZOMBIE;
                    break;
                case "T":
                    pstat.state = PState.STOPPED;
                    break;
                case "X":
                    pstat.state = PState.DEAD;
                    break;
            }

            pstat.name = getProcessName(pid);
            if (pstat.name.isEmpty()) pstat.name = pstat.shortName;
            // Box64 and Wine set both names, but the short one has only 15 characters.
            pstat.guestProcess = isGuestName(pstat.name) || isGuestName(pstat.shortName);
            return pstat;
        }
        catch (Exception e) {
            return null;
        }
    }

    private static boolean isGuestName(String name) {
        return name.contains("wine") || name.contains(".exe");
    }

    /** All processes of Wine, wherever they are in the process tree. */
    public static List<PStat> getGuestProcesses() {
        ArrayList<PStat> result = new ArrayList<>();
        for (PStat process : getProcesses()) {
            if (process.guestProcess) result.add(process);
        }
        return result;
    }

    /** The CPU time that all processes of Wine have used so far, in units of 10 ms. */
    public static long getGuestCpuTicks() {
        long result = 0;
        for (PStat process : getGuestProcesses()) result += process.cpuTicks;
        return result;
    }

    public static List<PStat> getChildProcesses() {
        int parentPID = Os.getpid();
        ArrayList<PStat> result = new ArrayList<>();
        for (PStat process : getProcesses()) {
            if (process.parentPID == parentPID || process.pid > parentPID) result.add(process);
        }
        return result;
    }

    /** A process whose main thread has ended counts as not running, even if some of its other threads are left. */
    public static boolean isRunning(int pid) {
        PStat process = getProcess(pid);
        return process != null && process.state != PState.ZOMBIE && process.state != PState.DEAD;
    }
}
