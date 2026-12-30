package app.homebound;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.webkit.JavascriptInterface;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Regression checks added for source recovery. No location, projection or network is started. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, manifest=Config.NONE, packageName="app.homebound")
public class RecoveryTest {
    private Activity activity() {
        return Robolectric.buildActivity(Activity.class).setup().get();
    }

    @Test public void decimalNumbersStayTogetherInTranslations() throws Exception {
        Method split = OverlayService.class.getDeclaredMethod("splitSentences", String.class);
        split.setAccessible(true);
        assertEquals(Arrays.asList("海边有风。", "It is 18.5 C.", "带上外套！"),
            split.invoke(null, "海边有风。It is 18.5 C.\n带上外套！"));
        assertEquals("https://example.invalid/v1", OverlayService.cut(" https://example.invalid/v1/// "));
    }

    @Test public void locationCallbackHandlesPartialGrantAndDenial() {
        class Probe extends LocBridge {
            boolean called, denied;
            Probe(Activity owner) { super(owner, null); }
            @Override public void locate() { called = true; }
            @Override public void reply(boolean ok, String city, Double lat, Double lon, String err) {
                denied = !ok && "denied".equals(err);
            }
        }
        Probe probe = new Probe(activity());
        probe.onPermissionResult(1234, null, new int[] {0});
        assertFalse(probe.called);
        probe.onPermissionResult(LocBridge.REQ, null, new int[] {PackageManager.PERMISSION_DENIED});
        assertTrue(probe.denied);
        probe.onPermissionResult(LocBridge.REQ, null,
            new int[] {PackageManager.PERMISSION_DENIED, PackageManager.PERMISSION_GRANTED});
        assertTrue(probe.called);
    }

    @Test public void exportsRequirePlainFileNames() throws Exception {
        FileBridge files = new FileBridge(activity());
        assertTrue(files.saveFile("T0s=", "../ignore.txt", "text/plain").startsWith("ERR:"));
        assertTrue(files.saveFile("T0s=", "a\\b.txt", "text/plain").startsWith("ERR:"));
        assertTrue(files.saveFile(null, "file.txt", "text/plain").startsWith("ERR:"));
        assertFalse(files.hasApp(""));
    }

    @Test public void pushTextRequiresARecognizedSourceAndQuote() throws Exception {
        PushService push = new PushService();
        Method grounded = PushService.class.getDeclaredMethod("grounded", String.class,
            String.class, JSONObject.class, String.class, String.class);
        grounded.setAccessible(true);
        assertEquals(true, grounded.invoke(push, "talk", "周末去海边", null,"周末，去海边。",""));
        assertEquals(false, grounded.invoke(push, "talk", "海边", null,"周末，去海边。",""));
        assertEquals(false, grounded.invoke(push, "unknown", "周末去海边", null,"周末，去海边。",""));
        assertEquals(true, grounded.invoke(push, "todo", "准备防晒", null,"","准备防晒和水"));
    }

    @Test public void storesDoNotSharePairingRecords() throws Exception {
        Activity owner = activity();
        StoreBridge bridge = new StoreBridge(owner);
        SharedPreferences link = owner.getSharedPreferences("private-link", Context.MODE_PRIVATE);
        link.edit().putString("local-test", "device-only").commit();
        assertEquals("", bridge.get("local-test"));
        assertEquals("OK",bridge.set("local-test", "chat"));
        assertEquals("chat", bridge.get("local-test"));
        assertEquals("OK",bridge.del("local-test"));
        assertEquals("device-only", link.getString("local-test", ""));
        assertNull(OverlayService.class.getDeclaredMethod("splitSentences",String.class)
            .getAnnotation(JavascriptInterface.class));
    }
}
