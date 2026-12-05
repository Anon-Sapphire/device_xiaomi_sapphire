/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.sunlight;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Watches the light sensor and picks the HBM level for vendor.sunlight-hbm.
 *
 * The daemon only applies the level while the framework keeps the panel at
 * its own maximum (2047), so this class never has to fight the brightness
 * slider or auto-brightness: it just says how much brighter the maximum may
 * go right now.
 */
public final class SunlightController implements SensorEventListener {

    private static final String TAG = "Sunlight";
    private static final String PROP_LEVEL = "sys.sunlight.hbm";

    static final int NORMAL_MAX = 2047;
    private static final int HBM_MIN = 3000;
    private static final int HBM_MAX = 4095;
    // Ignore small level changes so the panel does not step all the time
    private static final int LEVEL_STEP = 128;

    private static final float ENTER_LUX = 10000f;
    private static final float EXIT_LUX = 5000f;
    private static final float FULL_LUX = 40000f;
    private static final long ENTER_DELAY_MS = 2000;
    private static final long EXIT_DELAY_MS = 4000;

    private static final float HOT_C = 42f;
    private static final float COOL_C = 39f;

    private static final String CHANNEL = "sunlight_heat";
    private static final int NOTIFICATION_ID = 1;

    private static SunlightController sInstance;

    private final Context mContext;
    private final Handler mHandler;
    private final SensorManager mSensorManager;
    private final Sensor mLightSensor;
    private final NotificationManager mNotificationManager;
    private final CopyOnWriteArrayList<Runnable> mListeners = new CopyOnWriteArrayList<>();

    private boolean mSensorOn;
    private volatile boolean mScreenOn;
    private long mAboveSince = -1;
    private long mBelowSince = -1;
    private boolean mHotNotified;

    // Read by the UI thread
    private volatile float mLux = -1;
    private volatile int mLevel;
    private volatile float mTempC = Float.NaN;
    private volatile boolean mHot;

    private final Runnable mEvaluate = this::evaluate;

