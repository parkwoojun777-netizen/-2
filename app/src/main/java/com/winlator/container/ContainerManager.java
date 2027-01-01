package com.winlator.container;

import android.content.Context;
import android.os.Handler;

import com.winlator.R;
import com.winlator.core.Callback;
import com.winlator.core.FileUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.WineInfo;
import com.winlator.xenvironment.RootFS;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

public class ContainerManager {
    /** New containers get their final name at the end, so that an interrupted creation never looks like a container. */
    private static final String TEMP_DIR_NAME = "new-container";
    private static final Object creationLock = new Object();
    private final ArrayList<Container> containers = new ArrayList<>();
    private int maxContainerId = 0;
    private final File homeDir;
    private final Context context;

    public ContainerManager(Context context) {
        this.context = context;
        File rootDir = RootFS.find(context).getRootDir();
        homeDir = new File(rootDir, "home");
        loadContainers();
    }

    public Context getContext() {
        return context;
    }

    public ArrayList<Container> getContainers() {
        return containers;
    }

    private void loadContainers() {
        containers.clear();
        maxContainerId = 0;

        File[] files = getContainerDirs();
        if (files == null) return;
        for (File file : files) {
            try {
                Container container = new Container(getContainerId(file));
                container.setRootDir(file);
                if (!container.getConfigFile().isFile()) continue;
                container.loadData(new JSONObject(FileUtils.readString(container.getConfigFile())));
                containers.add(container);
                maxContainerId = Math.max(maxContainerId, container.id);
            }
            catch (JSONException e) {}
        }
    }

    private File[] getContainerDirs() {
        return homeDir.listFiles((dir, name) -> name.matches(RootFS.USER+"-[0-9]+"));
    }

    private static int getContainerId(File containerDir) {
        return Integer.parseInt(containerDir.getName().substring(RootFS.USER.length() + 1));
    }

    public void activateContainer(Container container) {
        container.setRootDir(new File(homeDir, RootFS.USER+"-"+container.id));
        File file = new File(homeDir, RootFS.USER);
        file.delete();
        FileUtils.symlink(RootFS.USER+"-"+container.id, file.getPath());
    }

    public void createContainerAsync(final JSONObject data, Callback<Container> callback) {
        final Handler handler = new Handler();
        Executors.newSingleThreadExecutor().execute(() -> {
            final Container container = createContainer(data);
            handler.post(() -> callback.call(container));
        });
    }

    public void duplicateContainerAsync(Container container, Runnable callback) {
        final Handler handler = new Handler();
        Executors.newSingleThreadExecutor().execute(() -> {
            duplicateContainer(container);
            handler.post(callback);
        });
    }

    public void removeContainerAsync(Container container, Runnable callback) {
        final Handler handler = new Handler();
        Executors.newSingleThreadExecutor().execute(() -> {
            removeContainer(container);
            handler.post(callback);
        });
    }

    public Container createContainer(JSONObject data) {
        synchronized (creationLock) {
            File tempDir = createTempDir();
            if (tempDir == null) return null;

            try {
                int id = findFreeContainerId();
                data.put("id", id);

                Container container = new Container(id);
                container.setRootDir(tempDir);
                container.loadData(data);

                boolean isMainWineVersion = !data.has("wineVersion") || WineInfo.isMainWineVersion(data.getString("wineVersion"));
                if (!isMainWineVersion) container.setWineVersion(data.getString("wineVersion"));

                if (extractContainerPatternFile(container.getWineVersion(), tempDir) && finishContainer(container)) return container;
            }
            catch (JSONException e) {}
            FileUtils.delete(tempDir);
            return null;
        }
    }

    private void duplicateContainer(Container srcContainer) {
        synchronized (creationLock) {
            File tempDir = createTempDir();
            if (tempDir == null) return;

            if (!FileUtils.copy(srcContainer.getRootDir(), tempDir, (file) -> FileUtils.chmod(file, 0771))) {
                FileUtils.delete(tempDir);
                return;
            }

            Container dstContainer = new Container(findFreeContainerId());
            dstContainer.setRootDir(tempDir);
            dstContainer.setName(srcContainer.getName()+" ("+context.getString(R.string.copy)+")");
            dstContainer.setScreenSize(srcContainer.getScreenSize());
            dstContainer.setEnvVars(srcContainer.getEnvVars());
            dstContainer.setCPUList(srcContainer.getCPUList());
            dstContainer.setCPUListWoW64(srcContainer.getCPUListWoW64());
            dstContainer.setGraphicsDriver(srcContainer.getGraphicsDriver());
            dstContainer.setGraphicsDriverConfig(srcContainer.getGraphicsDriverConfig());
            dstContainer.setDXWrapper(srcContainer.getDXWrapper());
            dstContainer.setDXWrapperConfig(srcContainer.getDXWrapperConfig());
            dstContainer.setAudioDriver(srcContainer.getAudioDriver());
            dstContainer.setAudioDriverConfig(srcContainer.getAudioDriverConfig());
            dstContainer.setWinComponents(srcContainer.getWinComponents());
            dstContainer.setDrives(srcContainer.getDrives());
            dstContainer.setHUDMode(srcContainer.getHUDMode());
            dstContainer.setStartupSelection(srcContainer.getStartupSelection());
            dstContainer.setBox64Preset(srcContainer.getBox64Preset());
            dstContainer.setDesktopTheme(srcContainer.getDesktopTheme());
            dstContainer.setLanguage(srcContainer.getLanguage());
            if (!finishContainer(dstContainer)) FileUtils.delete(tempDir);
        }
    }

