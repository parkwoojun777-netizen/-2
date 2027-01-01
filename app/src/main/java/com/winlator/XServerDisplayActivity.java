package com.winlator;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.PictureInPictureParams;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.Spinner;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ProcessLifecycleOwner;
import androidx.preference.PreferenceManager;

import com.google.android.material.navigation.NavigationView;
import com.winlator.alsaserver.ALSAClient;
import com.winlator.box64.Box64Preset;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.PictureMode;
import com.winlator.container.SafeStart;
import com.winlator.container.Shortcut;
import com.winlator.contentdialog.ActiveWindowsDialog;
import com.winlator.contentdialog.AudioDriverConfigDialog;
import com.winlator.contentdialog.ContentDialog;
import com.winlator.contentdialog.DXVKConfigDialog;
import com.winlator.contentdialog.DebugDialog;
import com.winlator.contentdialog.ScreenEffectDialog;
import com.winlator.contentdialog.StartFailedDialog;
import com.winlator.contentdialog.TurnipConfigDialog;
import com.winlator.contentdialog.VKD3DConfigDialog;
import com.winlator.contentdialog.VirGLConfigDialog;
import com.winlator.contentdialog.WineD3DConfigDialog;
import com.winlator.core.AppUtils;
import com.winlator.core.AsianFonts;
import com.winlator.core.DataDirPatcher;
import com.winlator.core.DefaultVersion;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;
import com.winlator.core.KeyValueSet;
import com.winlator.core.LocaleHelper;
import com.winlator.core.PreloaderDialog;
import com.winlator.core.ProcessHelper;
import com.winlator.core.StartMonitor;
import com.winlator.core.StartReport;
import com.winlator.core.StringUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.Win32AppWorkarounds;
import com.winlator.core.WineInfo;
import com.winlator.core.WineInstaller;
import com.winlator.core.WineRegistryEditor;
import com.winlator.core.WineStartMenuCreator;
import com.winlator.core.WineThemeManager;
import com.winlator.core.WineUtils;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.ExternalController;
import com.winlator.inputcontrols.InputControlsManager;
import com.winlator.math.Mathf;
import com.winlator.renderer.GLRenderer;
import com.winlator.services.ForegroundService;
import com.winlator.unity.UnityCrashHandler;
import com.winlator.unity.UnityCrashMonitor;
import com.winlator.unity.UnityLauncher;
import com.winlator.widget.ControlsEditorToolbar;
import com.winlator.widget.FrameRating;
import com.winlator.widget.InputControlsView;
import com.winlator.widget.MagnifierView;
import com.winlator.widget.TouchpadView;
import com.winlator.widget.XServerView;
import com.winlator.winhandler.TaskManagerDialog;
import com.winlator.winhandler.WinHandler;
import com.winlator.xconnector.UnixSocketConfig;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.XEnvironment;
import com.winlator.xenvironment.components.ALSAServerComponent;
import com.winlator.xenvironment.components.GuestProgramLauncherComponent;
import com.winlator.xenvironment.components.NetworkInfoUpdateComponent;
import com.winlator.xenvironment.components.PulseAudioComponent;
import com.winlator.xenvironment.components.SysVSharedMemoryComponent;
import com.winlator.xenvironment.components.VirGLRendererComponent;
import com.winlator.xenvironment.components.VortekRendererComponent;
import com.winlator.xenvironment.components.XServerComponent;
import com.winlator.xserver.Atom;
import com.winlator.xserver.Property;
import com.winlator.xserver.ScreenInfo;
import com.winlator.xserver.Window;
import com.winlator.xserver.WindowManager;
import com.winlator.xserver.XServer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class XServerDisplayActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {
    private XServerView xServerView;
    private InputControlsView inputControlsView;
    private TouchpadView touchpadView;
    private XEnvironment environment;
    private DrawerLayout drawerLayout;
    private Container container;
    private XServer xServer;
    private InputControlsManager inputControlsManager;
    private RootFS rootFS;
    private FrameRating frameRating;
    private Runnable editInputControlsCallback;
    private Shortcut shortcut;
    private String[] graphicsDriver = {GraphicsDrivers.DEFAULT_VULKAN_DRIVER, GraphicsDrivers.DEFAULT_OPENGL_DRIVER};
    private String audioDriver = Container.DEFAULT_AUDIO_DRIVER;
    private String dxwrapper = Container.DEFAULT_DXWRAPPER;
    private ScreenInfo screenInfo = new ScreenInfo(Container.DEFAULT_SCREEN_SIZE);
    private KeyValueSet[] dxwrapperConfig;
    private KeyValueSet[] graphicsDriverConfig = {new KeyValueSet(), new KeyValueSet()};
    private KeyValueSet audioDriverConfig;
    private String wincomponents;
    private WineInfo wineInfo;
    private final EnvVars envVars = new EnvVars();
    private EnvVars overrideEnvVars;
    private ClipboardManager clipboardManager;
    private SharedPreferences preferences;
    private final WinHandler winHandler = new WinHandler(this);
    private float globalCursorSpeed = 1.0f;
    private boolean capturePointerOnExternalMouse = true;
    private ControlsEditorToolbar controlsEditorToolbar;
    private ControlsProfile originalControlsProfile;
    private MagnifierView magnifierView;
    private DebugDialog debugDialog;
    public int frameRatingWindowId = -1;
    private Win32AppWorkarounds win32AppWorkarounds;
    private String screenEffectProfile;
    private PreloaderDialog preloaderDialog;
    private boolean singleProgram = false;
    private volatile boolean programWindowShown = false;
    private volatile boolean programCrashed = false;
    private volatile boolean programsBlocked = false;
    private final AtomicBoolean programsEnded = new AtomicBoolean(false);
    private final AtomicBoolean exiting = new AtomicBoolean(false);
    /** The number of the starts before this one that have failed. */
    private static final String EXTRA_FAILED_STARTS = "failed_starts";
    private static final String EXTRA_SAFE_LEVEL = "safe_level";
    private static final String EXTRA_CRASHED = "crashed";
    private static final long MAX_START_TIME_IN_BACKGROUND = 10 * 60 * 1000;
    private static final long NORMAL_START_TIME = 2 * 60 * 1000;
    /** A program that crashes earlier is still loading, so that the user does not lose anything if it starts again. */
    private static final long MAX_LOADING_TIME = 60 * 1000;
    /** Nobody can use a program and close it again in this time. */
    private static final long MIN_USAGE_TIME = 10 * 1000;
    /** The crash handler of Unity normally needs one or two seconds to save the information about the error. */
    private static final long MAX_CRASH_HANDLER_TIME = 20 * 1000;
    /** Longer than the programs have to save their data. */
    private static final long MAX_CLOSE_TIME = 15000;
    private static final long MAX_KILL_TIME = 5000;
    private int failedStarts = 0;
    /** One of the levels of SafeStart. */
    private int safeLevel = SafeStart.NORMAL;
    private int maxSafeLevel = SafeStart.CAREFUL;
    /** The way of PictureMode that the user has chosen. */
    private int pictureMode = PictureMode.AUTOMATIC;
    private StartMonitor startMonitor;
    private UnityCrashMonitor crashMonitor;
    private PowerManager.WakeLock startWakeLock;
    private long startTime;
    private volatile long programWindowTime;
    private volatile String settingsDescription = "";
    private volatile boolean usesVortek = false;
    private boolean paused = false;
    private int pauseCount = 0;
    private long pauseTime = 0;
    private long lastPauseTime = 0;
    private boolean suspended = false;
    private Runnable pausedAction;
    private StartFailedDialog startFailedDialog;
    /** Shared by all instances, so that a session starts after the previous one has ended. */
    private static final ExecutorService sessionExecutor = Executors.newSingleThreadExecutor();

    @Override
    public void onCreate(Bundle savedInstanceState) {
        AppUtils.setActivityTheme(this);
        super.onCreate(savedInstanceState);
        AppUtils.hideSystemUI(this);
        AppUtils.keepScreenOn(this);
        setContentView(R.layout.xserver_display_activity);
        ForegroundService.startSession(this);

        preloaderDialog = new PreloaderDialog(this);
        preferences = PreferenceManager.getDefaultSharedPreferences(this);
        boolean useAndroidClipboardOnWine = preferences.getBoolean("use_android_clipboard_on_wine", false);
        clipboardManager = useAndroidClipboardOnWine ? (ClipboardManager)getSystemService(CLIPBOARD_SERVICE) : null;

        drawerLayout = findViewById(R.id.DrawerLayout);
        drawerLayout.setOnApplyWindowInsetsListener((view, windowInsets) -> windowInsets.replaceSystemWindowInsets(0, 0, 0, 0));
        drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);

        NavigationView navigationView = findViewById(R.id.NavigationView);
        ProcessHelper.removeAllDebugCallbacks();
        boolean enableLogs = preferences.getBoolean("enable_wine_debug", false) || preferences.getInt("box64_logs", 0) >= 1;
        if (enableLogs) ProcessHelper.addDebugCallback(debugDialog = new DebugDialog(this));
        Menu menu = navigationView.getMenu();
        menu.findItem(R.id.menu_item_logs).setVisible(enableLogs);
        navigationView.setNavigationItemSelectedListener(this);

        rootFS = RootFS.find(this);

        if (!isGenerateWineprefix()) {
            ContainerManager containerManager = new ContainerManager(this);
            container = containerManager.getContainerById(getIntent().getIntExtra("container_id", 0));
            containerManager.activateContainer(container);

            boolean wineprefixNeedsUpdate = container.getExtra("wineprefixNeedsUpdate").equals("t");
            if (wineprefixNeedsUpdate) {
                preloaderDialog.show(R.string.updating_system_files);
                WineUtils.updateWineprefix(this, (status) -> {
                    if (status == 0) {
                        container.putExtra("wineprefixNeedsUpdate", null);
                        container.putExtra("wincomponents", null);
                        container.saveData();
                        AppUtils.restartActivity(this);
                    }
                    else finish();
                });
                return;
            }

            win32AppWorkarounds = new Win32AppWorkarounds(this);

            String wineVersion = container.getWineVersion();
            wineInfo = WineInfo.fromIdentifier(this, wineVersion);

            if (wineInfo != WineInfo.MAIN_WINE_INFO) rootFS.setWinePath(wineInfo.path);

            String shortcutPath = getIntent().getStringExtra("shortcut_path");
            if (shortcutPath != null && !shortcutPath.isEmpty()) shortcut = new Shortcut(container, new File(shortcutPath));

            String graphicsDriver = container.getGraphicsDriver();
            audioDriver = container.getAudioDriver();
            String dxwrapper = container.getDXWrapper();
            wincomponents = container.getWinComponents();
            String dxwrapperConfig = container.getDXWrapperConfig();
            String graphicsDriverConfig = container.getGraphicsDriverConfig();
            audioDriverConfig = new KeyValueSet(container.getAudioDriverConfig());
            screenInfo = resolveScreenInfo(container.getScreenSize());

            if (shortcut != null) {
                graphicsDriver = shortcut.getExtra("graphicsDriver", container.getGraphicsDriver());
                audioDriver = shortcut.getExtra("audioDriver", container.getAudioDriver());
                dxwrapper = shortcut.getExtra("dxwrapper", container.getDXWrapper());
                wincomponents = shortcut.getExtra("wincomponents", container.getWinComponents());
                dxwrapperConfig = shortcut.getExtra("dxwrapperConfig", container.getDXWrapperConfig());
                graphicsDriverConfig = shortcut.getExtra("graphicsDriverConfig", container.getGraphicsDriverConfig());
                audioDriverConfig = new KeyValueSet(shortcut.getExtra("audioDriverConfig", container.getAudioDriverConfig()));
                screenInfo = resolveScreenInfo(shortcut.getExtra("screenSize", container.getScreenSize()));

                String dinputMapperType = shortcut.getExtra("dinputMapperType");
                if (!dinputMapperType.isEmpty()) winHandler.gamepadHandler.setDInputMapperType(Byte.parseByte(dinputMapperType));

                win32AppWorkarounds.applyStartupWorkarounds(!shortcut.wmClass.isEmpty() ? shortcut.wmClass : shortcut.path);
            }
            else {
                Intent intent = getIntent();
                if (intent.hasExtra("exec_path")) win32AppWorkarounds.applyStartupWorkarounds(FileUtils.getName(intent.getStringExtra("exec_path")));
            }

            this.graphicsDriver = GraphicsDrivers.parseIdentifiers(graphicsDriver);
            this.graphicsDriverConfig = GraphicsDrivers.parseConfigs(graphicsDriver, graphicsDriverConfig);

            this.dxwrapper = DXWrappers.parseIdentifier(dxwrapper);
            this.dxwrapperConfig = DXWrappers.parseConfigs(dxwrapper, dxwrapperConfig);

            failedStarts = getIntent().getIntExtra(EXTRA_FAILED_STARTS, 0);
            safeLevel = Math.max(getIntent().getIntExtra(EXTRA_SAFE_LEVEL, SafeStart.NORMAL), SafeStart.getLevel(shortcut));
            pictureMode = PictureMode.get(shortcut);
            menu.findItem(R.id.menu_item_fix_picture).setVisible(shortcut != null && this.graphicsDriver[0].equals(GraphicsDrivers.TURNIP));
            changeGraphicsForSafeLevel();
        }

        startTime = SystemClock.elapsedRealtime();
        preloaderDialog.startTimer();
        if (!isGenerateWineprefix()) {
            ProcessHelper.addDebugCallback(StartReport::addOutput);
            if (failedStarts > 0) {
                preloaderDialog.setHint(getIntent().getBooleanExtra(EXTRA_CRASHED, false) ? R.string.start_again_crash_hint : R.string.start_again_hint);
            }
            else if (!GuestProgramLauncherComponent.hasCodeCache(rootFS)) preloaderDialog.setHint(R.string.first_start_hint);
            preloaderDialog.show(R.string.starting_step_system_files);
            (new Handler(Looper.getMainLooper())).postDelayed(this::onStartSlow, NORMAL_START_TIME);

            startMonitor = new StartMonitor(this::onStartFailed);
            startMonitor.setSlow(safeLevel > SafeStart.NORMAL);

            // The start goes on if the user looks at something else or turns the screen off.
            startWakeLock = ((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "UniRun:Start");
            startWakeLock.setReferenceCounted(false);
            startWakeLock.acquire(MAX_START_TIME_IN_BACKGROUND);
        }
        else preloaderDialog.show(R.string.starting_up);

        inputControlsManager = new InputControlsManager(this);
        xServer = new XServer(this, screenInfo);
        xServer.setWinHandler(winHandler);
        singleProgram = shortcut != null || getIntent().hasExtra("exec_path");
        if (singleProgram) crashMonitor = new UnityCrashMonitor(container.getUserDir(), getStartTimeMillis(), this::onProgramCrashed);
        xServer.windowManager.addOnWindowModificationListener(new WindowManager.OnWindowModificationListener() {
            @Override
            public void onUpdateWindowContent(Window window) {
                if (!programWindowShown) checkProgramWindow(window);
                if (window.id == frameRatingWindowId) frameRating.update();
            }

            @Override
            public void onMapWindow(Window window) {
                if (UnityCrashHandler.isWindowClass(window.getClassName())) {
                    onProgramCrashed();
                }
                else if (!programWindowShown) checkProgramWindow(window);

                if (singleProgram && window.attributes.isViewable() && window.isDesktopWindow()) {
                    window.attributes.setViewable(false);
                    if (window.attributes.isEnabled()) window.disableAllDescendants();
                }

                if (win32AppWorkarounds != null) win32AppWorkarounds.applyWindowWorkarounds(window);
                changeFrameRatingVisibility(window, true);
            }

            @Override
            public void onUnmapWindow(Window window) {
                changeFrameRatingVisibility(window, false);
            }
        });

        setupUI();

        sessionExecutor.execute(() -> {
            if (!isGenerateWineprefix()) {
                setupWineSystemFiles();
                extractGraphicsDriverFiles();
                changeWineAudioDriver();
                if (exiting.get()) return;
                preloaderDialog.showOnUiThread(R.string.starting_step_windows);
                startMonitor.start();
                if (crashMonitor != null) crashMonitor.start();
            }
            setupXEnvironment();
            // If no window ever appears, the user can still get to the menu.
            runOnUiThread(() -> {
                if (exiting.get()) return;
                preloaderDialog.setOnCancelCallback(() -> drawerLayout.openDrawer(GravityCompat.START));
                // There were no programs to suspend until now.
                suspended = false;
                updateSuspension();
            });
        });
    }

    /**
     * Closes the start dialog when the first window appears. If the user has started a single program, the hidden
     * desktop of Wine does not count, because the screen would stay black until the window of the program is there.
     */
    private void checkProgramWindow(Window window) {
        if (!window.isRenderable() || window.getClassName().isEmpty() || (singleProgram && window.isDesktopWindow())) return;
        // This window tells that the program has failed. The start dialog stays until it is clear how to go on.
        if (UnityCrashHandler.isWindowClass(window.getClassName())) return;
        programWindowTime = SystemClock.elapsedRealtime();
        programWindowShown = true;
        updateCursorVisibility();
        preloaderDialog.closeOnUiThread();
        runOnUiThread(this::onProgramStarted);
    }

    private void onProgramStarted() {
        if (startMonitor != null) startMonitor.stop();
        if (startWakeLock != null) startWakeLock.release();
        if (exiting.get()) return;
        // It was only slow.
        if (startFailedDialog != null) startFailedDialog.dismiss();

        // From now on the program would play without the user.
        updateSuspension();
        if (suspended) ForegroundService.onProgramReady(this);
        // It can still fail as long as it loads its data.
        (new Handler(Looper.getMainLooper())).postDelayed(() -> {
            if (!programCrashed && !exiting.get()) SafeStart.onProgramStarted(shortcut, safeLevel);
        }, MAX_LOADING_TIME);
    }

    /**
     * Called when the crash handler of Unity shows its window or when the log of the program tells about a crash. The crash
     * handler saves information about the error and then ends, just like the program. But it could also hang.
     */
    private void onProgramCrashed() {
        if (!singleProgram || programCrashed || exiting.get()) return;
        programCrashed = true;
        if (startMonitor != null) startMonitor.stop();
        (new Handler(Looper.getMainLooper())).postDelayed(() -> Executors.newSingleThreadExecutor().execute(() -> onProgramEnded("crashed")), MAX_CRASH_HANDLER_TIME);
    }

    /** Called on a background thread when all programs have ended, with the exit status or another reason. */
    private void onProgramEnded(Object status) {
        if (!programsEnded.compareAndSet(false, true) || exiting.get()) return;
        // The crash handler does not always show its window, and the program can end before the monitor has read the log.
        if (crashMonitor != null && (crashMonitor.hasCrashed() || UnityCrashHandler.findDump(container.getUserDir(), getStartTimeMillis()) != null)) {
            programCrashed = true;
        }
        long usageTime = programWindowShown ? SystemClock.elapsedRealtime() - programWindowTime : 0;
        String reason = programCrashed ? "crashed" : "ended with status "+status;

        if (!programWindowShown || (programCrashed && usageTime < MAX_LOADING_TIME)) {
            onStartFailed(reason);
        }
        else if (programCrashed || (singleProgram && usageTime < MIN_USAGE_TIME)) {
            String report = createStartReport(reason+" after "+usageTime / 1000+" s");
            runOnUiThread(() -> {
                if (exiting.get()) return;
                showFailure(programCrashed ? StartFailedDialog.Reason.CRASHED_LATER : StartFailedDialog.Reason.ENDED, report, programCrashed ? safeLevel : getNextSafeLevel());
            });
        }
        else exit();
    }

    /** The user must be able to find out what happens if the app does not notice by itself that something is wrong. */
    private void onStartSlow() {
        if (exiting.get() || programWindowShown || !preloaderDialog.isShowing()) return;
        preloaderDialog.setHint(ForegroundService.isSessionActive() ? R.string.slow_start_hint_background : R.string.slow_start_hint);
        preloaderDialog.setOnCopyReportCallback(() -> StartReport.copyToClipboard(this, createStartReport("slow")));
    }

    /**
     * Called on any thread if the program has ended without a window, if it has crashed or if nothing goes on any more.
     * The app tries it again by itself with safer settings. If none of them help, the user can send the reports about
     * all starts.
     */
    private void onStartFailed(String reason) {
        if (exiting.get() || (programWindowShown && !programCrashed)) return;
        String report = createStartReport(reason);
        runOnUiThread(() -> {
            if (exiting.get() || (programWindowShown && !programCrashed)) return;
            startMonitor.stop();
            startWakeLock.release();
            if (paused) {
                // Android does not let an app open a window from the background.
                pausedAction = () -> handleFailedStart(report);
            }
            else handleFailedStart(report);
        });
    }

    private void handleFailedStart(String report) {
        int nextLevel = getNextSafeLevel();
        if (pictureMode != PictureMode.AUTOMATIC) {
            // The user could not get to the menu any more to choose another one.
            PictureMode.set(shortcut, PictureMode.AUTOMATIC);
            shortcut.saveData();
            nextLevel = safeLevel;
        }
        else if (nextLevel == safeLevel) {
            StartFailedDialog.Reason reason = StartFailedDialog.Reason.NOT_STARTED;
            // In a profile like the Secure Folder of Samsung it can be the device that does not let the app start programs.
            if (programsBlocked && !DataDirPatcher.getInstance().isMainUser()) reason = StartFailedDialog.Reason.BLOCKED;
            if (programCrashed) reason = StartFailedDialog.Reason.CRASHED;
            showFailure(reason, report, safeLevel);
            return;
        }

        // The process ends soon, so this must not be written later.
        preferences.edit().putString("start_report", report).commit();
        startAgain(nextLevel, failedStarts + 1);
    }

    /** A program that has not run at all gives no hint about its settings, so all of them are changed at once. */
    private int getNextSafeLevel() {
        if (safeLevel >= maxSafeLevel) return safeLevel;
        return winHandler.isInitReceived() ? safeLevel + 1 : maxSafeLevel;
    }

    private void showFailure(StartFailedDialog.Reason reason, String report, int nextLevel) {
        // The programs can still end while the user reads the report.
        if (startFailedDialog != null && startFailedDialog.isShowing()) return;
        preloaderDialog.close();
        startFailedDialog = new StartFailedDialog(this, reason, report);
        startFailedDialog.setOnConfirmCallback(() -> startAgain(nextLevel, 0));
        startFailedDialog.setOnCancelCallback(this::exit);
        startFailedDialog.show();
    }

    /** Files that are older are from an earlier start. */
    private long getStartTimeMillis() {
        return System.currentTimeMillis() - (SystemClock.elapsedRealtime() - startTime);
    }

    /** Also contains the reports about the earlier starts, of which only the first one describes the device and the program. */
    private String createStartReport(String reason) {
        long elapsedTime = SystemClock.elapsedRealtime() - startTime;
        String session = (winHandler.isInitReceived() ? "3/3 " : "2/3 ")+reason+", "+elapsedTime / 1000+" s, away "+pauseCount+"x "+pauseTime / 1000+" s, "+
            (shortcut != null ? shortcut.name+", " : "")+(safeLevel > SafeStart.NORMAL ? "safe "+safeLevel+", " : "")+settingsDescription;

        StartReport report = new StartReport(session);
        if (failedStarts == 0) {
            report.addDevice(this);
            if (shortcut != null) report.addGame(shortcut);
        }
        report.addGameFiles(container.getUserDir(), getStartTimeMillis());
        report.addOutput();
        // After a crash, some of the programs can still run.
        if (!programsEnded.get() || !ProcessHelper.getChildProcesses().isEmpty()) report.addState(this, xServer, usesVortek);
        return (failedStarts > 0 ? preferences.getString("start_report", "")+"\n\n" : "")+report;
    }

    /** Starts a program again that has failed. */
    private void startAgain(int safeLevel, int failedStarts) {
        if (!exiting.compareAndSet(false, true)) return;
        preloaderDialog.setOnCancelCallback(null);
        preloaderDialog.show(R.string.starting_again);
        Runnable onEnd = () -> openAgain(safeLevel, failedStarts);

        // Whatever has stopped the start can also keep the programs from being ended here.
        (new Handler(Looper.getMainLooper())).postDelayed(onEnd, MAX_KILL_TIME);
        Executors.newSingleThreadExecutor().execute(() -> {
            winHandler.stop();
            if (environment != null) environment.getComponent(GuestProgramLauncherComponent.class).kill();
            GuestProgramLauncherComponent.clearCodeCache(rootFS);
            runOnUiThread(onEnd);
        });
    }

    /** Starts a program again that works, to draw it in another way. Unlike above, it can save its data before. */
    private void restartProgram() {
        if (!exiting.compareAndSet(false, true)) return;
        preloaderDialog.setOnCancelCallback(null);
        preloaderDialog.setHint(0);
        preloaderDialog.startTimer();
        preloaderDialog.show(R.string.starting_again);
        // The level above would change the graphics driver again.
        endSession(() -> openAgain(Math.min(safeLevel, SafeStart.CAREFUL), 0));
    }

    /** Opens the same program in a new process. */
    private void openAgain(int safeLevel, int failedStarts) {
        // Without the main activity below this one, the launcher would open the list of games instead of this one.
        Intent mainIntent = Intent.makeRestartActivityTask(new ComponentName(this, MainActivity.class));
        Intent intent = new Intent(this, XServerDisplayActivity.class);
        intent.putExtras(getIntent());
        intent.putExtra(EXTRA_SAFE_LEVEL, safeLevel);
        intent.putExtra(EXTRA_FAILED_STARTS, failedStarts);
        intent.putExtra(EXTRA_CRASHED, programCrashed);
        startActivities(new Intent[]{mainIntent, intent});
        // Unlike a normal end of the process, this does not wait for anything.
        Process.killProcess(Process.myPid());
    }

    /**
     * Suspends the programs while the user cannot see them. But a start goes on, because it can take a while and the
     * user should not have to watch it. Without the service, Android would end the app for its use of the CPU.
     */
    private void updateSuspension() {
        if (environment == null) return;
        boolean suspend = paused && (programWindowShown || !ForegroundService.isSessionActive());
        if (suspend == suspended) return;
        suspended = suspend;
        if (startMonitor != null) startMonitor.setSuspended(suspend);

        if (suspend) {
            environment.onPause();
        }
        else environment.onResume();
    }

    /** Wine is running now, and the program that the user has started comes next. */
    public void onWindowsStarted() {
        if (startMonitor != null) startMonitor.onWindowsStarted();
        runOnUiThread(() -> {
            if (singleProgram && !exiting.get() && preloaderDialog.isShowing()) preloaderDialog.show(R.string.starting_step_program);
        });
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.setSystemLocale(newBase));
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            if (editInputControlsCallback != null) {
                editInputControlsCallback.run();
                editInputControlsCallback = null;
            }
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus) {
            captureExternalMouse();

            if (winHandler != null && clipboardManager != null && clipboardManager.hasPrimaryClip()) {
                ClipData primaryClip = clipboardManager.getPrimaryClip();
                if (primaryClip != null && primaryClip.getItemCount() > 0) {
                    winHandler.setClipboardData(primaryClip.getItemAt(0).getText().toString());
                }
            }
        }
    }

    private void captureExternalMouse() {
        if (!capturePointerOnExternalMouse || touchpadView == null || !touchpadView.isPointerCaptureUseful() || inputControlsView.isEditMode()) return;
        // Captured events are delivered to the focused view.
        View captureView = inputControlsView.getVisibility() == View.VISIBLE ? inputControlsView : touchpadView;
        if (captureView.requestFocus()) captureView.requestPointerCapture();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (paused) {
            paused = false;
            pauseTime += SystemClock.elapsedRealtime() - lastPauseTime;
        }
        if (environment != null) {
            xServerView.onResume();
            updateSuspension();
        }
        ForegroundService.onResumeSession(this);

        Runnable action = pausedAction;
        pausedAction = null;
        if (action != null) action.run();
    }

    @Override
    public void onPause() {
        ForegroundService.onPauseSession(this);
        super.onPause();
        if (isInPictureInPictureMode()) return;
        paused = true;
        pauseCount++;
        lastPauseTime = SystemClock.elapsedRealtime();
        if (environment != null) {
            updateSuspension();
            xServerView.onPause();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        ForegroundService.setPipMode(isInPictureInPictureMode);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // The user has removed the app from the list of recent apps, or Android has closed this activity.
        if (exiting.compareAndSet(false, true)) endSession(isChangingConfigurations() ? () -> {} : this::endProcess);
    }

    @Override
    public void onBackPressed() {
        if (controlsEditorToolbar != null) {
            stopEditingControls();
        }
        else if (environment != null) {
            if (!drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.openDrawer(GravityCompat.START);
            }
            else drawerLayout.closeDrawers();
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        final GLRenderer renderer = xServerView.getRenderer();
        switch (item.getItemId()) {
            case R.id.menu_item_keyboard:
                AppUtils.showKeyboard(this);
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_input_controls:
                showInputControlsDialog();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_edit_buttons:
                startEditingControls();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_toggle_fullscreen:
                renderer.toggleFullscreen();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_task_manager:
                (new TaskManagerDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_active_windows:
                (new ActiveWindowsDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_magnifier:
                if (magnifierView == null) {
                    final FrameLayout container = findViewById(R.id.FLXServerDisplay);
                    magnifierView = new MagnifierView(this);
                    magnifierView.setZoomButtonCallback((value) -> {
                        renderer.setMagnifierZoom(Mathf.clamp(renderer.getMagnifierZoom() + value, 1.0f, 3.0f));
                        magnifierView.setZoomValue(renderer.getMagnifierZoom());
                    });
                    magnifierView.setZoomValue(renderer.getMagnifierZoom());
                    magnifierView.setHideButtonCallback(() -> {
                        container.removeView(magnifierView);
                        magnifierView = null;
                    });
                    container.addView(magnifierView);
                }
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_screen_effect:
                (new ScreenEffectDialog(this)).show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_fix_picture:
                showPictureModeDialog();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_pip_mode:
                PictureInPictureParams pipParams = (new PictureInPictureParams.Builder())
                    .setAspectRatio(screenInfo.aspectRatio())
                    .build();
                enterPictureInPictureMode(pipParams);
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_logs:
                debugDialog.show();
                drawerLayout.closeDrawers();
                break;
            case R.id.menu_item_touchpad_help:
                showTouchpadHelpDialog();
                break;
            case R.id.menu_item_exit:
                exit();
                break;
        }
        return true;
    }

    public SharedPreferences getPreferences() {
        return preferences;
    }

    /** Called by the menu and when all programs have ended by themselves. */
    private void exit() {
        if (!exiting.compareAndSet(false, true)) return;
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            preloaderDialog.setOnCancelCallback(null);
            preloaderDialog.setHint(0);
            preloaderDialog.startTimer();
            preloaderDialog.show(R.string.saving_and_exiting);
        });
        endSession(this::returnToMainActivity);
    }

    /** Ends the programs, which can take a few seconds, and then calls the callback on the UI thread. */
    private void endSession(Runnable callback) {
        if (startMonitor != null) startMonitor.stop();
        if (crashMonitor != null) crashMonitor.stop();
        if (startWakeLock != null) startWakeLock.release();

        AtomicBoolean ended = new AtomicBoolean(false);
        Runnable onEnd = () -> {
            if (ended.compareAndSet(false, true)) callback.run();
        };
        // A part that hangs must not keep the user from leaving. The callbacks end the process and so all of its parts.
        (new Handler(Looper.getMainLooper())).postDelayed(onEnd, MAX_CLOSE_TIME);

        sessionExecutor.execute(() -> {
            winHandler.stop();
            if (environment != null) {
                environment.getComponent(GuestProgramLauncherComponent.class).shutdown();
                environment.stopEnvironmentComponents();
            }
            runOnUiThread(onEnd);
        });
    }

    /** The next session needs a new process, but the user has left the app, so it must not come back by itself. */
    private void endProcess() {
        ForegroundService.stopSession(this);
        ActivityManager activityManager = (ActivityManager)getSystemService(ACTIVITY_SERVICE);
        boolean openedAgain = !activityManager.getAppTasks().isEmpty() &&
            ProcessLifecycleOwner.get().getLifecycle().getCurrentState() == Lifecycle.State.RESUMED;
        if (openedAgain) {
            AppUtils.restartApplication(getApplicationContext());
        }
        else Process.killProcess(Process.myPid());
    }

    private void returnToMainActivity() {
        if (isDestroyed()) {
            endProcess();
            return;
        }

        ForegroundService.stopSession(this);
        Intent intent = getIntent();
        if (intent.hasExtra("exec_path")) {
            AppUtils.RestartApplicationOptions options = new AppUtils.RestartApplicationOptions();
            options.containerId = container.id;
            options.startPath = FileUtils.getDirname(intent.getStringExtra("exec_path"));
            AppUtils.restartApplication(this, options);
        }
        else AppUtils.restartApplication(this);
    }

    private void setupWineSystemFiles() {
        String appVersion = String.valueOf(AppUtils.getVersionCode(this));
        String rfsVersion = String.valueOf(rootFS.getVersion());
        boolean containerDataChanged = false;

        boolean wineprefixWasUpdated = WineUtils.isWineprefixWasUpdated(container);
        if (!container.getExtra("appVersion").equals(appVersion) || !container.getExtra("rfsVersion").equals(rfsVersion) || wineprefixWasUpdated) {
            applyGeneralPatches(container);
            container.putExtra("appVersion", appVersion);
            container.putExtra("rfsVersion", rfsVersion);
            containerDataChanged = true;
        }

        AsianFonts.install(this, new File(container.getRootDir(), ".wine/drive_c/windows/Fonts"));
        if (verifyUserRegistry()) containerDataChanged = true;
        if (extractDXWrapperFiles()) containerDataChanged = true;

        if (!wincomponents.equals(container.getExtra("wincomponents"))) {
            extractWinComponentFiles();
            container.putExtra("wincomponents", wincomponents);
            containerDataChanged = true;
        }

        String desktopTheme = container.getDesktopTheme();
        if (!(desktopTheme+","+xServer.screenInfo).equals(container.getExtra("desktopTheme"))) {
            WineThemeManager.apply(this, new WineThemeManager.ThemeInfo(desktopTheme), xServer.screenInfo);
            container.putExtra("desktopTheme", desktopTheme+","+xServer.screenInfo);
            containerDataChanged = true;
        }

        WineStartMenuCreator.create(this, container);
        WineUtils.createDosdevicesSymlinks(container, true);

        String startupSelection = String.valueOf(container.getStartupSelection());
        if (!startupSelection.equals(container.getExtra("startupSelection")) || wineprefixWasUpdated) {
            WineUtils.changeServicesStatus(container, container.getStartupSelection());
            container.putExtra("startupSelection", startupSelection);
            containerDataChanged = true;
        }

        boolean openAndroidBrowserFromWine = preferences.getBoolean("open_android_browser_from_wine", true);
        String openAndroidBrowserFromWineStr = openAndroidBrowserFromWine ? "t" : "f";
        if (!openAndroidBrowserFromWineStr.equals(container.getExtra("openAndroidBrowserFromWine")) || wineprefixWasUpdated) {
            WineUtils.changeBrowsersRegistryKey(container, openAndroidBrowserFromWine);
            container.putExtra("openAndroidBrowserFromWine", openAndroidBrowserFromWineStr);
            containerDataChanged = true;
        }

        if (containerDataChanged) container.saveData();
    }

    private void setupXEnvironment() {
        String rootPath = rootFS.getRootDir().getPath();
        envVars.put("MESA_DEBUG", "silent");
        envVars.put("MESA_NO_ERROR", "1");
        envVars.put("WINEPREFIX", rootPath+RootFS.WINEPREFIX);
        envVars.put("WINE_DO_NOT_CREATE_DXGI_DEVICE_MANAGER", "1");

        boolean enableWineDebug = preferences.getBoolean("enable_wine_debug", false);
        String wineDebugChannels = preferences.getString("wine_debug_channels", SettingsFragment.DEFAULT_WINE_DEBUG_CHANNELS);
        // The errors are for the report about the start.
        String defaultWineDebug = failedStarts > 0 ? "err+all" : "-all";
        envVars.put("WINEDEBUG", enableWineDebug && !wineDebugChannels.isEmpty() ? "+"+wineDebugChannels.replace(",", ",+") : defaultWineDebug);

        FileUtils.clear(rootFS.getTmpDir());

        GuestProgramLauncherComponent guestProgramLauncherComponent = new GuestProgramLauncherComponent();

        if (container != null) {
            if (container.getHUDMode() == FrameRating.Mode.FULL.ordinal()) envVars.put("X11_WND_GPU_INFO", "1");

            String desktopName = shortcut != null || getIntent().hasExtra("exec_path") ? "nogui" : "shell";
            String guestExecutable = wineInfo.loaderName()+" explorer /desktop="+desktopName+","+xServer.screenInfo+" "+getWineStartCommand();
            guestProgramLauncherComponent.setGuestExecutable(guestExecutable);

            LocaleHelper.setWindowsLanguage(rootFS.getRootDir(), envVars, shortcut != null ? shortcut.getLanguage() : container.getLanguage());
            envVars.putAll(container.getEnvVars());
            if (shortcut != null) envVars.putAll(shortcut.getExtra("envVars"));
            if (!envVars.has("WINEESYNC")) envVars.put("WINEESYNC", "1");
            boolean usesTurnip = graphicsDriver[0].equals(GraphicsDrivers.TURNIP);
            if (usesTurnip) TurnipConfigDialog.addChipOptions(this, envVars, pictureMode);

            String box64Preset = shortcut != null ? shortcut.getExtra("box64Preset", container.getBox64Preset()) : container.getBox64Preset();
            if (safeLevel >= SafeStart.CAREFUL) {
                box64Preset = Box64Preset.STABILITY;
                envVars.put("BOX64_DYNACACHE", "0");
                // The program does not see the newer instructions, whose translation is the most complicated.
                envVars.put("BOX64_AVX", "0");
                envVars.put("WINEESYNC", "0");
            }
            else if (box64Preset.equals(Box64Preset.UNITY) && shortcut != null && !envVars.has("BOX64_DYNAREC_BIGBLOCK") && UnityLauncher.usesMono(shortcut)) {
                envVars.put("BOX64_DYNAREC_BIGBLOCK", "0");
            }
            guestProgramLauncherComponent.setBox64Preset(box64Preset);

            usesVortek = graphicsDriver[0].equals(GraphicsDrivers.VORTEK);
            settingsDescription = box64Preset+", "+graphicsDriver[0]+", "+graphicsDriver[1]+", "+container.getExtra("dxwrapper")+", "+audioDriver+", "+screenInfo+
                (pictureMode != PictureMode.AUTOMATIC ? ", picture "+pictureMode : "")+(usesTurnip ? ", TU_DEBUG="+envVars.get("TU_DEBUG") : "")+
                (envVars.has("LC_ALL") ? ", "+envVars.get("LC_ALL") : "");
        }

        environment = new XEnvironment(this, rootFS);
        environment.addComponent(new SysVSharedMemoryComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.SYSVSHM_SERVER_PATH)));
        environment.addComponent(new XServerComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.XSERVER_PATH)));
        environment.addComponent(new NetworkInfoUpdateComponent());

        if (audioDriver.equals(AudioDrivers.ALSA)) {
            envVars.put("ANDROID_ALSA_SERVER", rootPath+UnixSocketConfig.ALSA_SERVER_PATH);
            envVars.put("ANDROID_ASERVER_USE_SHM", ALSAClient.USE_SHARED_MEMORY ? "true" : "false");

            ALSAClient.Options options = ALSAClient.Options.fromKeyValueSet(audioDriverConfig);
            environment.addComponent(new ALSAServerComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.ALSA_SERVER_PATH), options));
        }
        else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
            PulseAudioComponent pulseAudioComponent = new PulseAudioComponent(UnixSocketConfig.create(rootPath, UnixSocketConfig.PULSE_SERVER_PATH));
            envVars.put("PULSE_SERVER", rootPath+UnixSocketConfig.PULSE_SERVER_PATH);

            if (!audioDriverConfig.isEmpty()) {
                envVars.put("PULSE_LATENCY_MSEC", audioDriverConfig.getInt("latencyMillis", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS));
                pulseAudioComponent.setVolume(audioDriverConfig.getFloat("volume", AudioDriverConfigDialog.DEFAULT_VOLUME));
                pulseAudioComponent.setPerformanceMode(audioDriverConfig.getInt("performanceMode", AudioDriverConfigDialog.DEFAULT_PERFORMANCE_MODE));
            }
            else envVars.put("PULSE_LATENCY_MSEC", AudioDriverConfigDialog.DEFAULT_LATENCY_MILLIS);
            environment.addComponent(pulseAudioComponent);
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) {
            VortekRendererComponent.Options options = VortekRendererComponent.Options.fromKeyValueSet(this, graphicsDriverConfig[0]);
            VortekRendererComponent vortekRendererComponent = new VortekRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VORTEK_SERVER_PATH), options);
            environment.addComponent(vortekRendererComponent);
        }
        if (graphicsDriver[1].equals(GraphicsDrivers.VIRGL)) {
            environment.addComponent(new VirGLRendererComponent(xServer, UnixSocketConfig.create(rootPath, UnixSocketConfig.VIRGL_SERVER_PATH)));
        }

        guestProgramLauncherComponent.setEnvVars(envVars);
        guestProgramLauncherComponent.setTerminationCallback((status) -> {
            programsBlocked = status == GuestProgramLauncherComponent.NOT_STARTED;
            if (isGenerateWineprefix()) {
                exit();
            }
            else if (programsBlocked) {
                onStartFailed("Box64 not started");
            }
            else onProgramEnded(status);
        });
        environment.addComponent(guestProgramLauncherComponent);

        if (isGenerateWineprefix()) {
            wineInfo = getIntent().getParcelableExtra("wine_info");
            if (wineInfo != null) WineInstaller.generateWineprefix(wineInfo, environment);
        }
        if (overrideEnvVars != null) {
            envVars.putAll(overrideEnvVars);
            overrideEnvVars = null;
        }
        winHandler.start();
        environment.startEnvironmentComponents();
        envVars.clear();
        graphicsDriver = null;
        dxwrapperConfig = null;
        graphicsDriverConfig = null;
        audioDriver = null;
        audioDriverConfig = null;
        wincomponents = null;
    }

    private void setupUI() {
        FrameLayout rootView = findViewById(R.id.FLXServerDisplay);
        xServerView = new XServerView(this, xServer);
        final GLRenderer renderer = xServerView.getRenderer();
        renderer.setCursorVisible(false);
        renderer.setCursorColor(preferences.getInt("cursor_color", 0xffffff));
        renderer.setCursorScale(preferences.getFloat("cursor_scale", 1.0f));
        renderer.setForceWindowsFullscreen(shortcut != null && shortcut.getExtra("forceFullscreen", "0").equals("1"));

        xServer.setRenderer(renderer);
        rootView.addView(xServerView);

        globalCursorSpeed = preferences.getFloat("cursor_speed", 1.0f);
        capturePointerOnExternalMouse = preferences.getBoolean("capture_pointer_on_external_mouse", true);
        touchpadView = new TouchpadView(this, xServer, capturePointerOnExternalMouse);
        touchpadView.setSensitivity(globalCursorSpeed);
        touchpadView.setMouseAcceleration(preferences.getBoolean("mouse_acceleration", false));
        touchpadView.setMouseAccelerationAmount(preferences.getFloat("mouse_acceleration_amount", 1.5f));
        touchpadView.setDirectTouch(isDirectTouch());
        touchpadView.setFourFingersTapCallback(() -> {
            if (!drawerLayout.isDrawerOpen(GravityCompat.START)) drawerLayout.openDrawer(GravityCompat.START);
        });
        rootView.addView(touchpadView);

        inputControlsView = new InputControlsView(this);
        inputControlsView.setOverlayOpacity(preferences.getFloat("overlay_opacity", InputControlsView.DEFAULT_OVERLAY_OPACITY));
        inputControlsView.setTouchpadView(touchpadView);
        if (capturePointerOnExternalMouse) {
            inputControlsView.setOnCapturedPointerListener((view, event) ->
                touchpadView.isEnabled() && touchpadView.onCapturedPointer(view, event));
        }
        inputControlsView.setXServer(xServer);
        inputControlsView.setVisibility(View.GONE);
        rootView.addView(inputControlsView);

        if (container != null && container.getHUDMode() != FrameRating.Mode.DISABLED.ordinal()) {
            frameRating = new FrameRating(this);
            frameRating.setMode(FrameRating.Mode.values()[container.getHUDMode()]);
            frameRating.setVisibility(View.GONE);
            rootView.addView(frameRating);
        }

        if (shortcut != null) {
            String controlsProfile = shortcut.getExtra("controlsProfile");
            if (!controlsProfile.isEmpty()) {
                ControlsProfile profile = inputControlsManager.getProfile(Integer.parseInt(controlsProfile));
                if (profile != null) showInputControls(profile);
            }
        }

        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));
        AppUtils.observeSoftKeyboardVisibility(drawerLayout, renderer::setScreenOffsetYRelativeToCursor);
    }

    private boolean isDirectTouch() {
        boolean directTouch = preferences.getBoolean("direct_touch", true);
        return shortcut != null ? shortcut.getExtra("directTouch", directTouch ? "1" : "0").equals("1") : directTouch;
    }

    /** Applies the choices of the user, also when this game starts the next time. */
    private void changeInputControls(ControlsProfile profile, boolean directTouch) {
        if (profile != null) {
            showInputControls(profile);
        }
        else hideInputControls();
        touchpadView.setDirectTouch(directTouch);

        if (shortcut == null) return;
        shortcut.putExtra("controlsProfile", profile != null ? String.valueOf(profile.id) : null);
        boolean isDefault = directTouch == preferences.getBoolean("direct_touch", true);
        shortcut.putExtra("directTouch", isDefault ? null : (directTouch ? "1" : "0"));
        shortcut.saveData();
    }

    /** The user changes the buttons over the picture of the running game. */
    private void startEditingControls() {
        if (controlsEditorToolbar != null) return;
        originalControlsProfile = inputControlsView.getProfile();
        String name = shortcut != null ? shortcut.name : getString(R.string.my_buttons);
        changeInputControls(inputControlsManager.getEditableProfile(originalControlsProfile, name), touchpadView.isDirectTouch());

        inputControlsView.setGridBackgroundColor(0x80000000);
        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setEditMode(true);
        inputControlsView.releasePointerCapture();
        controlsEditorToolbar = new ControlsEditorToolbar(this, inputControlsView, this::stopEditingControls);
        ((FrameLayout)findViewById(R.id.FLXServerDisplay)).addView(controlsEditorToolbar);
    }

    private void stopEditingControls() {
        ((FrameLayout)findViewById(R.id.FLXServerDisplay)).removeView(controlsEditorToolbar);
        controlsEditorToolbar = null;
        inputControlsView.setOnSelectionChangeListener(null);
        inputControlsView.setEditMode(false);

        ControlsProfile editedProfile = inputControlsView.getProfile();
        ControlsProfile profile = editedProfile;
        if (editedProfile.isEmpty()) {
            profile = null;
        }
        else if (!editedProfile.isChanged()) profile = originalControlsProfile;

        if (editedProfile != profile && editedProfile != originalControlsProfile) inputControlsManager.removeProfile(editedProfile);
        originalControlsProfile = null;
        changeInputControls(profile, touchpadView.isDirectTouch());
        captureExternalMouse();
    }

    private void showInputControlsDialog() {
        final ContentDialog dialog = new ContentDialog(this, R.layout.input_controls_dialog);
        dialog.setTitle(R.string.input_controls);
        dialog.setIcon(R.drawable.icon_input_controls);

        final int[] selectedProfileId = {inputControlsView.getProfile() != null ? inputControlsView.getProfile().id : 0};
        final Spinner sProfile = dialog.findViewById(R.id.SProfile);
        Runnable loadProfileSpinner = () -> {
            ArrayList<ControlsProfile> profiles = inputControlsManager.getProfiles(true);
            ArrayList<String> profileItems = new ArrayList<>();
            int selectedPosition = 0;
            profileItems.add("-- "+getString(R.string.disabled)+" --");
            for (int i = 0; i < profiles.size(); i++) {
                ControlsProfile profile = profiles.get(i);
                if (profile.id == selectedProfileId[0]) selectedPosition = i + 1;
                profileItems.add(profile.getName());
            }

            sProfile.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, profileItems));
            sProfile.setSelection(selectedPosition);
        };
        loadProfileSpinner.run();

        final Spinner sTouchMode = dialog.findViewById(R.id.STouchMode);
        sTouchMode.setSelection(touchpadView.isDirectTouch() ? 0 : 1);

        final CheckBox cbRelativeMouseMovement = dialog.findViewById(R.id.CBRelativeMouseMovement);
        cbRelativeMouseMovement.setChecked(xServer.isRelativeMouseMovement());

        final CheckBox cbShowTouchscreenControls = dialog.findViewById(R.id.CBShowTouchscreenControls);
        cbShowTouchscreenControls.setChecked(inputControlsView.isShowTouchscreenControls());

        dialog.findViewById(R.id.BTSettings).setOnClickListener((v) -> {
            int position = sProfile.getSelectedItemPosition();
            selectedProfileId[0] = position > 0 ? inputControlsManager.getProfiles().get(position - 1).id : 0;
            Intent intent = new Intent(this, MainActivity.class);
            intent.putExtra("edit_input_controls", true);
            intent.putExtra("selected_profile_id", selectedProfileId[0]);
            editInputControlsCallback = () -> {
                ControlsProfile oldProfile = inputControlsView.getProfile();
                inputControlsManager.loadProfiles(true);
                ControlsProfile newProfile = oldProfile != null ? inputControlsManager.getProfile(oldProfile.id) : null;
                if (newProfile != null) {
                    showInputControls(newProfile);
                }
                else hideInputControls();
                loadProfileSpinner.run();
            };
            startActivityForResult(intent, MainActivity.EDIT_INPUT_CONTROLS_REQUEST_CODE);
        });

        dialog.setOnConfirmCallback(() -> {
            xServer.setRelativeMouseMovement(cbRelativeMouseMovement.isChecked());
            inputControlsView.setShowTouchscreenControls(cbShowTouchscreenControls.isChecked());
            int position = sProfile.getSelectedItemPosition();
            changeInputControls(position > 0 ? inputControlsManager.getProfiles().get(position - 1) : null, sTouchMode.getSelectedItemPosition() == 0);
        });

        dialog.show();
    }

    private void showInputControls(ControlsProfile profile) {
        touchpadView.getInputSender().releaseAll();
        inputControlsView.setVisibility(View.VISIBLE);
        inputControlsView.requestFocus();
        inputControlsView.setProfile(profile);

        touchpadView.setSensitivity(profile.getCursorSpeed() * globalCursorSpeed);
        touchpadView.setEnabled(!profile.isDisableMouseInput());
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void hideInputControls() {
        touchpadView.getInputSender().releaseAll();
        inputControlsView.setShowTouchscreenControls(true);
        inputControlsView.setVisibility(View.GONE);
        inputControlsView.setProfile(null);

        touchpadView.setSensitivity(globalCursorSpeed);

        touchpadView.setEnabled(true);
        updateCursorVisibility();

        inputControlsView.invalidate();
    }

    private void updateCursorVisibility() {
        ControlsProfile profile = inputControlsView.getProfile();
        xServerView.getRenderer().setCursorVisible(profile == null || profile.isCursorVisible());
    }

    /** Turnip does not know all chips, while the driver of the device itself always fits. */
    private void changeGraphicsForSafeLevel() {
        if (pictureMode == PictureMode.DEVICE_DRIVER) replaceTurnip();
        boolean usesTurnip = graphicsDriver[0].equals(GraphicsDrivers.TURNIP);
        boolean usesNewDXVK = dxwrapper.equals(DXWrappers.DXVK) && !dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0])).equals(DefaultVersion.MINOR_DXVK);
        if (usesTurnip || usesNewDXVK) maxSafeLevel = SafeStart.OTHER_GRAPHICS;
        if (safeLevel < SafeStart.OTHER_GRAPHICS) return;

        if (usesTurnip) {
            replaceTurnip();
        }
        else if (usesNewDXVK) dxwrapperConfig[0].put("version", DefaultVersion.MINOR_DXVK);
    }

    private void replaceTurnip() {
        if (!graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) return;
        graphicsDriver[0] = GraphicsDrivers.VORTEK;
        graphicsDriverConfig[0] = new KeyValueSet();
    }

    /** Only the user can see that a driver draws something wrong. */
    private void showPictureModeDialog() {
        // After failed starts, the app itself can have changed to the driver of the device.
        int mode = usesVortek ? PictureMode.DEVICE_DRIVER : pictureMode;
        int nextMode = PictureMode.getNext(mode);
        String[] names = getResources().getStringArray(R.array.picture_mode_entries);
        ContentDialog dialog = new ContentDialog(this);
        dialog.setTitle(R.string.fix_picture);
        dialog.setIcon(R.drawable.icon_display_settings);
        dialog.setMessage(getString(R.string.fix_picture_message, names[mode], names[nextMode]), 0);
        dialog.setOnConfirmCallback(() -> {
            PictureMode.set(shortcut, nextMode);
            SafeStart.allowSameGraphics(shortcut);
            shortcut.saveData();
            restartProgram();
        });
        dialog.show();
    }

    private void extractGraphicsDriverFiles() {
        envVars.put("vblank_mode", "0");

        String cacheId = "";
        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            cacheId += graphicsDriver[0]+"-"+graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
        }
        else cacheId += graphicsDriver[0]+"-"+DefaultVersion.valueOf(graphicsDriver[0]);
        cacheId += "-"+graphicsDriver[1]+"-"+DefaultVersion.valueOf(graphicsDriver[1]);

        String currentGraphicsDriver = preferences.getString("current_graphics_driver", "");
        boolean changed = !cacheId.equals(currentGraphicsDriver);
        File rootDir = rootFS.getRootDir();
        File libDir = rootFS.getLibDir();

        if (changed) {
            FileUtils.delete(new File(libDir, "libvulkan_freedreno.so"));
            FileUtils.delete(new File(libDir, "libvulkan_vortek.so"));
            FileUtils.delete(new File(libDir, "libGL.so.1.7.0"));

            File vulkanICDDir = new File(rootDir, "/usr/share/vulkan/icd.d");
            FileUtils.delete(vulkanICDDir);
            vulkanICDDir.mkdirs();

            preferences.edit().putString("current_graphics_driver", cacheId).apply();
        }

        if (graphicsDriver[0].equals(GraphicsDrivers.TURNIP)) {
            TurnipConfigDialog.setEnvVars(this, graphicsDriverConfig[0], envVars);

            if (changed) {
                String version = graphicsDriverConfig[0].get("version", DefaultVersion.TURNIP);
                GeneralComponents.extractFile(GeneralComponents.Type.TURNIP, this, version, DefaultVersion.TURNIP);
            }
        }
        else if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK) && (changed || MainActivity.DEBUG_MODE)) {
            TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/vortek-" + DefaultVersion.VORTEK + ".tzst", rootDir);
        }

        switch (graphicsDriver[1]) {
            case GraphicsDrivers.ZINK:
                envVars.put("GALLIUM_DRIVER", "zink");
                envVars.put("ZINK_CONTEXT_THREADED", "1");
                if (graphicsDriver[0].equals(GraphicsDrivers.VORTEK)) envVars.put("MESA_GL_VERSION_OVERRIDE", "3.3");

                if (changed) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/zink-"+DefaultVersion.ZINK+".tzst", rootDir);
                break;
            case GraphicsDrivers.VIRGL:
                envVars.put("GALLIUM_DRIVER", "virpipe");
                envVars.put("VIRGL_NO_READBACK", "true");
                envVars.put("VIRGL_SERVER_PATH", rootDir+UnixSocketConfig.VIRGL_SERVER_PATH);
                VirGLConfigDialog.setEnvVars(graphicsDriverConfig[1], envVars);

                if (changed) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/virgl-"+DefaultVersion.VIRGL+".tzst", rootDir);
                break;
            case GraphicsDrivers.GLADIO:
                envVars.put("GLADIO_NO_ERROR", "1");

                if (changed || MainActivity.DEBUG_MODE) TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "graphics_driver/gladio-"+DefaultVersion.GLADIO+".tzst", rootDir);
                break;
        }
    }

    private void showTouchpadHelpDialog() {
        ContentDialog dialog = new ContentDialog(this, R.layout.touchpad_help_dialog);
        dialog.setTitle(R.string.touchpad_help);
        dialog.setIcon(R.drawable.icon_help);
        dialog.findViewById(R.id.BTCancel).setVisibility(View.GONE);
        dialog.show();
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (controlsEditorToolbar != null) return super.dispatchGenericMotionEvent(event);
        return !winHandler.onGenericMotionEvent(event) && !touchpadView.onExternalMouseEvent(event) && super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return (!inputControlsView.onKeyEvent(event) && !winHandler.onKeyEvent(event) && xServer.keyboard.onKeyEvent(event)) ||
               (!ExternalController.isGameController(event.getDevice()) && super.dispatchKeyEvent(event));
    }

    public InputControlsView getInputControlsView() {
        return inputControlsView;
    }

    private boolean extractDXWrapperFiles() {
        String cacheId = "";
        if (dxwrapper.equals(DXWrappers.DXVK)) {
            DXVKConfigDialog.setEnvVars(this, dxwrapperConfig[0], envVars);
            WineD3DConfigDialog.setEnvVars(new KeyValueSet(), envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.DXVK(graphicsDriver[0]));
        }
        else if (dxwrapper.equals(DXWrappers.WINED3D)) {
            WineD3DConfigDialog.setEnvVars(dxwrapperConfig[0], envVars);
            cacheId += dxwrapper+"-"+dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
        }

        String ddrawWrapper = dxwrapperConfig[0].get("ddrawWrapper", DXWrappers.WINED3D);
        cacheId += "-"+DXWrappers.VKD3D+"-"+dxwrapperConfig[1].get("version", DefaultVersion.VKD3D)+"-"+ddrawWrapper;
        boolean changed = !cacheId.equals(container.getExtra("dxwrapper"));
        VKD3DConfigDialog.setEnvVars(dxwrapperConfig[1], envVars);

        if (ddrawWrapper.equals(DXWrappers.CNC_DDRAW)) envVars.put("CNC_DDRAW_CONFIG_FILE", "C:\\ProgramData\\cnc-ddraw\\ddraw.ini");

        if (!changed) return false;
        container.putExtra("dxwrapper", cacheId);

        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");

        if (dxwrapper.equals(DXWrappers.WINED3D)) {
            String version = dxwrapperConfig[0].get("version", DefaultVersion.WINED3D);
            if (version.equals(WineInfo.MAIN_WINE_VERSION)) {
                final String[] dlls = {"d3d8.dll", "d3d9.dll", "d3d10.dll", "d3d10_1.dll", "d3d10core.dll", "d3d11.dll", "d3d12.dll", "d3d12core.dll", "dxgi.dll", "ddraw.dll", "wined3d.dll"};
                restoreBuiltinDllFiles(dlls);
            }
            else GeneralComponents.extractFile(GeneralComponents.Type.WINED3D, this, version, DefaultVersion.WINED3D);
        }
        else if (dxwrapper.equals(DXWrappers.DXVK)) {
            final boolean[] hasD3D8DllFile = {false};
            final boolean[] hasD3D10DllFile = {false};

            GeneralComponents.extractFile(GeneralComponents.Type.DXVK, this, dxwrapperConfig[0].get("version"), DefaultVersion.DXVK(graphicsDriver[0]), (destination, size) -> {
                String name = destination.getName();
                if (name.equals("d3d10.dll")) {
                    hasD3D10DllFile[0] = true;
                }
                else if (name.equals("d3d8.dll")) {
                    hasD3D8DllFile[0] = true;
                }
                return destination;
            });

            if (!hasD3D8DllFile[0]) {
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d8vk-"+DefaultVersion.D8VK+".tzst", windowsDir);
            }
            if (!hasD3D10DllFile[0]) restoreBuiltinDllFiles("d3d10.dll", "d3d10_1.dll");
        }

        GeneralComponents.extractFile(GeneralComponents.Type.VKD3D, this, dxwrapperConfig[1].get("version"), DefaultVersion.VKD3D);

        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");
        FileUtils.delete(new File(containerSysWoW64Dir, "ddraw_.dll"));

        switch (ddrawWrapper) {
            case DXWrappers.CNC_DDRAW:
                final String assetDir = "dxwrapper/cnc-ddraw-"+DefaultVersion.CNC_DDRAW;
                File configFile = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/ddraw.ini");
                if (!configFile.isFile()) FileUtils.copy(this, assetDir+"/ddraw.ini", configFile);
                File shadersDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/ProgramData/cnc-ddraw/Shaders");
                FileUtils.delete(shadersDir);
                FileUtils.copy(this, assetDir+"/Shaders", shadersDir);
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, assetDir+"/ddraw.tzst", windowsDir);
                break;
            case DXWrappers.D7VK:
                restoreBuiltinDllFiles("ddraw.dll");
                (new File(containerSysWoW64Dir, "ddraw.dll")).renameTo(new File(containerSysWoW64Dir, "ddraw_.dll"));
                TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "dxwrapper/d7vk-"+DefaultVersion.D7VK+".tzst", windowsDir);
                break;
            default:
                restoreBuiltinDllFiles("ddraw.dll");
                break;
        }
        return true;
    }

    private void extractWinComponentFiles() {
        File rootDir = rootFS.getRootDir();
        File windowsDir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows");
        File systemRegFile = new File(rootDir, RootFS.WINEPREFIX+"/system.reg");

        try {
            JSONObject wincomponentsJSONObject = new JSONObject(FileUtils.readString(this, "wincomponents/wincomponents.json"));
            Iterator<String[]> oldWinComponentsIter = new KeyValueSet(container.getExtra("wincomponents", Container.FALLBACK_WINCOMPONENTS)).iterator();
            ArrayList<String> builtinDlls = new ArrayList<>();

            for (String[] wincomponent : new KeyValueSet(wincomponents)) {
                if (wincomponent[1].equals(oldWinComponentsIter.next()[1])) continue;
                String identifier = wincomponent[0];
                boolean useNative = wincomponent[1].equals("1");

                if (useNative) {
                    TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir);
                }
                else {
                    JSONObject wincomponentJSONObject = wincomponentsJSONObject.getJSONObject(identifier);
                    if (wincomponentJSONObject.getBoolean("restoreBuiltinDlls")) {
                        JSONArray dlnames = wincomponentJSONObject.getJSONArray("dlnames");
                        for (int i = 0; i < dlnames.length(); i++) {
                            String dlname = dlnames.getString(i);
                            builtinDlls.add(!dlname.endsWith(".exe") ? dlname+".dll" : dlname);
                        }
                    }
                    else {
                        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "wincomponents/"+identifier+".tzst", windowsDir, (destination, size) -> {
                            String name = destination.getName();
                            if (name.endsWith(".dll") || name.endsWith(".manifest") || name.endsWith("_deadbeef")) FileUtils.delete(destination);
                            return null;
                        });
                    }
                }

                WineUtils.setWinComponentRegistryKeys(systemRegFile, identifier, useNative);
            }

            if (!builtinDlls.isEmpty()) restoreBuiltinDllFiles(builtinDlls.toArray(new String[0]));
            WineUtils.overrideWinComponentDlls(this, container, wincomponents);
        }
        catch (JSONException e) {}
    }

    private void restoreBuiltinDllFiles(final String... dlls) {
        File rootDir = rootFS.getRootDir();
        File wineDir = new File(rootDir, "/opt/wine");
        File wineSystem32Dir = new File(wineDir, "/lib/wine/x86_64-windows");
        File wineSysWoW64Dir = new File(wineDir, "/lib/wine/i386-windows");
        File containerSystem32Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/system32");
        File containerSysWoW64Dir = new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/syswow64");;

        for (String dll : dlls) {
            FileUtils.copy(new File(wineSysWoW64Dir, dll), new File(containerSysWoW64Dir, dll));
            FileUtils.copy(new File(wineSystem32Dir, dll), new File(containerSystem32Dir, dll));
        }
    }

    private boolean isGenerateWineprefix() {
        return getIntent().getBooleanExtra("generate_wineprefix", false);
    }

    private String getWineStartCommand() {
        String cmdArgs = "";
        String execPath = null;
        String execArgs = "";

        if (shortcut != null) {
            execArgs = shortcut.getExtra("execArgs");
            execArgs = !execArgs.isEmpty() ? " "+execArgs : "";

            if (shortcut.isLinkPath()) {
                cmdArgs = "\""+shortcut.path+"\""+execArgs;
            }
            else execPath = shortcut.path;
        }
        else {
            Intent intent = getIntent();
            if (intent.hasExtra("exec_path")) {
                execPath = WineUtils.unixToDOSPath(intent.getStringExtra("exec_path"), container);

                if (execPath.endsWith(".lnk")) {
                    cmdArgs = "\""+execPath+"\"";
                    execPath = null;
                }
            }
        }

        if (execPath != null) {
            String execDir = FileUtils.getDirname(execPath);
            String filename = FileUtils.getName(execPath);
            int dotIndex, spaceIndex;
            if ((dotIndex = filename.lastIndexOf(".")) != -1 && (spaceIndex = filename.indexOf(" ", dotIndex)) != -1) {
                execArgs = filename.substring(spaceIndex+1)+execArgs;
                filename = filename.substring(0, spaceIndex);
            }
            cmdArgs = "/dir "+StringUtils.escapeDOSPath(execDir)+" \""+filename+"\""+execArgs;
        }

        if (cmdArgs.isEmpty()) cmdArgs = "/dir C:\\windows \"wfm.exe\"";

        if (overrideEnvVars != null && overrideEnvVars.has("EXTRA_EXEC_ARGS")) {
            cmdArgs += " "+overrideEnvVars.get("EXTRA_EXEC_ARGS");
            overrideEnvVars.remove("EXTRA_EXEC_ARGS");
        }
        return "C:\\windows\\winhandler.exe "+cmdArgs;
    }

    public XServer getXServer() {
        return xServer;
    }

    public WinHandler getWinHandler() {
        return winHandler;
    }

    public XServerView getXServerView() {
        return xServerView;
    }

    public Container getContainer() {
        return container;
    }

    public RootFS getRootFs() {
        return rootFS;
    }

    public EnvVars getOverrideEnvVars() {
        if (overrideEnvVars == null) overrideEnvVars = new EnvVars();
        return overrideEnvVars;
    }

    public String getDXWrapper() {
        return dxwrapper;
    }

    public void setDXWrapper(String dxwrapper) {
        this.dxwrapper = dxwrapper;
    }

    public ScreenInfo getScreenInfo() {
        return screenInfo;
    }

    public void setScreenInfo(ScreenInfo screenInfo) {
        this.screenInfo = screenInfo;
    }

    private ScreenInfo resolveScreenInfo(String value) {
        if (!value.equals("native")) return new ScreenInfo(value);

        int width = AppUtils.getScreenWidth();
        int height = AppUtils.getScreenHeight();
        return new ScreenInfo(width - (width % 2), height - (height % 2));
    }

    public String getWinComponents() {
        return wincomponents;
    }

    public void setWinComponents(String wincomponents) {
        this.wincomponents = wincomponents;
    }

    public DebugDialog getDebugDialog() {
        return debugDialog;
    }

    public String getScreenEffectProfile() {
        return screenEffectProfile;
    }

    public void setScreenEffectProfile(String screenEffectProfile) {
        this.screenEffectProfile = screenEffectProfile;
    }

    private void changeWineAudioDriver() {
        if (!audioDriver.equals(container.getExtra("audioDriver"))) {
            File rootDir = rootFS.getRootDir();
            File userRegFile = new File(rootDir, RootFS.WINEPREFIX+"/user.reg");
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                if (audioDriver.equals(AudioDrivers.ALSA)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "alsa");
                }
                else if (audioDriver.equals(AudioDrivers.PULSEAUDIO)) {
                    registryEditor.setStringValue("Software\\Wine\\Drivers", "Audio", "pulse");
                }
            }
            container.putExtra("audioDriver", audioDriver);
            container.saveData();
        }
    }

    private void applyGeneralPatches(Container container) {
        File rootDir = rootFS.getRootDir();
        FileUtils.delete(new File(rootDir, "/opt/apps"));
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "rootfs_patches.tzst", rootDir);
        // Without it, the program that starts the game could not open paths that contain other letters than Latin ones.
        FileUtils.copy(this, "winhandler.exe.manifest", new File(rootDir, RootFS.WINEPREFIX+"/drive_c/windows/winhandler.exe.manifest"));
        TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, this, "pulseaudio.tzst", new File(getFilesDir(), "pulseaudio"));
        WineUtils.applySystemTweaks(this, wineInfo);
        container.putExtra("dxwrapper", null);
        container.putExtra("desktopTheme", null);
        SettingsFragment.resetPreferenceVersions(this);

        // The saved code can come from another version of Box64 or from starts that have failed.
        GuestProgramLauncherComponent.clearCodeCache(rootFS);
        if (failedStarts == 0) runOnUiThread(() -> preloaderDialog.setHint(R.string.first_start_hint));
    }

    public void changeFrameRatingVisibility(Window window, boolean visible) {
        if (frameRating == null) return;
        if (visible) {
            if (window.id == frameRatingWindowId) return;
            Window child = window.getChildAt(0);
            boolean viewable = window.attributes.isMapped() && window.getWidth() >= ScreenInfo.MIN_WIDTH && window.getHeight() >= ScreenInfo.MIN_HEIGHT;
            Window frameRatingWindow = null;
            if (viewable && (window.isSurface() || (child != null && child.isSurface()))) {
                frameRatingWindow = window.isSurface() ? window : child;
            }
            else if (window.isSurface() && !window.isApplicationWindow()) {
                Window parent = window.getParent();
                if (parent != null && parent.isApplicationWindow() && !parent.isSurface()) frameRatingWindow = window;
            }

            if (frameRatingWindow != null) {
                if (frameRating.getMode() == FrameRating.Mode.FULL) {
                    Property gpuInfo = frameRatingWindow.getProperty(Atom._NET_WM_GPU_INFO);
                    frameRating.setGPUInfo(gpuInfo != null ? new String(gpuInfo.data.array()) : "N/A");
                }
                frameRatingWindowId = frameRatingWindow.id;
                frameRating.reset();
            }
        }
        else if (window.id == frameRatingWindowId) {
            frameRatingWindowId = -1;
            runOnUiThread(() -> frameRating.setVisibility(View.GONE));
        }
    }

    public boolean verifyUserRegistry() {
        File userRegFile = new File(rootFS.getRootDir(), RootFS.WINEPREFIX+"/user.reg");
        String lastModified = String.valueOf(userRegFile.lastModified());

        if (!lastModified.equals(container.getExtra("userRegLastModified"))) {
            try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
                registryEditor.removeKey("Software\\Wow6432Node\\Wine", true);
            }

            container.putExtra("userRegLastModified", lastModified);
            return true;
        }
        else return false;
    }
}