    private final BroadcastReceiver mScreenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mScreenOn = Intent.ACTION_SCREEN_ON.equals(intent.getAction());
            update();
        }
    };

    private final BroadcastReceiver mBatteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            if (tenths == Integer.MIN_VALUE) return;
            mTempC = tenths / 10f;
            boolean hot = mHot ? mTempC > COOL_C : mTempC >= HOT_C;
            if (hot != mHot) {
                mHot = hot;
                Log.i(TAG, (hot ? "Too hot, pausing at " : "Cooled down at ") + mTempC + "C");
                evaluate();
            } else {
                notifyListeners();
            }
        }
    };

    private final ContentObserver mBrightnessModeObserver;

    // Kept as a field: SharedPreferences only holds weak references
    private final SharedPreferences.OnSharedPreferenceChangeListener mPrefsListener =
            (prefs, key) -> update();

    static synchronized SunlightController get(Context context) {
        if (sInstance == null) {
            sInstance = new SunlightController(context.getApplicationContext());
        }
        return sInstance;
    }

    private SunlightController(Context context) {
        mContext = context;
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        mHandler = new Handler(thread.getLooper());
        mSensorManager = context.getSystemService(SensorManager.class);
        mLightSensor = mSensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        mNotificationManager = context.getSystemService(NotificationManager.class);
        mBrightnessModeObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                update();
            }
        };
    }

    void start() {
        mNotificationManager.createNotificationChannel(new NotificationChannel(CHANNEL,
                mContext.getString(R.string.heat_channel), NotificationManager.IMPORTANCE_LOW));

        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        mContext.registerReceiver(mScreenReceiver, screen, null, mHandler);
        mContext.registerReceiver(mBatteryReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED), null, mHandler);
        mContext.getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE), false,
                mBrightnessModeObserver, UserHandle.USER_ALL);
        Sunlight.prefs(mContext).registerOnSharedPreferenceChangeListener(mPrefsListener);

        mHandler.post(() -> {
            mScreenOn = mContext.getSystemService(PowerManager.class).isInteractive();
            // A previous process may have left a level behind
            mLevel = -1;
            setLevel(0);
            update();
        });
    }

    void addListener(Runnable listener) {
        mListeners.add(listener);
    }

    void removeListener(Runnable listener) {
        mListeners.remove(listener);
    }

    float getLux() {
        return mLux;
    }

    int getLevel() {
        return mLevel;
    }

    float getTempC() {
        return mTempC;
    }

    boolean isHot() {
        return mHot;
    }

    boolean isScreenOn() {
        return mScreenOn;
    }

    boolean isAutoBrightness() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL, UserHandle.USER_CURRENT)
                == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
    }

    /** Whether the current settings allow a boost at all. */
    boolean isArmed() {
        return Sunlight.isEnabled(mContext)
                && (Sunlight.WHEN_MAX.equals(Sunlight.getWhen(mContext)) || isAutoBrightness());
    }

    private void update() {
        if (!mHandler.getLooper().isCurrentThread()) {
            mHandler.post(this::update);
            return;
        }
        boolean want = mLightSensor != null && mScreenOn && isArmed();
        if (want != mSensorOn) {
            mSensorOn = want;
            if (want) {
                mSensorManager.registerListener(this, mLightSensor,
                        SensorManager.SENSOR_DELAY_NORMAL, mHandler);
            } else {
                mSensorManager.unregisterListener(this);
                mLux = -1;
                mAboveSince = mBelowSince = -1;
            }
        }
        evaluate();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        mLux = event.values[0];
        evaluate();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private void evaluate() {
        mHandler.removeCallbacks(mEvaluate);
        if (!mSensorOn || mLux < 0) {
            setLevel(0);
            return;
        }

        long now = SystemClock.elapsedRealtime();
        boolean boosting = mLevel > 0;
        int target = 0;

        if (mLux >= ENTER_LUX) {
            mBelowSince = -1;
            if (mAboveSince < 0) mAboveSince = now;
            long wait = ENTER_DELAY_MS - (now - mAboveSince);
            if (boosting || wait <= 0) {
                target = levelFor(mLux);
            } else {
                // The light sensor only reports changes, so check back
                mHandler.postDelayed(mEvaluate, wait);
            }
        } else if (boosting && mLux >= EXIT_LUX) {
            // In between: hold the current boost
            mAboveSince = mBelowSince = -1;
            target = mLevel;
        } else {
            mAboveSince = -1;
            if (boosting) {
                if (mBelowSince < 0) mBelowSince = now;
                long wait = EXIT_DELAY_MS - (now - mBelowSince);
                if (wait > 0) {
                    target = mLevel;
                    mHandler.postDelayed(mEvaluate, wait);
                }
            }
        }

        if (mHot && target > 0) {
            target = 0;
            if (!mHotNotified) showHotNotification();
        } else if (!mHot && mHotNotified) {
            mNotificationManager.cancel(NOTIFICATION_ID);
            mHotNotified = false;
        }

        if (target > 0 && mLevel > 0 && Math.abs(target - mLevel) < LEVEL_STEP) {
            target = mLevel;
        }
        setLevel(target);
    }

    private static int levelFor(float lux) {
        float f = (lux - ENTER_LUX) / (FULL_LUX - ENTER_LUX);
        f = Math.max(0f, Math.min(1f, f));
        return Math.round(HBM_MIN + (HBM_MAX - HBM_MIN) * f);
    }

    private void setLevel(int level) {
        if (level != mLevel) {
            mLevel = level;
            SystemProperties.set(PROP_LEVEL, Integer.toString(level));
            Log.i(TAG, "HBM level " + level + " at " + mLux + " lux");
        }
        notifyListeners();
    }

    private void showHotNotification() {
        Intent intent = new Intent(mContext, SunlightActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(mContext, 0, intent,
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(mContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_sunlight)
                .setContentTitle(mContext.getString(R.string.heat_title))
                .setContentText(mContext.getString(R.string.heat_text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build();
        mNotificationManager.notify(NOTIFICATION_ID, n);
        mHotNotified = true;
    }

    private void notifyListeners() {
        for (Runnable listener : mListeners) {
            listener.run();
        }
    }
}
