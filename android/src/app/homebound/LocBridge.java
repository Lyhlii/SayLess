package app.homebound;

import android.app.Activity;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import java.util.List;
import java.util.Locale;
import org.json.JSONException;
import org.json.JSONObject;

/** Restored from the original SayLess 0.4.0 Android build. */
public class LocBridge {
    static final int REQ = 3007;
    private final Activity act;
    private LocationListener listener;
    private LocationManager lm;
    private final WebView web;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean finished = false;
    private boolean asking = false;

    public LocBridge(Activity activity, WebView webView) {
        this.act = activity;
        this.web = webView;
    }

    @JavascriptInterface
    public String ask() {
        if (this.asking) {
            return "WAIT";
        }
        if (!hasPermission()) {
            this.asking = true;
            this.ui.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        LocBridge.this.act.requestPermissions(new String[]{"android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"}, 3007);
                    } catch (Exception unused) {
                        LocBridge.this.asking = false;
                        LocBridge.this.reply(false, null, null, null, "denied");
                    }
                }
            });
            return "ASK";
        }
        this.ui.post(new Runnable() {
            @Override
            public void run() {
                LocBridge.this.locate();
            }
        });
        return "OK";
    }

    public void onPermissionResult(int i, String[] strArr, int[] iArr) {
        if (i != REQ) return;
        this.asking = false;
        boolean granted = false;
        if (iArr != null) {
            for (int result : iArr) {
                if (result == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    granted = true;
                    break;
                }
            }
        }
        if (granted) {
            locate();
        } else {
            reply(false, null, null, null, "denied");
        }
    }

    private boolean hasPermission() {
        return this.act.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == 0 || this.act.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == 0;
    }

    public void locate() {
        if (this.lm == null) {
            this.lm = (LocationManager) this.act.getSystemService("location");
        }
        if (this.lm == null) {
            reply(false, null, null, null, "no_provider");
            return;
        }
        boolean z = false;
        this.finished = false;
        boolean z2 = true;
        Location location = null;
        try {
            String[] strArr = {"gps", "network", "passive"};
            for (int i = 0; i < 3; i++) {
                Location lastKnownLocation = this.lm.getLastKnownLocation(strArr[i]);
                if (lastKnownLocation != null && (location == null || lastKnownLocation.getTime() > location.getTime())) {
                    location = lastKnownLocation;
                }
            }
        } catch (Exception unused) {
        }
        if (location != null && System.currentTimeMillis() - location.getTime() < 600000) {
            done(location);
            return;
        }
        LocationListener locationListener = new LocationListener() {
            @Override
            public void onProviderDisabled(String str) {
            }

            @Override
            public void onProviderEnabled(String str) {
            }

            @Override
            public void onStatusChanged(String str, int i2, Bundle bundle) {
            }

            @Override
            public void onLocationChanged(Location location2) {
                LocBridge.this.done(location2);
            }
        };
        this.listener = locationListener;
        try {
            this.lm.requestSingleUpdate("network", locationListener, Looper.getMainLooper());
            z = true;
        } catch (Exception unused2) {
        }
        try {
            this.lm.requestSingleUpdate("gps", this.listener, Looper.getMainLooper());
        } catch (Exception unused3) {
            z2 = z;
        }
        if (z2) {
            this.ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (LocBridge.this.finished) {
                        return;
                    }
                    Location locationLastKnown = LocBridge.this.lastKnown();
                    if (locationLastKnown != null) {
                        LocBridge.this.done(locationLastKnown);
                        return;
                    }
                    LocBridge.this.finished = true;
                    LocBridge.this.stopUpdates();
                    LocBridge.this.reply(false, null, null, null, "timeout");
                }
            }, 15000L);
        } else if (location != null) {
            done(location);
        } else {
            reply(false, null, null, null, "no_provider");
        }
    }

    public Location lastKnown() {
        try {
            Location lastKnownLocation = this.lm.getLastKnownLocation("network");
            Location lastKnownLocation2 = this.lm.getLastKnownLocation("gps");
            return lastKnownLocation == null ? lastKnownLocation2 : lastKnownLocation2 == null ? lastKnownLocation : lastKnownLocation.getTime() > lastKnownLocation2.getTime() ? lastKnownLocation : lastKnownLocation2;
        } catch (Exception unused) {
            return null;
        }
    }

    public void stopUpdates() {
        LocationListener locationListener;
        try {
            LocationManager locationManager = this.lm;
            if (locationManager != null && (locationListener = this.listener) != null) {
                locationManager.removeUpdates(locationListener);
            }
        } catch (Exception unused) {
        }
        this.listener = null;
    }

    public void done(Location location) {
        if (this.finished || location == null) {
            return;
        }
        this.finished = true;
        stopUpdates();
        final double latitude = location.getLatitude();
        final double longitude = location.getLongitude();
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<Address> fromLocation;
                String strNz = "";
                try {
                    if (Geocoder.isPresent() && (fromLocation = new Geocoder(LocBridge.this.act, Locale.CHINA).getFromLocation(latitude, longitude, 1)) != null && !fromLocation.isEmpty()) {
                        Address address = fromLocation.get(0);
                        strNz = LocBridge.nz(address.getLocality());
                        if (strNz.isEmpty()) {
                            strNz = LocBridge.nz(address.getSubAdminArea());
                        }
                        if (strNz.isEmpty()) {
                            strNz = LocBridge.nz(address.getAdminArea());
                        }
                        if (strNz.isEmpty()) {
                            strNz = LocBridge.nz(address.getFeatureName());
                        }
                    }
                } catch (Exception unused) {
                }
                LocBridge.this.reply(true, strNz, Double.valueOf(latitude), Double.valueOf(longitude), null);
            }
        }).start();
    }

    public static String nz(String str) {
        return str == null ? "" : str.trim();
    }

    public void reply(boolean z, String str, Double d, Double d2, String str2) {
        JSONObject jSONObject = new JSONObject();
        try {
            jSONObject.put("ok", z);
            if (str != null) {
                jSONObject.put("city", str);
            }
            if (d != null) {
                jSONObject.put("lat", d);
                jSONObject.put("lon", d2);
            }
            if (str2 != null) {
                jSONObject.put("err", str2);
            }
        } catch (Exception unused) {
        }
        final String str3 = "window.__locCb&&window.__locCb(" + jSONObject.toString() + ")";
        this.web.post(new Runnable() {
            @Override
            public void run() {
                try {
                    LocBridge.this.web.evaluateJavascript(str3, null);
                } catch (Exception unused2) {
                }
            }
        });
    }
}
