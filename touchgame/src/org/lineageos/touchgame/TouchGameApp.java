/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.touchgame;

import android.app.ActivityTaskManager;
import android.app.Application;
import android.app.TaskStackListener;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Puts the FocalTech touch IC in its game mode while a game is in the
 * foreground, the way MIUI's Game Turbo does, and keeps its edge filter
 * on the right edges when the game runs in landscape.
 *
 * The state goes to sys.touchgame.state ("<game> <rotation> <seq>"), which
 * vendor.touch-game applies through /dev/xiaomi-touch. The IC forgets the
 * settings whenever the panel suspends, so they are sent again after every
 * screen on.
 *
 * A game is an app in the Game Space list, an app that declares itself a
 * game, or an app built on a common game engine.
 */
public class TouchGameApp extends Application implements DisplayManager.DisplayListener {

    private static final String TAG = "TouchGame";

    private static final String PROP_STATE = "sys.touchgame.state";
    // Axion / Lineage Game Space: "pkg=mode;pkg=mode"
    private static final String GAMESPACE_LIST = "gamespace_game_list";

    // Native libraries of the common game engines
    private static final String[] GAME_ENGINE_LIBS = {
        "libunity.so", "libil2cpp.so",                         // Unity
        "libUE4.so", "libUnreal.so",                           // Unreal
        "libcocos2dcpp.so", "libcocos2djs.so", "libcocos.so",  // Cocos
        "libgodot_android.so",                                 // Godot
        "libgdx.so",                                           // libGDX
    };

    // The touch panel resumes with the display; give it a moment
    private static final long SCREEN_ON_DELAY_MS = 500;
    // A game that leaves the foreground for less than this (dialogs,
    // purchase sheets, a quick look at another app) keeps game mode
    private static final long GAME_EXIT_DELAY_MS = 5000;

    private DisplayManager mDisplayManager;
    private PackageManager mPackageManager;
    private Handler mHandler;

    private final Map<String, Boolean> mEngineCache = new HashMap<>();

    private String mTopPackage = "";
    private boolean mGame = false;
    private int mRotation = 0;
    private int mSeq = 0;

    private final Runnable mExitGame = () -> {
        mGame = false;
        publish(false);
    };