    /** Also removes what is left of earlier containers that were not finished because the app was closed. */
    private File createTempDir() {
        File[] files = getContainerDirs();
        if (files != null) {
            for (File file : files) {
                Container container = new Container(getContainerId(file));
                container.setRootDir(file);
                if (!container.getConfigFile().exists()) FileUtils.delete(file);
            }
        }

        File tempDir = new File(homeDir, TEMP_DIR_NAME);
        FileUtils.delete(tempDir);
        return tempDir.mkdirs() ? tempDir : null;
    }

    private int findFreeContainerId() {
        int id = maxContainerId + 1;
        while ((new File(homeDir, RootFS.USER+"-"+id)).exists()) id++;
        return id;
    }

    private boolean finishContainer(Container container) {
        File containerDir = new File(homeDir, RootFS.USER+"-"+container.id);
        container.saveData();
        if (!container.getRootDir().renameTo(containerDir)) return false;

        container.setRootDir(containerDir);
        maxContainerId = container.id;
        containers.add(container);
        return true;
    }

    private void removeContainer(Container container) {
        if (FileUtils.delete(container.getRootDir())) containers.remove(container);
    }

    public ArrayList<Shortcut> loadShortcuts(Shortcut selectedFolder) {
        ArrayList<Shortcut> shortcuts = new ArrayList<>();

        if (selectedFolder != null) {
            File[] files = selectedFolder.file.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.getName().endsWith(".desktop") || file.isDirectory()) {
                        shortcuts.add(new Shortcut(selectedFolder.container, file));
                    }
                }
            }
        }
        else {
            for (Container container : containers) {
                File desktopDir = new File(container.getUserDir(), "Desktop");
                File[] files = desktopDir.listFiles();
                if (files != null) {
                    for (File file : files) {
                        if (file.getName().endsWith(".desktop") || file.isDirectory()) {
                            shortcuts.add(new Shortcut(container, file));
                        }
                    }
                }
            }
        }

        shortcuts.sort((a, b) -> {
            int value = Boolean.compare(b.file.isDirectory(), a.file.isDirectory());
            if (value == 0) value = a.name.compareTo(b.name);
            return value;
        });
        return shortcuts;
    }

    public ArrayList<FileInfo> loadFiles(Container container, FileInfo parent) {
        ArrayList<FileInfo> fileInfos = new ArrayList<>();

        if (parent != null) {
            fileInfos = parent.list();
        }
        else {
            String rootPath = container.getRootDir().getPath();
            fileInfos.add(new FileInfo(container, "C:", rootPath+"/.wine/drive_c", FileInfo.Type.DRIVE));
            for (Drive drive : container.drivesIterator()) {
                fileInfos.add(new FileInfo(container, drive.letter+":", drive.path, FileInfo.Type.DRIVE));
            }

            File userDir = container.getUserDir();
            File documentsDir = new File(userDir, "Documents");
            File favoritesDir = new File(userDir, "Favorites");

            fileInfos.add(new FileInfo(container, documentsDir.getName(), documentsDir.getPath(), FileInfo.Type.DIRECTORY));
            fileInfos.add(new FileInfo(container, favoritesDir.getName(), favoritesDir.getPath(), FileInfo.Type.DIRECTORY));

            Collections.sort(fileInfos);
        }
        return fileInfos;
    }

    public int getNextContainerId() {
        return maxContainerId + 1;
    }

    public Container getContainerById(int id) {
        for (Container container : containers) if (container.id == id) return container;
        return null;
    }

    private boolean copyCommonDlls(RootFS rootFS, String srcName, String dstName, JSONObject commonDlls, File containerDir) throws JSONException {
        File srcDir = new File(rootFS.getRootDir(), rootFS.getWinePath()+"/lib/wine/"+srcName);
        File dstDir = new File(containerDir, ".wine/drive_c/windows/"+dstName);
        JSONArray dlnames = commonDlls.getJSONArray(dstName);
        dstDir.mkdirs();

        // These are hundreds of files, therefore several of them are copied at the same time.
        return IntStream.range(0, dlnames.length()).parallel().allMatch((i) -> {
            File srcFile = new File(srcDir, dlnames.optString(i));
            return !srcFile.isFile() || FileUtils.copy(srcFile, new File(dstDir, srcFile.getName()));
        });
    }

    private boolean extractContainerPatternFile(String wineVersion, File containerDir) {
        boolean result;
        RootFS rootFS = RootFS.find(context);
        if (!WineInfo.isMainWineVersion(wineVersion)) {
            File installedWineDir = rootFS.getInstalledWineDir();
            WineInfo wineInfo = WineInfo.fromIdentifier(context, wineVersion);
            rootFS.setWinePath(wineInfo.path);
            File file = new File(installedWineDir, "container-pattern-"+wineInfo.fullVersion()+".tzst");
            result = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, file, containerDir);
        }
        else result = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "container_pattern.tzst", containerDir);

        if (result) {
            try {
                JSONObject commonDlls = new JSONObject(FileUtils.readString(context, "common_dlls.json"));
                result = copyCommonDlls(rootFS, "x86_64-windows", "system32", commonDlls, containerDir) &&
                         copyCommonDlls(rootFS, "i386-windows", "syswow64", commonDlls, containerDir);
            }
            catch (JSONException e) {
                return false;
            }
        }

        return result;
    }
}
