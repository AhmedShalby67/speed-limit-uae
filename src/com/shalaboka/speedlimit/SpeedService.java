package com.shalaboka.speedlimit;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import java.io.IOException;

/**
 * Shows speed and speed limit over DiPlay's CarPlay screen while the car moves. An accessibility
 * service because Android restarts it by itself after a boot or a kill, tells it which screen opened,
 * and lets it draw on top, all from one switch.
 */
public final class SpeedService extends AccessibilityService implements LocationListener {
    static final String PREFS = "speed";

    private static final String TAG = "SpeedLimit";
    private static final String CHANNEL_SERVICE = "speed", CHANNEL_UPDATES = "updates";
    private static final String DIPLAY_PACKAGE = "com.shihab.diplay";
    private static final String CARPLAY_SCREEN = "CarPlayHostActivity";
    /**
     * Sent by the patched DiPlay, which can see the CarPlay picture, at every change and every few seconds:
     * "split" (one app or the split screen), "maps" (Google's speed is on screen), "front" (false as DiPlay's
     * CarPlay screen closes) and "seen" (what it measured, for the log). Each is left out when unknown.
     */
    private static final String ACTION_LAYOUT = "com.shalaboka.speedlimit.LAYOUT";
    /** Tells our own home screen app (CarHome) the limit and the trip with every position, never the position. */
    private static final String ACTION_DRIVE = "com.shalaboka.speedlimit.DRIVE", HOME_PACKAGE = "com.shalaboka.carhome";
    private static final long LAYOUT_KNOWN_MS = 60_000;
    /** Without news for this long, the last word on the map no longer counts. */
    private static final long MAPS_KNOWN_MS = 15_000;
    static final float MOVING_KMH = 5;
    /** Longer than any red light. */
    private static final long PARKED_MS = 5 * 60_000;
    /** An old speed is wrong within seconds; the limit of the road stays right through a tunnel. */
    private static final long SPEED_LOST_MS = 5_000, LIMIT_LOST_MS = 60_000;
    private static final long PREVIEW_MS = 20_000;
    private static final int FIXES_TO_SWITCH = 2;
    private static final long LONG_PRESS_MS = 600;
    private static final long RETRY_UPDATE_MS = 60 * 60 * 1000;

    private static SpeedService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private SignView sign;
    private LimitPicker picker;
    /** Where the shown limit was last looked up; a standing car has no heading to look with. */
    private Location lastOnRoad;
    private final Runnable showOrHide = this::showOrHide;
    private final Runnable endPreview = this::endPreview;
    private volatile RoadLimits roads;
    private volatile boolean roadsFailed;
    private DriveLog log;
    private final Trip trip = new Trip();
    private boolean isOver;
    // ponytail: assumed true until the first screen change, so a restart mid-drive still shows the sign.
    private boolean carPlayInFront = true;
    private String frontScreen = "";
    private boolean split;
    private boolean mapsOnScreen = true;
    private long lastLayout;
    private long lastMaps;
    private String shownAs = "";
    private long lastMoving;
    private long lastFix;
    private long previewUntil;
    private long lastUpdateTry = -RETRY_UPDATE_MS;
    private float grabX;
    private float grabY;
    private int speedNow;
    private int shownLimit;
    private int candidate;
    private int candidateFixes;

    static SpeedService get() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        if (log == null) log = new DriveLog(this);
        showNotification();
        if (sign == null) {
            sign = new SignView(this);
            sign.setVisibility(View.GONE);
            sign.setShowsEmpty(true); // a dash, so an unmapped road does not look like a sign that stopped working
            sign.setOnTouchListener(this::touch);
            sign.setMinimized(prefs().getBoolean(Placement.KEY_MINIMIZED, false));
            getSystemService(WindowManager.class).addView(sign, layout());
            registerReceiver(layoutReceiver, new IntentFilter(ACTION_LAYOUT));
            getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(online);
            loadRoads();
            log.event("start");
        }
        startGps();
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        main.removeCallbacksAndMessages(null);
        getSystemService(LocationManager.class).removeUpdates(this);
        if (picker != null) picker.close();
        if (sign != null) {
            unregisterReceiver(layoutReceiver);
            getSystemService(ConnectivityManager.class).unregisterNetworkCallback(online);
            getSystemService(WindowManager.class).removeView(sign);
            sign = null;
        }
        super.onDestroy();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (instance == this) instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onInterrupt() {}