    private final BroadcastReceiver mScreenOnReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mHandler.postDelayed(() -> {
                if (mGame) publish(true);
            }, SCREEN_ON_DELAY_MS);
        }
    };

    private final TaskStackListener mTaskStackListener = new TaskStackListener() {
        @Override
        public void onTaskStackChanged() {
            mHandler.post(() -> updateGame());
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        // The touch IC is global, only the system user drives it
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;

        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        mHandler = new Handler(thread.getLooper());

        mPackageManager = getPackageManager();
        mDisplayManager = getSystemService(DisplayManager.class);
        mDisplayManager.registerDisplayListener(this, mHandler);
        registerReceiver(mScreenOnReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON),
                null, mHandler);

        try {
            ActivityTaskManager.getService().registerTaskStackListener(mTaskStackListener);
        } catch (Exception e) {
            Log.e(TAG, "Failed to register task stack listener", e);
        }

        mHandler.post(() -> {
            mRotation = getRotation();
            // Start from a known state after a reboot or a crash
            publish(true /* resend */);
            updateGame();
        });
    }

    @Override
    public void onDisplayAdded(int displayId) {
    }

    @Override
    public void onDisplayRemoved(int displayId) {
    }

    @Override
    public void onDisplayChanged(int displayId) {
        if (displayId != Display.DEFAULT_DISPLAY) return;
        int rotation = getRotation();
        if (rotation == mRotation) return;
        mRotation = rotation;
        if (mGame) publish(false);
    }

    private int getRotation() {
        Display display = mDisplayManager.getDisplay(Display.DEFAULT_DISPLAY);
        // Surface.ROTATION_0..270 are 0..3, the driver's panel orientation values
        return display != null ? display.getRotation() : 0;
    }

    private void updateGame() {
        String pkg = getTopPackage();
        if (pkg == null || pkg.equals(mTopPackage)) return;
        mTopPackage = pkg;

        if (isGame(pkg)) {
            mHandler.removeCallbacks(mExitGame);
            if (!mGame) {
                mGame = true;
                mRotation = getRotation();
                publish(true);
                Log.i(TAG, "Game mode on for " + pkg);
            }
        } else if (mGame && !mHandler.hasCallbacks(mExitGame)) {
            mHandler.postDelayed(mExitGame, GAME_EXIT_DELAY_MS);
        }
    }

    /** @param full ask vendor.touch-game to apply everything, not only a rotation change */
    private void publish(boolean full) {
        if (full) mSeq = (mSeq + 1) % 1000;
        String value = (mGame ? 1 : 0) + " " + mRotation + " " + mSeq;
        try {
            SystemProperties.set(PROP_STATE, value);
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to set " + PROP_STATE + ": " + e.getMessage());
        }
    }

    private static String getTopPackage() {
        try {
            ActivityTaskManager.RootTaskInfo info =
                    ActivityTaskManager.getService().getFocusedRootTaskInfo();
            if (info == null) return null;
            ComponentName top = info.topActivity;
            return top != null ? top.getPackageName() : null;
        } catch (Exception e) {
            Log.w(TAG, "Failed to get the focused task: " + e.getMessage());
            return null;
        }
    }

    private Set<String> getGameSpaceList() {
        Set<String> games = new HashSet<>();
        String list = Settings.System.getString(getContentResolver(), GAMESPACE_LIST);
        if (list == null) return games;
        for (String entry : list.split(";")) {
            String pkg = entry.split("=")[0].trim();
            if (!pkg.isEmpty()) games.add(pkg);
        }
        return games;
    }

    private boolean isGame(String pkg) {
        if (getGameSpaceList().contains(pkg)) return true;

        final ApplicationInfo ai;
        try {
            ai = mPackageManager.getApplicationInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }

        if (ai.category == ApplicationInfo.CATEGORY_GAME
                || (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0) {
            return true;
        }
        // Launcher, Settings and friends are never games
        if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0) return false;

        // Many games do not declare themselves as one; look for a game
        // engine instead. sourceDir changes on every update, so an updated
        // app is checked again.
        String key = pkg + ":" + ai.sourceDir;
        Boolean cached = mEngineCache.get(key);
        if (cached == null) {
            cached = hasGameEngine(ai);
            mEngineCache.put(key, cached);
            if (cached) Log.i(TAG, pkg + " uses a game engine");
        }
        return cached;
    }

    private static boolean hasGameEngine(ApplicationInfo ai) {
        // Extracted native libraries
        if (ai.nativeLibraryDir != null) {
            String[] libs = new File(ai.nativeLibraryDir).list();
            if (libs != null) {
                for (String lib : libs) {
                    if (isEngineLib(lib)) return true;
                }
            }
        }

        // Libraries kept inside the APKs (extractNativeLibs="false", splits)
        List<String> apks = new ArrayList<>();
        if (ai.sourceDir != null) apks.add(ai.sourceDir);
        if (ai.splitSourceDirs != null) apks.addAll(Arrays.asList(ai.splitSourceDirs));
        for (String apk : apks) {
            try (ZipFile zip = new ZipFile(apk)) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (!name.startsWith("lib/")) continue;
                    if (isEngineLib(name.substring(name.lastIndexOf('/') + 1))) return true;
                }
            } catch (IOException e) {
                Log.w(TAG, "Failed to read " + apk + ": " + e.getMessage());
            }
        }
        return false;
    }

    private static boolean isEngineLib(String lib) {
        for (String engine : GAME_ENGINE_LIBS) {
            if (engine.equals(lib)) return true;
        }
        return false;
    }
}
