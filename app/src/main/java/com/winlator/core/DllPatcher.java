package com.winlator.core;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Changes a few bytes of large files in the rootfs, so that the app does not have to contain them a second time. A list
 * in the assets describes the changes. They fit exactly one version of a file, any other file is left as it is.
 */
public abstract class DllPatcher {
    public static void apply(Context context, String listFile, File dir) {
        try {
            JSONArray entries = new JSONArray(FileUtils.readString(context, listFile));
            for (int i = 0; i < entries.length(); i++) {
                JSONObject entry = entries.getJSONObject(i);
                if (!apply(entry, new File(dir, entry.getString("file")))) Log.w("DllPatcher", entry.getString("file")+" was not changed");
            }
        }
        catch (JSONException e) {
            Log.e("DllPatcher", listFile, e);
        }
    }

    /** Returns true if the file contains the changes now. */
    static boolean apply(JSONObject entry, File file) throws JSONException {
        if (file.length() != entry.getLong("size")) return false;
        byte[] data = FileUtils.read(file);
        String hash = getHash(data);
        if (hash.equals(entry.getString("patchedSha256"))) return true;
        if (!hash.equals(entry.getString("sha256"))) return false;

        JSONArray changes = entry.getJSONArray("changes");
        for (int i = 0; i < changes.length(); i++) {
            JSONObject change = changes.getJSONObject(i);
            int offset = change.getInt("offset");
            String bytes = change.getString("bytes");
            for (int j = 0; j < bytes.length(); j += 2) data[offset++] = (byte)Integer.parseInt(bytes.substring(j, j + 2), 16);
        }
        if (!getHash(data).equals(entry.getString("patchedSha256"))) return false;

        // No Windows program would start if the app was ended while it writes into the file itself.
        File tempFile = new File(file.getPath()+".tmp");
        if (FileUtils.write(tempFile, data) && tempFile.length() == data.length) {
            tempFile.setExecutable(file.canExecute());
            if (tempFile.renameTo(file)) return true;
        }
        tempFile.delete();
        return false;
    }

    private static String getHash(byte[] data) {
        if (data == null) return "";
        try {
            StringBuilder hash = new StringBuilder();
            for (byte value : MessageDigest.getInstance("SHA-256").digest(data)) hash.append(String.format("%02x", value));
            return hash.toString();
        }
        catch (NoSuchAlgorithmException e) {
            return "";
        }
    }
}