    /** Popups and system bars also send this event; only a real screen changes what is in front. */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() == null || event.getClassName() == null) return;
        String pkg = event.getPackageName().toString(), screen = event.getClassName().toString();
        try {
            getPackageManager().getActivityInfo(new ComponentName(pkg, screen), 0);
        } catch (PackageManager.NameNotFoundException notAScreen) {
            return;
        }
        carPlayInFront = pkg.startsWith(DIPLAY_PACKAGE) && screen.endsWith(CARPLAY_SCREEN);
        frontScreen = pkg;
        showOrHide();
    }

    // ---- speed and limit

    void startGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        LocationManager gps = getSystemService(LocationManager.class);
        gps.removeUpdates(this);
        try {
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000, 0, this, Looper.getMainLooper());
        } catch (IllegalArgumentException noGps) {
            Log.w(TAG, "No GPS provider", noGps);
        }
    }

    @Override
    public void onLocationChanged(Location fix) {
        long now = SystemClock.elapsedRealtime();
        lastFix = now;
        float kmh = fix.getSpeed() * 3.6f;
        speedNow = Math.round(kmh);
        if (kmh >= MOVING_KMH) {
            lastMoving = now;
            if (roads != null && fix.hasBearing()) {
                lastOnRoad = fix;
                settleLimit(roads.find(fix.getLatitude(), fix.getLongitude(), fix.getBearing(), kmh, shownLimit));
            }
            log.drive(fix, shownLimit);
        }
        trip.add(fix.getSpeed(), kmh >= MOVING_KMH, now);
        tellHome();
        if (sign == null || now < previewUntil) return;
        sign.setNight(Sun.isDown(fix.getLatitude(), fix.getLongitude(), fix.getTime()));
        sign.set(speedNow, shownLimit);
        showOrHide();
    }

    private void tellHome() {
        isOver = Alarm.isOver(isOver, speedNow, shownLimit, Placement.margin(prefs()));
        sendBroadcast(new Intent(ACTION_DRIVE).setPackage(HOME_PACKAGE).putExtra("limit", shownLimit)
                .putExtra("over", isOver).putExtra("metres", trip.metres()).putExtra("millis", trip.millis()));
    }

    /** The one place that decides whether the sign is on screen; the log keeps every change and its reason. */
    private void showOrHide() {
        long now = SystemClock.elapsedRealtime();
        if (sign == null || now < previewUntil) return;
        long lost = Placement.showsSpeed(prefs()) ? SPEED_LOST_MS : LIMIT_LOST_MS;
        String reason = hiddenBecause(now, lost);
        sign.setVisibility(reason == null && sign.hasContent() ? View.VISIBLE : View.GONE);
        if (reason != null && picker != null) picker.close();
        String as = reason == null ? "show" : "hide " + reason;
        if (!as.equals(shownAs)) log.event(as);
        shownAs = as;
        main.removeCallbacks(showOrHide);
        if (reason == null) main.postDelayed(showOrHide, Math.max(0, lastFix + lost - now) + 1);
    }

    /** Null while the sign belongs on screen. */
    private String hiddenBecause(long now, long lost) {
        boolean seesMaps = lastMaps != 0 && now - lastMaps < MAPS_KNOWN_MS;
        if (!carPlayInFront) return "other-screen " + frontScreen;
        if (seesMaps && !mapsOnScreen && prefs().getBoolean(Placement.KEY_ONLY_MAPS, true)) return "no-map";
        if (lastMoving == 0) return "not-moved-yet";
        if (!(seesMaps && mapsOnScreen) && now - lastMoving >= PARKED_MS) return "parked";
        return now - lastFix > lost ? "no-gps" : null;
    }

    /** One stray fix at a junction must not flip the sign. */
    private void settleLimit(int found) {
        candidateFixes = found == candidate ? candidateFixes + 1 : 1;
        candidate = found;
        if (candidateFixes >= FIXES_TO_SWITCH) shownLimit = found;
    }

    void loadRoads() {
        new Thread(() -> {
            try {
                RoadLimits loaded = RoadFile.load(this);
                MyLimits.putOver(loaded, prefs());
                roads = loaded;
                roadsFailed = false;
            } catch (IOException | RuntimeException error) {
                roadsFailed = true;
                Log.e(TAG, "Could not load the speed limits", error);
            }
        }, "roads").start();
    }

    // ---- where the sign is

    private final BroadcastReceiver layoutReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // DiPlay only speaks while its CarPlay screen is open, so this also puts right a missed screen change.
            carPlayInFront = intent.getBooleanExtra("front", true);
            frontScreen = carPlayInFront ? "" : "diplay-closed";
            if (intent.hasExtra("maps")) {
                mapsOnScreen = intent.getBooleanExtra("maps", true);
                lastMaps = SystemClock.elapsedRealtime();
            }
            if (intent.hasExtra("split")) {
                lastLayout = SystemClock.elapsedRealtime();
                boolean now = intent.getBooleanExtra("split", false);
                if (now != split) {
                    split = now;
                    refresh();
                    log.event(split ? "split" : "full");
                }
            }
            String seen = intent.getStringExtra("seen");
            if (seen != null) log.event("seen " + seen);
            showOrHide();
        }
    };

    private Placement placement() {
        Point screen = new Point();
        getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(screen);
        boolean follow = prefs().getBoolean(Placement.KEY_FOLLOW_SPLIT, true);
        return new Placement(prefs(), split && follow, screen.x, screen.y);
    }

    private WindowManager.LayoutParams layout() {
        Rect window = placement().window();
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(window.width(), window.height(),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = window.left;
        params.y = window.top;
        params.alpha = prefs().getInt(Placement.KEY_OPACITY, Placement.DEFAULT_OPACITY) / 100f;
        sign.setLook(prefs());
        return params;
    }

    /** Draws the sign with the current settings right away. */
    void refresh() {
        if (sign == null) return;
        apply(layout());
        if (SystemClock.elapsedRealtime() >= previewUntil) sign.setMinimized(prefs().getBoolean(Placement.KEY_MINIMIZED, false));
        showOrHide();
    }

    private void apply(WindowManager.LayoutParams params) {
        getSystemService(WindowManager.class).updateViewLayout(sign, params);
    }

    /** Shows a sample sign on the real screen, which a finger can drag, for a short while. */
    void preview() {
        if (sign == null) return;
        refresh();
        sign.setMinimized(false);
        sign.set(92, 80);
        sign.setVisibility(View.VISIBLE);
        keepPreview();
    }

    private void keepPreview() {
        previewUntil = SystemClock.elapsedRealtime() + PREVIEW_MS;
        main.removeCallbacks(endPreview);
        main.postDelayed(endPreview, PREVIEW_MS);
    }

    private void endPreview() {
        previewUntil = 0;
        if (sign == null) return;
        sign.setMinimized(prefs().getBoolean(Placement.KEY_MINIMIZED, false));
        sign.set(speedNow, shownLimit);
        showOrHide();
    }

    /** A tap hides or brings back the sign, a long press corrects the limit; a preview is dragged instead. */
    private boolean touch(View view, MotionEvent event) {
        if (SystemClock.elapsedRealtime() < previewUntil) return drag(view, event);
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            grabX = event.getRawX();
            grabY = event.getRawY();
        } else if (event.getAction() == MotionEvent.ACTION_UP && Math.hypot(event.getRawX() - grabX,
                event.getRawY() - grabY) < view.getWidth() / 2f) {
            boolean minimized = prefs().getBoolean(Placement.KEY_MINIMIZED, false);
            if (!minimized && event.getEventTime() - event.getDownTime() >= LONG_PRESS_MS) {
                askLimit();
            } else {
                log.tap(shownLimit);
                prefs().edit().putBoolean(Placement.KEY_MINIMIZED, !minimized).apply();
                sign.setMinimized(!minimized);
            }
            showOrHide();
        }
        return true;
    }

    /** Asks for the real limit of the street the car was on at the press, however long the answer takes. */
    private void askLimit() {
        if (picker != null) picker.close();
        RoadLimits map = roads;
        Location at = lastOnRoad;
        RoadLimits.Fix here = map == null || at == null ? null : map.fix(at.getLatitude(), at.getLongitude(),
                at.getBearing(), at.getSpeed() * 3.6f, shownLimit, shownLimit);
        if (here == null) say(R.string.fix_no_road);
        else picker = new LimitPicker(Language.wrap(this), getSystemService(WindowManager.class), shownLimit, limit -> correct(here, limit));
    }

    private void correct(RoadLimits.Fix here, int limit) {
        RoadLimits.Fix mine = new RoadLimits.Fix(here.lat, here.lon, here.heading, here.was, limit);
        if (!roads.correct(mine)) { // a new map arrived while the question was open
            say(R.string.fix_no_road);
            return;
        }
        MyLimits.add(prefs(), mine);
        log.event("fix " + mine.was + " " + limit);
        shownLimit = candidate = limit;
        sign.set(speedNow, shownLimit);
        Toast.makeText(this, Language.wrap(this).getString(R.string.fix_saved, String.valueOf(limit)), Toast.LENGTH_SHORT).show();
    }

    private void say(int message) {
        Toast.makeText(this, Language.wrap(this).getString(message), Toast.LENGTH_LONG).show();
    }

    private boolean drag(View view, MotionEvent event) {
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) view.getLayoutParams();
        Placement placement = placement();
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            grabX = event.getRawX() - params.x;
            grabY = event.getRawY() - params.y;
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            Point spot = placement.keepOnScreen(Math.round(event.getRawX() - grabX), Math.round(event.getRawY() - grabY));
            params.x = spot.x;
            params.y = spot.y;
            apply(params);
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            placement.save(params.x, params.y);
        }
        keepPreview();
        return true;
    }

    // ---- updates

    /** The screen is often offline in the car, so updates run whenever it does get internet. */
    private final ConnectivityManager.NetworkCallback online = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onCapabilitiesChanged(Network network, NetworkCapabilities can) {
            long now = SystemClock.elapsedRealtime();
            if (!can.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    || now - lastUpdateTry < RETRY_UPDATE_MS) return;
            Updater updater = new Updater(SpeedService.this);
            if (!updater.roadsDue() && !updater.appDue()) return;
            lastUpdateTry = now;
            new Thread(() -> update(updater), "update").start();
        }
    };

    private void update(Updater updater) {
        try {
            if (updater.roadsDue() && updater.updateRoads()) loadRoads();
            if (!updater.appDue()) return;
            Updater.AppUpdate app = updater.findApp();
            if (app != null) getSystemService(NotificationManager.class).notify(2, updateNotification(app));
        } catch (IOException | RuntimeException failed) {
            Log.w(TAG, "Update check failed; will try again later", failed);
        }
    }

    // ---- for the settings screen

    /** Seconds since the last position, or -1 before the first one. */
    long fixAge() {
        return lastFix == 0 ? -1 : (SystemClock.elapsedRealtime() - lastFix) / 1000;
    }

    int currentSpeed() {
        return speedNow;
    }

    int currentLimit() {
        return shownLimit;
    }

    boolean roadsReady() {
        return roads != null;
    }

    boolean roadsFailed() {
        return roads == null && roadsFailed;
    }

    /** Null until the patched DiPlay has reported a layout in the last minute. */
    Boolean splitNow() {
        return lastLayout != 0 && SystemClock.elapsedRealtime() - lastLayout < LAYOUT_KNOWN_MS ? split : null;
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    /** Also after a change of language. */
    void showNotification() {
        startForeground(1, serviceNotification());
    }

    private Notification serviceNotification() {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL_SERVICE, getString(R.string.app_name), NotificationManager.IMPORTANCE_MIN));
        return new Notification.Builder(this, CHANNEL_SERVICE)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(Language.wrap(this).getString(R.string.service_on))
                .setContentIntent(openApp(Intent.ACTION_MAIN))
                .setOngoing(true)
                .build();
    }

    private Notification updateNotification(Updater.AppUpdate app) {
        Context words = Language.wrap(this);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL_UPDATES, words.getString(R.string.new_versions), NotificationManager.IMPORTANCE_DEFAULT));
        return new Notification.Builder(this, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(words.getString(R.string.version_ready, app.name))
                .setContentText(words.getString(R.string.tap_to_install))
                .setContentIntent(openApp(MainActivity.ACTION_SHOW_UPDATE))
                .setAutoCancel(true)
                .build();
    }

    private PendingIntent openApp(String action) {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).setAction(action), 0);
    }

    // Called by Android 10 and older; abstract there.
    @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    @Override public void onProviderEnabled(String provider) {}
    @Override public void onProviderDisabled(String provider) {}
}
