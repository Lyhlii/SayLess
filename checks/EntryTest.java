package app.homebound;
import android.app.Activity;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.*;
import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import java.util.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,packageName="app.homebound")
@LooperMode(LooperMode.Mode.PAUSED)
public class EntryTest {
    private static final String DESK = "sayless://pocketdesk/open";
    private ActivityController<MainActivity> controller;
    private MainActivity main;
    private WebView web;
    private WebViewClient nav;
    private WebChromeClient chooser;
    @Before public void init() throws Exception {
        controller=Robolectric.buildActivity(MainActivity.class).setup();
        main=controller.get();
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("web");
        field.setAccessible(true);
        web=(WebView)field.get(main);
        nav=shadowOf(web).getWebViewClient();
        chooser=shadowOf(web).getWebChromeClient();
        assertNotNull(nav);
        assertEquals("file:///android_asset/index.html",web.getUrl());
    }
    @After public void cleanup(){if(controller!=null)controller.pause().stop().destroy();}
    static WebResourceRequest request(String url,boolean top,boolean gesture,boolean redirect){
        return new WebResourceRequest(){
            public Uri getUrl(){return Uri.parse(url);}
            public boolean isForMainFrame(){return top;}
            public boolean hasGesture(){return gesture;}
            public boolean isRedirect(){return redirect;}
            public String getMethod(){return "GET";}
            public Map<String,String> getRequestHeaders(){return Collections.emptyMap();}
        };
    }
    private void enter(){
        assertTrue(nav.shouldOverrideUrlLoading(web,request(DESK,true,true,false)));
    }
    @Test public void opensOnlyOnceAndKeepsExistingPage() {
        assertNull(shadowOf(main).getLastRequestedPermission());
        enter();enter();
        Intent open=shadowOf(main).getNextStartedActivity();
        assertNotNull(open);
        assertEquals("com.yu.pocket.PocketDeskActivity",open.getComponent().getClassName());
        assertNull(open.getData());assertNull(open.getExtras());
        assertNull(shadowOf(main).getNextStartedActivity());
        controller.pause().stop();
        enter();
        assertNull(shadowOf(main).getNextStartedActivity());
        controller.restart().start().resume().visible();
        assertEquals("file:///android_asset/index.html",web.getUrl());
        enter();
        assertNotNull(shadowOf(main).getNextStartedActivity());
    }
    @Test public void embeddedOrAutomaticNavigationCannotLaunch() {
        for(WebResourceRequest r:new WebResourceRequest[]{
            request(DESK,false,true,false),request(DESK,true,false,false),request(DESK,true,true,true),
            request(DESK+"?pair=ignored",true,true,false),request("pocketdesk://pair",true,true,false)
        })assertTrue(nav.shouldOverrideUrlLoading(web,r));
        assertNull(shadowOf(main).getNextStartedActivity());
        web.loadUrl("file:///android_asset/other.html");
        enter();
        assertNull(shadowOf(main).getNextStartedActivity());
    }
    private WebChromeClient.FileChooserParams selection(boolean capture) {
        return new WebChromeClient.FileChooserParams(){
            public int getMode(){return MODE_OPEN;}
            public String[] getAcceptTypes(){return new String[]{"image/*"};}
            public boolean isCaptureEnabled(){return capture;}
            public CharSequence getTitle(){return null;}
            public String getFilenameHint(){return null;}
            public Intent createIntent(){return new Intent();}
        };
    }
    @Test public void cameraDeniedThenAlbumStillWorks(){
        shadowOf(main.getApplication()).denyPermissions(Manifest.permission.CAMERA);
        List<Uri[]> calls=new ArrayList<>();
        assertTrue(chooser.onShowFileChooser(web,calls::add,selection(true)));
        ShadowActivity.PermissionsRequest p=shadowOf(main).getLastRequestedPermission();
        assertArrayEquals(new String[]{Manifest.permission.CAMERA},p.requestedPermissions);
        assertEquals(0,calls.size());
        main.onRequestPermissionsResult(p.requestCode,p.requestedPermissions,new int[]{PackageManager.PERMISSION_DENIED});
        assertEquals(1,calls.size());assertNull(calls.get(0));
        assertTrue(chooser.onShowFileChooser(web,calls::add,selection(false)));
        ShadowActivity.IntentForResult i=shadowOf(main).getNextStartedActivityForResult();
        assertEquals(Intent.ACTION_GET_CONTENT,i.intent.getAction());
        main.onActivityResult(i.requestCode,Activity.RESULT_CANCELED,null);
        assertEquals(2,calls.size());
    }
    @Test public void grantingCameraContinuesPendingPhoto(){
        shadowOf(main.getApplication()).denyPermissions(Manifest.permission.CAMERA);
        List<Uri[]> calls=new ArrayList<>();
        assertTrue(chooser.onShowFileChooser(web,calls::add,selection(true)));
        ShadowActivity.PermissionsRequest p=shadowOf(main).getLastRequestedPermission();
        shadowOf(main.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        main.onRequestPermissionsResult(p.requestCode,p.requestedPermissions,new int[]{PackageManager.PERMISSION_GRANTED});
        ShadowActivity.IntentForResult i=shadowOf(main).getNextStartedActivityForResult();
        assertNotNull(i);assertEquals(MediaStore.ACTION_IMAGE_CAPTURE,i.intent.getAction());
        assertEquals(0,calls.size());
        main.onActivityResult(i.requestCode,Activity.RESULT_OK,null);
        assertEquals(1,calls.size());assertNotNull(calls.get(0));assertEquals(1,calls.get(0).length);
    }
}


