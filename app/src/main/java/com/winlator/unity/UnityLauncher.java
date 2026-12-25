package com.winlator.unity;

import android.content.Context;

import com.winlator.box64.Box64Preset;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.win32.MSLink;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;

/** Prepares the Wine container and the per-game shortcut that XServerDisplayActivity runs. */
public class UnityLauncher {
    private static final String CONTAINER_NAME = "Unity";
    private static final String CONTAINER_MARKER = "unityContainer";
    /** Disables the multithreaded renderer, the most common cause of Unity crashes under Box64. */
    private static final String DEFAULT_EXEC_ARGS = "-force-gfx-direct";
    /** Id of the bundled "FPS" profile: WASD, mouse buttons and common keys. */
    private static final String DEFAULT_CONTROLS_PROFILE = "4";
    private final ContainerManager manager;

    public UnityLauncher(Context context) {
        manager = new ContainerManager(context);
    }

    public boolean hasContainer() {
        return findContainer() != null;
    }

    /** Calls back on the UI thread with the shortcut of the game, or null on failure. */
    public void prepare(UnityGame game, Callback<Shortcut> callback) {
        Container container = findContainer();
        if (container != null) {
            callback.call(getOrCreateShortcut(container, game));
            return;
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", CONTAINER_NAME);
            data.put("graphicsDriver", GraphicsDrivers.getDefaultDriver(manager.getContext()));
            data.put("wincomponents", Container.DEFAULT_WINCOMPONENTS);
            data.put("extraData", (new JSONObject()).put(CONTAINER_MARKER, "t"));
            manager.createContainerAsync(data, (newContainer) ->
                callback.call(newContainer != null ? getOrCreateShortcut(newContainer, game) : null));
        }
        catch (JSONException e) {
            callback.call(null);
        }
    }

    private Container findContainer() {
        for (Container container : manager.getContainers()) {
            if (container.getExtra(CONTAINER_MARKER).equals("t")) return container;
        }
        return null;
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
            if (dosPath.equals(shortcut.path)) return shortcut;
            file = new File(desktopDir, game.getName()+" ("+i+").desktop");
        }

        String content = "[Desktop Entry]\n"+
                         "Type=Application\n"+
                         "Name="+game.getName()+"\n"+
                         "Exec=wine "+UnityPaths.escapeForExec(dosPath)+"\n"+
                         "StartupWMClass="+game.executable.getName()+"\n";
        if (!FileUtils.writeString(file, content)) return null;

        Shortcut shortcut = new Shortcut(container, file);
        shortcut.putExtra("box64Preset", Box64Preset.STABILITY);
        shortcut.putExtra("execArgs", DEFAULT_EXEC_ARGS);
        shortcut.putExtra("controlsProfile", DEFAULT_CONTROLS_PROFILE);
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
