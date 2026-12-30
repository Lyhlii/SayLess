package com.yu.pocket;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,packageName="app.homebound")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PocketDeskTest {
    private ActivityController<PocketDeskActivity> owner;
    private PocketDeskActivity a;
    private static TextView find(View v,String first){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof TextView && ((TextView)v).getText().toString().startsWith(first))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView t=find(group.getChildAt(i),first);
                if(t!=null)return t;
            }
        }
        return null;
    }
    private TextView label(String first){return find(a.getWindow().getDecorView(),first);}
    private static void tick(){shadowOf(Looper.getMainLooper()).idle();}
    private void tap(String first){
        TextView t=label(first);
        assertNotNull(first,t);assertTrue(t.performClick());tick();
    }
    private void expect(String first)throws Exception{
        for(int i=0;i<220;i++){
            tick();
            if(label(first)!=null)return;
            for(String error:new String[]{"无法验证","请连接电脑","连接已中断","本次连接已结束","配对服务不匹配","请扫描电脑端","电脑未同意"})
                if(label(error)!=null)fail("Unexpected UI while awaiting "+first+" / "+error);
            Thread.sleep(25);
        }
        fail("No UI for "+first);
    }
    @Before public void init(){
        owner=Robolectric.buildActivity(PocketDeskActivity.class).setup();
        a=owner.get();
        assertNotEquals(0,a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE);
        assertNull(shadowOf(a).getLastRequestedPermission());
    }
    @After public void close(){
        if(owner!=null)owner.pause().stop().destroy();
    }
    @Test public void compactLayoutAndLandingPreview() throws Exception {
        View panel=a.findViewById(android.R.id.content);
        float dp=a.getResources().getDisplayMetrics().density;
        for(int[] wh:new int[][]{{320,560},{740,320},{390,800}}){
            int w=Math.round(wh[0]*dp),h=Math.round(wh[1]*dp);
            panel.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                          View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
            panel.layout(0,0,w,h);
            TextView scan=label("扫描电脑配对码");
            assertNotNull(scan);
            assertTrue(scan.getHeight()>=Math.round(48*dp));
            assertTrue(scan.getWidth()<=w);
            assertEquals(1,scan.getLineCount());
            assertEquals(1,label("‹").getLineCount());
            String dir=System.getProperty("test.previews");
            if(dir!=null){
                Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                panel.draw(new Canvas(image));
                try(FileOutputStream file=new FileOutputStream(new File(dir,"landing-"+wh[0]+".png"))){
                    assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,file));
                }finally{image.recycle();}
            }
        }
    }
    @Test public void cancelRetryBackAndBadCode(){
        tap("扫描电脑配对码");tap("扫描电脑配对码");
        ShadowActivity.IntentForResult scan=shadowOf(a).getNextStartedActivityForResult();
        assertNotNull(scan);assertEquals(18,scan.requestCode);
        assertEquals(ScanActivity.class.getName(),scan.intent.getComponent().getClassName());
        assertNull(shadowOf(a).getNextStartedActivityForResult());
        a.onActivityResult(18,Activity.RESULT_CANCELED,null);
        tap("扫描电脑配对码");
        assertNotNull(shadowOf(a).getNextStartedActivityForResult());
        a.onActivityResult(18,Activity.RESULT_OK,new Intent().putExtra("pair","https://example.invalid/app.apk"));
        assertNotNull(label("请扫描电脑端"));
        assertNull(label("正在连接电脑"));
        tap("‹");
        assertTrue(a.isFinishing());
    }
    @Test public void denyQrPermissionCanReturn(){
        shadowOf(a.getApplication()).denyPermissions(Manifest.permission.CAMERA);
        ActivityController<ScanActivity> scanner=Robolectric.buildActivity(ScanActivity.class).setup();
        try{
            ScanActivity s=scanner.get();
            assertNotEquals(0,s.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE);
            ShadowActivity.PermissionsRequest p=shadowOf(s).getLastRequestedPermission();
            assertArrayEquals(new String[]{Manifest.permission.CAMERA},p.requestedPermissions);
            s.onRequestPermissionsResult(p.requestCode,p.requestedPermissions,new int[]{PackageManager.PERMISSION_DENIED});
            View panel=s.getWindow().getDecorView();
            assertNotNull(find(panel,"请在系统设置里"));
            assertTrue(find(panel,"返回").performClick());
            assertTrue(s.isFinishing());
            assertEquals(Activity.RESULT_CANCELED,shadowOf(s).getResultCode());
        }finally{scanner.pause().stop().destroy();}
    }
    // Same decoder and pair parser as the real camera. Never log the payload.
    private String qr(String code,int stride)throws Exception{
        final int w=640,h=384,row=w*stride+32;
        BitMatrix m=new QRCodeWriter().encode(code,BarcodeFormat.QR_CODE,h,h);
        ByteBuffer b=ByteBuffer.allocate(row*h+11);b.position(11);
        for(int y=0;y<h;y++)for(int x=0;x<h;x++)
            b.put(11+y*row+((w-h)/2+x)*stride,(byte)(m.get(x,y)?0:255));
        String read=new LocalPairDecoder().decode(b,w,h,row,stride);
        assertTrue(code.equals(read));
        return read;
    }
    @Test public void codeFormatsAndInvalidInputs()throws Exception{
        String raw="pocketdesk://pair?v=1&h=192.168.3.8:12345&k="+Pair.encode(new byte[32]);
        assertFalse(new Pair(qr(raw,1),null).outside);
        assertTrue(new Pair(qr(raw.replace("192.168.3.8:12345","demo-lab.trycloudflare.com"),2),null).outside);
        assertFalse(LocalPairDecoder.accepts(qr("https://example.invalid/test.apk",1)));
        assertFalse(LocalPairDecoder.accepts(raw+"\n"));
        assertThrows(IllegalArgumentException.class,()->new Pair(raw+"&extra=1",null));
        assertThrows(IllegalArgumentException.class,()->new Pair(raw.replace("192.168.3.8:12345","example.invalid"),null));
    }

    // Only the PocketDesk synthetic fixture binds to this socket. No real desktop or inputs.
    private final class LocalHost implements AutoCloseable {
        final Process proc;
        final BufferedReader fromHost;
        final PrintWriter toHost;
        LocalHost(String... options)throws Exception{
            String dotnet=System.getProperty("test.dotnet"), dll=System.getProperty("test.loopback");
            Assume.assumeTrue("requires the loopback fixture",dotnet!=null&&dll!=null);
            assertEquals("SyntheticBridge.dll",new File(dll).getName());
            List<String> call=new ArrayList<>(Arrays.asList(dotnet,dll));
            call.addAll(Arrays.asList(options));
            ProcessBuilder pb=new ProcessBuilder(call).redirectError(ProcessBuilder.Redirect.DISCARD);
            pb.environment().put("DOTNET_ROOT",new File(dotnet).getParent());
            proc=pb.start();
            fromHost=new BufferedReader(new InputStreamReader(proc.getInputStream(),StandardCharsets.UTF_8));
            toHost=new PrintWriter(proc.getOutputStream(),true);
        }
        void connect()throws Exception{
            String raw=fromHost.readLine();
            assertTrue(raw!=null&&raw.startsWith("pocketdesk://pair?v=1&h=127.0.0.1:"));
            String decoded=qr(raw,2);assertTrue(LocalPairDecoder.accepts(decoded));
            tap("扫描电脑配对码");
            assertNotNull(shadowOf(a).getNextStartedActivityForResult());
            a.onActivityResult(18,Activity.RESULT_OK,new Intent().putExtra("pair",decoded));
        }
        JSONObject stats()throws Exception{
            toHost.println("stats");return new JSONObject(fromHost.readLine());
        }
        void check(String field,Object want)throws Exception{
            for(int i=0;i<140;i++){
                tick();
                if(want.equals(stats().get(field)))return;
                Thread.sleep(20);
            }
            fail("Unexpected loopback stat: "+field);
        }
        public void close()throws Exception{
            toHost.println("stop");
            if(!proc.waitFor(5,TimeUnit.SECONDS))proc.destroyForcibly();
            fromHost.close();toHost.close();
        }
    }
    @Test public void controlRevocationAndStop()throws Exception{
        try(LocalHost pc=new LocalHost()){
            pc.connect();
            expect("可控制 ·");
            pc.check("approvals",1);
            pc.check("online",true);
            tap("均衡");tap("高清");tap("省流");
            tap("直触");assertNotNull(label("触控板"));tap("触控板");
            View panel=a.findViewById(android.R.id.content);
            int spec=View.MeasureSpec.EXACTLY;
            panel.measure(View.MeasureSpec.makeMeasureSpec(720,spec),View.MeasureSpec.makeMeasureSpec(1280,spec));
            panel.layout(0,0,720,1280);
            tap("右键");pc.check("mouse",1);
            tap("回车");pc.check("key",1);
            tap("打字");
            AlertDialog dlg=(AlertDialog)ShadowDialog.getLatestDialog();
            assertTrue(dlg.isShowing());
            assertNotEquals(0,dlg.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE);
            EditText input=(EditText)findEdit(dlg.getWindow().getDecorView());
            assertNotNull(input);
            input.setText("test 归航");
            dlg.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            pc.check("text",1);
            tick();assertFalse(dlg.isShowing());
            pc.toHost.println("off");expect("仅观看");
            tap("回车");tap("右键");tap("打字");
            pc.toHost.println("pause");expect("共享已暂停");
            assertEquals(1,pc.stats().getInt("key"));
            assertEquals(1,pc.stats().getInt("mouse"));
            assertEquals(1,pc.stats().getInt("text"));
            pc.toHost.println("resume");expect("仅观看 ·");
            pc.toHost.println("on");expect("可控制 ·");
            owner.pause().stop();
            assertNotNull(label("离开应用后已断开"));
            assertEquals(0,a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            pc.check("online",false);
            owner.destroy();owner=null;
        }
    }
    private static View findEdit(View v){
        if(v instanceof EditText)return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View t=findEdit(g.getChildAt(i));
                if(t!=null)return t;
            }
        }
        return null;
    }
    @Test public void onlyViewingAndDisconnect()throws Exception{
        try(LocalHost pc=new LocalHost("--view-only")){
            pc.connect();expect("仅观看 ·");
            tap("回车");tap("右键");tap("打字");
            tap("断开");expect("本次连接已断开");
            pc.check("online",false);
            JSONObject s=pc.stats();assertTrue(s.getInt("captures")>0);
            for(String k:new String[]{"key","mouse","text"})assertEquals(0,s.getInt(k));
            assertNull(label("断开"));
        }
    }
    @Test public void rejectShowsNoDesktop()throws Exception{
        try(LocalHost pc=new LocalHost("--deny")){
            pc.connect();expect("电脑未同意配对");
            assertNull(label("打字"));
            assertEquals(0,pc.stats().getInt("captures"));
            assertNotNull(label("扫描电脑配对码"));
        }
    }
}


