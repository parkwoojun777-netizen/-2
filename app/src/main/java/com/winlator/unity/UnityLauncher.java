package com.winlator.unity;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.winlator.box64.Box64Preset;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.SafeStart;
import com.winlator.container.Shortcut;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.WineUtils;
import com.winlator.win32.MSLink;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Prepares the Wine container and the per-game shortcut that XServerDisplayActivity runs. */
public class UnityLauncher {
    private static final String CONTAINER_NAME = "Unity";
    private static final String CONTAINER_MARKER = "unityContainer";
    /** Tells which default settings a shortcut has got, so that every change of them is only applied once. */
    private static final String DEFAULTS_VERSION_KEY = "unityDefaultsVersion";
    private static final String DEFAULTS_VERSION = "3";
    /** Disables the multithreaded renderer, the most common cause of Unity crashes under Box64. */
    private static final String DEFAULT_EXEC_ARGS = "-force-gfx-direct";
    private static final String DIRECT3D11_ARG = "-force-d3d11";
    /** Id of the bundled "FPS" profile: WASD, mouse buttons and common keys. */
    private static final String DEFAULT_CONTROLS_PROFILE = "4";
    /** Does one thing after the other, so that several screens can ask for the container at the same time. */
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Context context;

    public UnityLauncher(Context context) {
        this.context = context.getApplicationContext();
    }

    public boolean hasContainer() {
        return findContainer(new ContainerManager(context)) != null;
    }

    /**
     * Does the work of the first start as soon as the app is opened, so that the game does not have to wait for
     * it. If the user only has other containers, the one for Unity games is not created until a game needs it.
     */
    public void prepareInBackground() {
        executor.execute(() -> {
            ContainerManager manager = new ContainerManager(context);
            Container container = findContainer(manager);
            if (container != null) {
                updateShortcuts(container);
            }
            else if (manager.getContainers().isEmpty()) createContainer(manager);
        });
    }

    /** Calls back on the UI thread with the shortcut of the game, or null on failure. */
    public void prepare(UnityGame game, Callback<Shortcut> callback) {
        final Handler handler = new Handler(Looper.getMainLooper());
        executor.execute(() -> {
            ContainerManager manager = new ContainerManager(context);
            Container container = findContainer(manager);
            if (container == null) container = createContainer(manager);
            final Shortcut shortcut = container != null ? getOrCreateShortcut(container, game) : null;
            handler.post(() -> callback.call(shortcut));
        });
    }

    private Container createContainer(ContainerManager manager) {
        try {
            JSONObject data = new JSONObject();
            data.put("name", CONTAINER_NAME);
            data.put("graphicsDriver", GraphicsDrivers.getDefaultDriver(context));
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("extraData", (new JSONObject()).put(CONTAINER_MARKER, "t"));
            return manager.createContainer(data);
        }
        catch (JSONException e) {
            return null;
        }
    }

    private static Container findContainer(ContainerManager manager) {
        for (Container container : manager.getContainers()) {
            if (container.getExtra(CONTAINER_MARKER).equals("t")) return container;
        }
        return null;
    }

    private static void updateShortcuts(Container container) {
        File[] files = (new File(container.getUserDir(), "Desktop")).listFiles((dir, name) -> name.endsWith(".desktop"));
        if (files == null) return;
        for (File file : files) updateDefaults(new Shortcut(container, file));
    }

    /** Games that were added by an earlier version have its default settings. */
    private static void updateDefaults(Shortcut shortcut) {
        String version = shortcut.getExtra(DEFAULTS_VERSION_KEY);
        if (version.equals(DEFAULTS_VERSION)) return;

        UnityGame game = UnityGameScanner.inspect(new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container)));
        // It can be on a memory card that is not there at the moment.
        if (game == null) return;

        // The first version had a slow preset as the default.
        if (version.isEmpty() && shortcut.getExtra("box64Preset").equals(Box64Preset.STABILITY)) shortcut.putExtra("box64Preset", Box64Preset.UNITY);
        shortcut.putExtra("execArgs", addGraphicsArg(shortcut.getExtra("execArgs"), game));
        shortcut.putExtra(DEFAULTS_VERSION_KEY, DEFAULTS_VERSION);
        // With the new settings, the game may not need the safe ones any more.
        SafeStart.reset(shortcut);
        shortcut.saveData();
    }

    /**
     * Tells if the scripts of the game become code only while it runs. Box64 recommends to translate such code in small
     * blocks, because it changes so often.
     */
    public static boolean usesMono(Shortcut shortcut) {
        UnityGame game = UnityGameScanner.inspect(new File(WineUtils.dosToUnixPath(shortcut.path, shortcut.container)));
        return game != null && game.scriptingBackend == UnityGame.ScriptingBackend.MONO;
    }

    /** Lets a game use DirectX 11 if it would try DirectX 12 first, unless the user has chosen something else. */
    static String addGraphicsArg(String execArgs, UnityGame game) {
        if (UnityGraphicsAPI.isChosen(execArgs) || !UnityGraphicsAPI.prefersDirect3D12(game.executable, game.unityVersion)) return execArgs;
        return (execArgs+" "+DIRECT3D11_ARG).trim();
    }

    private static Shortcut getOrCreateShortcut(Container container, UnityGame game) {
        String dosPath = resolveDOSPath(container, game);
        if (dosPath == null) return null;

        File desktopDir = new File(container.getUserDir(), "Desktop");
        desktopDir.mkdirs();

        // Different games can share the same executable name.
        File file = new File(desktopDir, game.getName()+".desktop");
        for (int i = 2; file.exists(); i++) {
            Shortcut shortcut = new Shortcut(container, file);
            if (dosPath.equals(shortcut.path)) {
                updateDefaults(shortcut);
                return shortcut;
            }
            file = new File(desktopDir, game.getName()+" ("+i+").desktop");
        }

        String content = "[Desktop Entry]\n"+
                         "Type=Application\n"+
                         "Name="+game.getName()+"\n"+
                         "Exec=wine "+UnityPaths.escapeForExec(dosPath)+"\n"+
                         "StartupWMClass="+game.executable.getName()+"\n";
        if (!FileUtils.writeString(file, content)) return null;

        Shortcut shortcut = new Shortcut(container, file);
        shortcut.putExtra("box64Preset", Box64Preset.UNITY);
        shortcut.putExtra("execArgs", addGraphicsArg(DEFAULT_EXEC_ARGS, game));
        shortcut.putExtra("controlsProfile", DEFAULT_CONTROLS_PROFILE);
        shortcut.putExtra(DEFAULTS_VERSION_KEY, DEFAULTS_VERSION);
        shortcut.saveData();

        // Used by the "File Location" action of the shortcuts screen.
        MSLink.LinkInfo linkInfo = new MSLink.LinkInfo();
        linkInfo.targetPath = dosPath;
        linkInfo.iconLocation = dosPath;
        MSLink.createFile(linkInfo, shortcut.getLinkFile());
        return shortcut;
    }

    private static String resolveDOSPath(Container container, UnityGame game) {
        String unixPath = game.executable.getAbsolutePath();
        String dosPath = UnityPaths.toDOSPath(unixPath, container.drivesIterator());
        if (dosPath != null) return dosPath;

        String letter = UnityPaths.findFreeLetter(container.drivesIterator());
        if (letter == null) return null;
        container.setDrives(container.getDrives()+letter+":"+game.volumeRoot.getAbsolutePath());
        container.saveData();
        return UnityPaths.toDOSPath(unixPath, container.drivesIterator());
    }
}
