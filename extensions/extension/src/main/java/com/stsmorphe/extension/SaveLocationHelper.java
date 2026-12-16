package com.stsmorphe.extension;

import android.Manifest;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Resolves, validates, and migrates custom external save directories passed through
 * {@link StsNativeActivity#getExternalFilesDir(String)} into Slay the Spire's native engine.
 */
public final class SaveLocationHelper {
    public static final String META_SAVE_PATH = "com.stsmorphe.save_path";
    public static final String META_MIGRATE_EXISTING = "com.stsmorphe.migrate_existing";
    public static final String META_PROMPT_ON_LAUNCH = "com.stsmorphe.prompt_on_launch";
    public static final String DEFAULT_RELATIVE_PATH = "Documents/SlayTheSpire";

    private static final String TAG = "StsSaveLocation";
    private static final String PREFS_NAME = "stsmorphe_save_prefs";
    private static final String KEY_CUSTOM_PATH_OVERRIDE = "custom_save_path";
    private static final String KEY_MIGRATED_DONE = "legacy_migrated_once";
    private static final String PROBE_FILE_NAME = ".sts_write_probe";

    private SaveLocationHelper() {
    }

    public static String getDefaultConfiguredPath(Context context) {
        Bundle meta = getAppMetaData(context);
        if (meta != null) {
            String value = meta.getString(META_SAVE_PATH);
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return DEFAULT_RELATIVE_PATH;
    }

    public static String getActiveConfiguredPath(Context context) {
        String override = getUserOverridePath(context);
        if (override != null && !override.isEmpty()) {
            return override;
        }
        return getDefaultConfiguredPath(context);
    }

    public static String getUserOverridePath(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CUSTOM_PATH_OVERRIDE, null);
    }

    public static void setUserOverridePath(Context context, String path) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CUSTOM_PATH_OVERRIDE, path == null ? null : path.trim())
                .apply();
    }

    public static boolean isMigrateEnabled(Context context) {
        Bundle meta = getAppMetaData(context);
        return meta == null || meta.getBoolean(META_MIGRATE_EXISTING, true);
    }

    public static boolean isPromptOnLaunchEnabled(Context context) {
        Bundle meta = getAppMetaData(context);
        return meta != null && meta.getBoolean(META_PROMPT_ON_LAUNCH, false);
    }

    public static File getAppMediaSaveDir(Context context) {
        File[] mediaDirs = context.getApplicationContext().getExternalMediaDirs();
        if (mediaDirs != null) {
            for (File dir : mediaDirs) {
                if (dir != null) {
                    return dir;
                }
            }
        }
        return null;
    }

    public static File getLegacyExternalSaveDir(Context context) {
        return context.getApplicationContext().getExternalFilesDir(null);
    }

    public static File resolveConfiguredDirectory(Context context) {
        return resolveDirectorySpec(context, getActiveConfiguredPath(context));
    }

    public static File resolveDirectorySpec(Context context, String spec) {
        String clean = spec == null ? "" : spec.trim();
        if (clean.isEmpty()) {
            clean = DEFAULT_RELATIVE_PATH;
        }

        if ("media".equalsIgnoreCase(clean)) {
            File mediaDir = getAppMediaSaveDir(context);
            if (mediaDir != null) {
                return mediaDir;
            }
            return getLegacyExternalSaveDir(context);
        }

        if ("internal".equalsIgnoreCase(clean)) {
            return new File(context.getApplicationContext().getFilesDir(), "sts_saves");
        }

        if (clean.startsWith("/")) {
            return new File(clean);
        }

        File storageRoot = Environment.getExternalStorageDirectory();
        if (storageRoot == null) {
            return null;
        }
        return new File(storageRoot, clean);
    }

    public static boolean isAppScopedDirectory(Context context, File dir) {
        if (dir == null) {
            return false;
        }
        String targetPath = normalizePath(dir);
        Context app = context.getApplicationContext();

        if (isSameOrChild(targetPath, app.getFilesDir())) {
            return true;
        }
        if (isSameOrChild(targetPath, app.getCacheDir())) {
            return true;
        }
        if (isSameOrChild(targetPath, app.getExternalFilesDir(null))) {
            return true;
        }
        File[] mediaDirs = app.getExternalMediaDirs();
        if (mediaDirs != null) {
            for (File mediaDir : mediaDirs) {
                if (isSameOrChild(targetPath, mediaDir)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean hasStoragePermission(Context context, File targetDir) {
        if (targetDir == null) {
            return false;
        }
        if (isAppScopedDirectory(context, targetDir)) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        if (Build.VERSION.SDK_INT >= 23) {
            return context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                    && context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static boolean isTargetReady(Context context) {
        File dir = resolveConfiguredDirectory(context);
        return hasStoragePermission(context, dir) && ensureWritableDirectory(dir);
    }

    public static File resolveWritableSaveDir(Context context) {
        File dir = resolveConfiguredDirectory(context);
        if (hasStoragePermission(context, dir) && ensureWritableDirectory(dir)) {
            return dir;
        }
        return null;
    }

    public static boolean ensureWritableDirectory(File dir) {
        if (dir == null) {
            return false;
        }
        if (!dir.exists() && !dir.mkdirs()) {
            return false;
        }
        if (!dir.isDirectory()) {
            return false;
        }
        File probe = new File(dir, PROBE_FILE_NAME);
        try {
            if (probe.exists() && !probe.delete()) {
                return false;
            }
            if (!probe.createNewFile()) {
                return false;
            }
            //noinspection ResultOfMethodCallIgnored
            probe.delete();
            return true;
        } catch (IOException | SecurityException e) {
            Log.w(TAG, "Save directory not writable: " + dir.getAbsolutePath(), e);
            return false;
        }
    }

    /**
     * Converts a system folder-picker (ACTION_OPEN_DOCUMENT_TREE) URI into a real POSIX path.
     * Returns null for virtual/non-filesystem providers that native C++ cannot open directly.
     */
    public static String resolveTreeUriToPath(Uri treeUri) {
        if (treeUri == null) {
            return null;
        }
        if (!"com.android.externalstorage.documents".equals(treeUri.getAuthority())) {
            return null;
        }
        String docId;
        try {
            docId = DocumentsContract.getTreeDocumentId(treeUri);
        } catch (RuntimeException e) {
            return null;
        }
        if (docId == null || docId.isEmpty()) {
            return null;
        }
        int colonIdx = docId.indexOf(':');
        String volumeId = colonIdx >= 0 ? docId.substring(0, colonIdx) : docId;
        String relPath = colonIdx >= 0 ? docId.substring(colonIdx + 1) : "";

        File base;
        if ("primary".equalsIgnoreCase(volumeId)) {
            base = Environment.getExternalStorageDirectory();
        } else {
            base = new File("/storage", volumeId);
        }
        if (base == null) {
            return null;
        }
        File resolved = relPath.isEmpty() ? base : new File(base, relPath);
        return resolved.getAbsolutePath();
    }

    public static boolean hasLegacySaves(Context context) {
        File target = resolveConfiguredDirectory(context);
        File legacy = getLegacyExternalSaveDir(context);
        if (legacy == null || target == null || normalizePath(legacy).equals(normalizePath(target))) {
            return false;
        }
        return hasSaveContent(legacy);
    }

    /**
     * Non-destructively copies existing saves from Android/data/.../files into the custom folder
     * the first time the custom folder is empty.
     */
    public static int migrateLegacySavesIfNeeded(Context context) {
        if (!isMigrateEnabled(context)) {
            return 0;
        }
        File target = resolveWritableSaveDir(context);
        File legacy = getLegacyExternalSaveDir(context);
        if (target == null || legacy == null || normalizePath(legacy).equals(normalizePath(target))) {
            return 0;
        }
        if (!hasSaveContent(legacy) || hasSaveContent(target)) {
            return 0;
        }

        int copied = copyDirectoryMissingFiles(legacy, target);
        if (copied > 0) {
            context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_MIGRATED_DONE, true)
                    .apply();
            Log.i(TAG, "Migrated " + copied + " save file(s) to " + target.getAbsolutePath());
        }
        return copied;
    }

    private static boolean hasSaveContent(File root) {
        if (root == null || !root.isDirectory()) {
            return false;
        }
        String[] subdirs = new String[]{"preferences", "saves", "runs", "betaPreferences"};
        for (String name : subdirs) {
            File child = new File(root, name);
            if (child.isDirectory()) {
                File[] entries = child.listFiles();
                if (entries != null && entries.length > 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int copyDirectoryMissingFiles(File srcDir, File dstDir) {
        if (!srcDir.isDirectory()) {
            return 0;
        }
        if (!dstDir.exists() && !dstDir.mkdirs()) {
            return 0;
        }
        File[] children = srcDir.listFiles();
        if (children == null) {
            return 0;
        }

        int count = 0;
        byte[] buffer = new byte[16384];
        for (File child : children) {
            String name = child.getName();
            if (PROBE_FILE_NAME.equals(name)) {
                continue;
            }
            File target = new File(dstDir, name);
            if (child.isDirectory()) {
                count += copyDirectoryMissingFiles(child, target);
            } else if (child.isFile() && !target.exists()) {
                if (copySingleFile(child, target, buffer)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean copySingleFile(File src, File dst, byte[] buffer) {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            //noinspection ResultOfMethodCallIgnored
            dst.setLastModified(src.lastModified());
            return true;
        } catch (IOException e) {
            Log.w(TAG, "Failed migrating file: " + src.getAbsolutePath(), e);
            return false;
        }
    }

    private static Bundle getAppMetaData(Context context) {
        try {
            ApplicationInfo info = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
            return info.metaData;
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private static String normalizePath(File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException e) {
            return file.getAbsolutePath();
        }
    }

    private static boolean isSameOrChild(String candidatePath, File parent) {
        if (parent == null) {
            return false;
        }
        String parentPath = normalizePath(parent);
        return candidatePath.equals(parentPath) || candidatePath.startsWith(parentPath + File.separator);
    }
}
