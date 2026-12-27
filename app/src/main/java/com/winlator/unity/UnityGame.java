package com.winlator.unity;

import java.io.File;
import java.util.Objects;

/** A Windows build of a Unity game found on the device. */
public class UnityGame {
    public enum Architecture {X86, X86_64, UNSUPPORTED}
    public enum ScriptingBackend {MONO, IL2CPP}

    public final File executable;
    /** Root of the storage volume that contains the game; mapped as a Wine drive when needed. */
    public final File volumeRoot;
    /** Editor version such as "2021.3.5f1", or null when it could not be read. */
    public final String unityVersion;
    public final Architecture architecture;
    public final ScriptingBackend scriptingBackend;
    public final boolean hasAntiCheat;
    public final boolean usesSteam;

    public UnityGame(File executable, File volumeRoot, String unityVersion, Architecture architecture, ScriptingBackend scriptingBackend, boolean hasAntiCheat, boolean usesSteam) {
        this.executable = executable;
        this.volumeRoot = volumeRoot;
        this.unityVersion = unityVersion;
        this.architecture = architecture;
        this.scriptingBackend = scriptingBackend;
        this.hasAntiCheat = hasAntiCheat;
        this.usesSteam = usesSteam;
    }

    public String getName() {
        String name = executable.getName();
        return name.substring(0, name.length() - UnityGameScanner.EXE_SUFFIX.length());
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof UnityGame)) return false;
        UnityGame other = (UnityGame)obj;
        return executable.equals(other.executable) && volumeRoot.equals(other.volumeRoot) && Objects.equals(unityVersion, other.unityVersion) &&
               architecture == other.architecture && scriptingBackend == other.scriptingBackend &&
               hasAntiCheat == other.hasAntiCheat && usesSteam == other.usesSteam;
    }

    @Override
    public int hashCode() {
        return executable.hashCode();
    }
}
