package com.winlator.xenvironment.components;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;

import androidx.preference.PreferenceManager;

import com.winlator.box64.Box64Preset;
import com.winlator.box64.Box64PresetManager;
import com.winlator.core.Callback;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.ErrorLog;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.LocaleHelper;
import com.winlator.core.ProcessHelper;
import com.winlator.widget.LogView;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.EnvironmentComponent;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class GuestProgramLauncherComponent extends EnvironmentComponent {
    /** In MiB. Box64 removes the oldest files when the limit is reached. */
    private static final int MAX_CODE_CACHE_SIZE = 1024;
    public static final int NOT_STARTED = -1;
    private String guestExecutable;
    private static int pid = -1;
    private EnvVars envVars;
    private String box64Preset = Box64Preset.CONSERVATIVE;
    /** Called with the exit status of the program, or with {@link #NOT_STARTED}. */
    private Callback<Integer> terminationCallback;
    private static final Object lock = new Object();

    @Override
    public void start() {
        boolean started;
        synchronized (lock) {
            stop();
            // Programs that are left from an earlier session would only slow down the new ones.
            List<ProcessHelper.PStat> processes = ProcessHelper.getGuestProcesses();
            for (ProcessHelper.PStat process : processes) ProcessHelper.killProcess(process.pid);
            waitForProcesses(processes, 1000);

            extractBox64File(false);
            copyDefaultBox64RCFile();
            copySignalFixLibrary();
            pid = execGuestProgram();
            if (pid == -1) {
                // The file can be damaged, for example because the storage was full.
                extractBox64File(true);
                pid = execGuestProgram();
                if (pid == -1) ErrorLog.add(ProcessHelper.describeFailedExec(getBox64File(environment.getRootFS())));
            }
            started = pid != -1;
        }

        // There is no process whose end could be noticed.
        if (!started && terminationCallback != null) terminationCallback.call(NOT_STARTED);
    }

    @Override
    public void stop() {
        synchronized (lock) {
            if (pid != -1) {
                Process.killProcess(pid);
                pid = -1;
            }
        }
    }

    /**
     * Ends all Windows programs so that nothing gets lost: Box64 saves the code that it has translated and wineserver
     * the registry, where Unity games keep their settings. Killing the processes would skip both. This can take a few
     * seconds, therefore it must not be called on the UI thread.
     */
    public void shutdown() {
        synchronized (lock) {
            // The end of the programs is expected from now on, and they must not be suspended any more.
            terminationCallback = null;
            pid = -1;
        }

        ArrayList<ProcessHelper.PStat> programs = new ArrayList<>();
        ArrayList<ProcessHelper.PStat> servers = new ArrayList<>();
        for (ProcessHelper.PStat process : ProcessHelper.getGuestProcesses()) {
            // A suspended process does not react to other signals.
            if (process.state == ProcessHelper.PState.STOPPED) ProcessHelper.resumeProcess(process.pid);
            (process.name.contains("wineserver") ? servers : programs).add(process);
        }

        // The programs cannot go on without their server, so it comes last.
        for (ProcessHelper.PStat process : programs) ProcessHelper.quitProcess(process.pid);
        waitForProcesses(programs, 6000);
        for (ProcessHelper.PStat process : servers) ProcessHelper.terminateProcess(process.pid);
        waitForProcesses(servers, 3000);
        for (ProcessHelper.PStat process : ProcessHelper.getGuestProcesses()) ProcessHelper.killProcess(process.pid);
    }

    /** Ends all Windows programs at once, without giving them the time to save anything. */
    public void kill() {
        synchronized (lock) {
            terminationCallback = null;
            pid = -1;
        }

        List<ProcessHelper.PStat> processes = ProcessHelper.getGuestProcesses();
        for (ProcessHelper.PStat process : processes) ProcessHelper.killProcess(process.pid);
        waitForProcesses(processes, 1000);
    }

    private static void waitForProcesses(List<ProcessHelper.PStat> processes, int timeout) {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        for (ProcessHelper.PStat process : processes) {
            while (ProcessHelper.isRunning(process.pid) && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(20);
        }
    }

    private static File getCodeCacheDir(RootFS rootFS) {
        return new File(rootFS.getRootDir(), RootFS.USER_CACHE_PATH+"/box64");
    }

    /** Tells if the programs of the active container have already been translated by an earlier start. */
    public static boolean hasCodeCache(RootFS rootFS) {
        return !FileUtils.isEmpty(getCodeCacheDir(rootFS));
    }

    /** Makes the next start translate all programs again, in case the saved code is the reason for a failure. */
    public static void clearCodeCache(RootFS rootFS) {
        FileUtils.clear(getCodeCacheDir(rootFS));
    }

    public Callback<Integer> getTerminationCallback() {
        return terminationCallback;
    }

    public void setTerminationCallback(Callback<Integer> terminationCallback) {
        this.terminationCallback = terminationCallback;
    }

    public String getGuestExecutable() {
        return guestExecutable;
    }

    public void setGuestExecutable(String guestExecutable) {
        this.guestExecutable = guestExecutable;
    }

    public EnvVars getEnvVars() {
        return envVars;
    }

    public void setEnvVars(EnvVars envVars) {
        this.envVars = envVars;
    }

    public String getBox64Preset() {
        return box64Preset;
    }

    public void setBox64Preset(String box64Preset) {
        this.box64Preset = box64Preset;
    }

    private int execGuestProgram() {
        RootFS rootFS = environment.getRootFS();
        File rootDir = rootFS.getRootDir();

        EnvVars envVars = new EnvVars();
        addBox64EnvVars(envVars);
        LocaleHelper.setEnvVars(envVars);

        envVars.put("HOME", rootDir+RootFS.HOME_PATH);
        envVars.put("USER", RootFS.USER);
        envVars.put("TMPDIR", rootDir+"/tmp");
        envVars.put("DISPLAY", ":0");
        envVars.put("PATH", rootDir+rootFS.getWinePath()+"/bin:"+rootDir+"/usr/local/bin:"+rootDir+"/usr/bin");
        envVars.put("LD_LIBRARY_PATH", rootFS.getLibDir().getPath());
        File signalFixLibrary = getSignalFixLibrary(rootFS);
        if (signalFixLibrary.isFile()) envVars.put("LD_PRELOAD", signalFixLibrary.getPath());
        envVars.put("BOX64_LD_LIBRARY_PATH", rootDir+"/lib/x86_64-linux-gnu");
        envVars.put("ANDROID_SYSVSHM_SERVER", rootDir+UnixSocketConfig.SYSVSHM_SERVER_PATH);

        if (this.envVars != null) envVars.putAll(this.envVars);

        File shmDir = new File(rootDir, "/tmp/shm");
        if (!shmDir.isDirectory()) shmDir.mkdirs();

        String command = getBox64File(rootFS)+" "+guestExecutable;

        return ProcessHelper.exec(command, envVars, rootDir, (status) -> {
            Callback<Integer> callback;
            synchronized (lock) {
                pid = -1;
                callback = terminationCallback;
            }
            if (callback != null) callback.call(status);
        });
    }

    public static File getBox64File(RootFS rootFS) {
        return new File(rootFS.getRootDir(), "/usr/local/bin/box64");
    }

    private void extractBox64File(boolean force) {
        Context context = environment.getContext();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String box64Version = preferences.getString("box64_version", DefaultVersion.BOX64);
        String currentBox64Version = preferences.getString("current_box64_version", "");

        if (force || !box64Version.equals(currentBox64Version) || !getBox64File(environment.getRootFS()).canExecute()) {
            boolean success = GeneralComponents.extractFile(GeneralComponents.Type.BOX64, context, box64Version, DefaultVersion.BOX64);
            // Without the version, the next start tries it again.
            preferences.edit().putString("current_box64_version", success ? box64Version : "").apply();
            if (!success) ErrorLog.add("Box64 "+box64Version+" could not be unpacked");
        }
    }

    private void copyDefaultBox64RCFile() {
        Context context = environment.getContext();
        RootFS rootFS = environment.getRootFS();
        FileUtils.copy(context, "box64/default.box64rc", new File(rootFS.getRootDir(), "/etc/config.box64rc"));
    }

    /** Without this library, games hang when Box64 handles certain signals. The source is in app/src/main/cpp/sigfix. */
    private void copySignalFixLibrary() {
        File file = getSignalFixLibrary(environment.getRootFS());
        FileUtils.copy(environment.getContext(), "box64/"+file.getName(), file);
    }

    private static File getSignalFixLibrary(RootFS rootFS) {
        return new File(rootFS.getLibDir(), "libsigfix.so");
    }

    private void addBox64EnvVars(EnvVars envVars) {
        Context context = environment.getContext();
        RootFS rootFS = environment.getRootFS();
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        int box64Logs = preferences.getInt("box64_logs", 0);
        boolean saveToFile = preferences.getBoolean("save_logs_to_file", false);

        envVars.put("BOX64_NOBANNER", box64Logs >= 1 ? "0" : "1");
        envVars.put("BOX64_DYNAREC", "1");
        // Box64 keeps the translated code of the Windows programs in ~/.cache/box64, which makes the next start faster.
        envVars.put("BOX64_DYNACACHE", "1");
        envVars.put("BOX64_DYNACACHE_LIMIT", String.valueOf(MAX_CODE_CACHE_SIZE));
        envVars.put("BOX64_DYNAREC_NOHOSTEXT", "lrcpc2");

        if (box64Logs >= 1) {
            envVars.put("BOX64_LOG", "1");
            envVars.put("BOX64_DYNAREC_MISSING", "1");

            if (box64Logs == 2) {
                envVars.put("BOX64_SHOWSEGV", "1");
                envVars.put("BOX64_DLSYM_ERROR", "1");
                envVars.put("BOX64_TRACE_FILE", "stderr");

                if (saveToFile) {
                    File parent = (new File(preferences.getString("log_file", LogView.getLogFile().getPath()))).getParentFile();
                    if (parent != null && parent.isDirectory()) {
                        File traceDir = new File(parent, "trace");
                        if (!traceDir.isDirectory()) traceDir.mkdirs();
                        FileUtils.clear(traceDir);

                        envVars.put("BOX64_TRACE_FILE", traceDir+"/box64-%pid.txt");
                    }
                }
            }
        }

        envVars.putAll(Box64PresetManager.getEnvVars(context, box64Preset));

        File box64RCFile = new File(rootFS.getRootDir(), "/etc/config.box64rc");
        envVars.put("BOX64_RCFILE", box64RCFile.getPath());
    }

    @Override
    public void onPause() {
        synchronized (lock) {
            if (pid != -1) {
                List<ProcessHelper.PStat> processes = ProcessHelper.getChildProcesses();
                for (int i = processes.size()-1; i >= 0; i--) {
                    ProcessHelper.PStat process = processes.get(i);
                    if (process.guestProcess && process.state != ProcessHelper.PState.STOPPED) {
                        ProcessHelper.suspendProcess(process.pid);
                    }
                }
            }
        }
    }

    @Override
    public void onResume() {
        synchronized (lock) {
            if (pid != -1) {
                List<ProcessHelper.PStat> processes = ProcessHelper.getChildProcesses();
                for (int i = 0; i < processes.size(); i++) {
                    ProcessHelper.PStat process = processes.get(i);
                    if (process.guestProcess && process.state == ProcessHelper.PState.STOPPED) {
                        ProcessHelper.resumeProcess(process.pid);
                    }
                }
            }
        }
    }
}