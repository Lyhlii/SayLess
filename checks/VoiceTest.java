package app.homebound;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Looper;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,packageName="app.homebound")
@LooperMode(LooperMode.Mode.PAUSED)
public class VoiceTest {
    @Test public void inputMeterDistinguishesSilenceAndSignedPcm() {
        assertEquals(0, RecBridge.pcmLevel(new byte[64],64));
        assertEquals(0, RecBridge.pcmLevel(new byte[]{1,0,1,0},4));
        int low=RecBridge.pcmLevel(new byte[]{0,2,0,-2},4);
        int high=RecBridge.pcmLevel(new byte[]{0,32,0,-32},4);
        assertTrue(low>0 && low<high && high<=100);
        assertEquals(100,RecBridge.pcmLevel(new byte[]{0,-128,-1,127},4));
        assertEquals(low,RecBridge.pcmLevel(new byte[]{0,2,0,-2,-1,127},5));
        assertEquals(0,RecBridge.pcmLevel(new byte[]{-1},1));
    }
    private static class Model implements LocalReader.Engine {
        final List<File> files = new CopyOnWriteArrayList<>();
        final List<String> phrases = new CopyOnWriteArrayList<>();
        final CountDownLatch gate = new CountDownLatch(1);
        volatile boolean hold, crash, released;
        volatile int loads;
        public void load() { loads++; }
        public File render(String text,float rate,SpeechTone tone) throws Exception {
            phrases.add(text);
            if (hold) assertTrue(gate.await(4, TimeUnit.SECONDS));
            if (crash) throw new IOException("test");
            File tmp=File.createTempFile("voice-",".wav");
            files.add(tmp);
            return tmp;
        }
        public void release(){ released=true; }
    }
    private static class Sink implements LocalReader.Output {
        LocalReader.Callback active;
        int plays, pauses, stops;
        boolean live, auto=true;
        public void open(File clip,LocalReader.Callback cb) {
            assertTrue(clip.isFile());
            assertFalse(live);
            active=cb;
            if(auto) cb.prepared();
        }
        public void play(){ plays++; live=true; }
        public void pause(){ pauses++; live=false; }
        public int position(){ return 125; }
        public int duration(){ return 500; }
        public void close(){ stops++; live=false; active=null; }
    }
    private Model model;
    private Sink sink;
    private LocalReader read;
    private void idle(){ shadowOf(Looper.getMainLooper()).idle(); }
    private void until(BooleanSupplier ok) throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        for(;;){
            idle();
            if(ok.getAsBoolean())return;
            if(System.nanoTime()>end)fail("timed out: "+read.status());
            Thread.sleep(8);
        }
    }
    private JSONObject status(){
        try { return new JSONObject(read.status()); }
        catch(Exception e){ throw new AssertionError(e); }
    }
    private String phase(){ return status().optString("phase"); }
    private void start(String text){
        assertEquals("OK",read.start(text,1f,SpeechTone.NORMAL));
    }
    @Before public void init() {
        model=new Model();sink=new Sink();read=new LocalReader(model,sink,new ReaderFocus(RuntimeEnvironment.getApplication()));
    }
    @After public void cleanup() throws Exception {
        model.gate.countDown();
        read.shutdown();
        until(()->model.released);
        for(File f:model.files)assertFalse("clip leaked",f.exists());
    }
    private static org.robolectric.shadows.ShadowAudioManager audioShadow(){
        return shadowOf((AudioManager)RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE));
    }
    @Test public void focusLostStopsOnlyTheActiveRead() throws Exception {
        start("先来一段。");
        until(()->sink.live);
        android.media.AudioFocusRequest first=audioShadow().getLastAudioFocusRequest().audioFocusRequest;
        assertNotNull(first);
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,first.getFocusGain());
        read.pause(true); idle();
        assertSame(first,audioShadow().getLastAbandonedAudioFocusRequest());
        read.pause(false);idle();
        android.media.AudioFocusRequest second=audioShadow().getLastAudioFocusRequest().audioFocusRequest;
        assertNotSame(first,second);
        first.getOnAudioFocusChangeListener().onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS);
        idle();assertTrue(sink.live);
        second.getOnAudioFocusChangeListener().onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        idle();assertFalse(sink.live);assertEquals("idle",phase());
        assertSame(second,audioShadow().getLastAbandonedAudioFocusRequest());
        second.getOnAudioFocusChangeListener().onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        idle();assertFalse(sink.live);
    }
    @Test public void deniedAudioFocusWillNotStartEitherNativeReader() throws Exception {
        audioShadow().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        start("不能外放。");
        until(()->"error".equals(phase()));
        assertEquals(0,sink.plays);
        audioShadow().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED);
        SystemReader system=new SystemReader(new SystemReader.Speaker(){
            public boolean play(String phrase,String id){fail("playing without focus");return false;}
            public void stop(){ }
        },new ReaderFocus(RuntimeEnvironment.getApplication()));
        assertEquals("ERR:FOCUS",system.read("请稍后再试。"));
    }
    @Test public void headsetChangeOnlyStopsWhenRegistered() throws Exception {
        Context ctx=RuntimeEnvironment.getApplication();
        int[] count={0};
        OutputMonitor monitor=new OutputMonitor(ctx,()->count[0]++);
        monitor.start();monitor.start();
        try{
            monitor.onReceive(ctx,new android.content.Intent("test.unrelated"));
            assertEquals(0,count[0]);
            ctx.sendBroadcast(new android.content.Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            idle();assertEquals(1,count[0]);
        }finally{ monitor.stop();monitor.stop(); }
        ctx.sendBroadcast(new android.content.Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        idle();assertEquals(1,count[0]);
    }
    @Test public void speechDoesNotStopAtTheOldCutoff() {
        String article=String.join("", Collections.nCopies(24,"气温是18.5度，不用急。"))+"最后一段！";
        String[] parts=SpeechText.split(article,24,54);
        assertEquals(article,String.join("",parts));
        assertEquals(25,parts.length);
        assertTrue(parts[0].contains("18.5"));
        assertTrue(parts[parts.length-1].endsWith("最后一段！"));
        String longWord=String.join("",Collections.nCopies(23,"长"))+"𠮷野家"+article;
        parts=SpeechText.split(longWord,24,54);
        assertEquals(longWord,String.join("",parts));
        assertTrue(parts[0].length()<=24);
        for(String p:parts){
            assertTrue(p.length()<=54);
            assertFalse(Character.isHighSurrogate(p.charAt(p.length()-1)));
        }
        assertEquals(0,SpeechText.split("！……？",24,54).length);
        assertEquals("ERR:EMPTY",read.start("   ",1f,SpeechTone.NORMAL));
    }
    @Test public void styleAndRateHaveAudibleBoundedDifferences() {
        assertEquals(.75f,SpeechText.speed("0.1"),0);
        assertEquals(1.5f,SpeechText.speed("2"),0);
        try { SpeechText.speed("NaN");fail(); } catch(IllegalArgumentException expected) { }
        float[] input=new float[22050];
        for(int i=0;i<input.length;i++) input[i]=(float)Math.sin(i*.11)*.6f;
        int[] lengths=new int[3];
        for(SpeechTone tone:SpeechTone.values()) {
            float[] out=tone.finish(input,22050,"你好。",1f);
            float[] mid=tone.finish(input,22050,"你好，",1f);
            assertTrue(out.length>mid.length);
            assertEquals(0f,out[out.length-1],0f);
            lengths[tone.ordinal()]=out.length;
            for(float f:out)assertTrue(Float.isFinite(f)&&Math.abs(f)<=.601f);
            assertEquals(tone.tempo,tone.synthesisRate(1)*tone.pitch,.0001f);
        }
        assertTrue(lengths[1]>lengths[0]&&lengths[0]>lengths[2]);
    }
    @Test public void longReadPrefetchesAtMostOneClipAndCanPause() throws Exception {
        assertEquals("LOADING",read.warmUp());
        start("第一句。第二句。第三句。");
        until(()->model.files.size()==2);
        assertEquals(1,model.loads);
        assertEquals(1,sink.plays);
        assertEquals(3,status().getInt("total"));
        assertEquals("OK",read.pause(true));idle();
        assertEquals("paused",phase());assertFalse(sink.live);
        assertEquals(1,sink.pauses);
        assertTrue(status().getDouble("progress")>0);
        assertEquals("OK",read.pause(false));idle();
        assertEquals("playing",phase());assertTrue(sink.live);
        sink.active.complete();
        until(()->sink.plays==3&&model.files.size()==3);
        assertFalse(model.files.get(0).exists());
        assertEquals(1,status().getInt("index"));
        sink.active.complete();
        until(()->sink.plays==4);
        sink.active.complete();idle();
        assertEquals("done",phase());assertFalse(sink.live);
        assertEquals(1,status().getDouble("progress"),0);
        assertEquals(Arrays.asList("第一句。","第二句。","第三句。"),model.phrases);
    }
    @Test public void staleRenderCannotStartAfterAnotherRead() throws Exception {
        model.hold=true;
        start("之前的内容。");
        until(()->model.phrases.size()==1);
        start("新的对话。");
        model.gate.countDown();
        until(()->sink.live);
        assertEquals(1,sink.plays);
        assertEquals(2,model.files.size());
        assertFalse(model.files.get(0).exists());
        assertEquals("新的对话。",model.phrases.get(1));
    }
    @Test public void callbacksAfterRunningOrCancelledPlayerAreIgnored() throws Exception {
        sink.auto=false;
        start("旧的内容。");
        until(()->sink.active!=null);
        LocalReader.Callback stale=sink.active;
        start("另一条回复。");
        until(()->sink.active!=null&&sink.active!=stale);
        stale.prepared();stale.failed();stale.complete();
        assertEquals("preparing",phase());
        assertEquals(0,sink.plays);
        sink.active.prepared();
        assertEquals(1,sink.plays);
        LocalReader.Callback current=sink.active;
        read.setForeground(false);
        current.prepared();current.complete();current.failed();idle();
        assertEquals("idle",phase());assertFalse(sink.live);
        assertEquals("ERR:BACKGROUND",read.start("后台。",1f,SpeechTone.NORMAL));
        read.setForeground(true);idle();
        assertEquals(1,sink.plays);
    }
    @Test public void brokenReadCanBeRetriedWithoutReplayingEarlierAudio() throws Exception {
        model.crash=true;start("失败。");until(()->"error".equals(phase()));
        assertFalse(status().getString("error").isEmpty());
        assertEquals(0,sink.plays);
        model.crash=false;start("重新开始。");until(()->sink.live);
        sink.active.failed();idle();
        assertEquals("error",phase());
        assertFalse(sink.live);
        read.stop();idle();assertEquals("idle",phase());
    }
    @Test public void audioInputsOpenAsAudioAndDocsRemainAvailable(){
        assertEquals("audio/*",MainActivity.pickerMime(new String[]{"audio/wav","audio/mp3"}));
        assertEquals("audio/*",MainActivity.pickerMime(new String[]{".MP3"}));
        assertEquals("image/*",MainActivity.pickerMime(new String[]{"image/jpeg"}));
        assertEquals("*/*",MainActivity.pickerMime(new String[]{"text/plain",".jsonl"}));
    }
    @Test public void transferShortAndLongClipsWithoutLeavingRecordingsOnDisk() throws Exception {
        AsrClip receive=new AsrClip();
        for(int n:new int[]{44100,65536,65537,16000*2*60+44}){
            byte[] wave=new byte[n];new Random(88).nextBytes(wave);
            for(int i=0;i<n;i+=AsrClip.CHUNK){
                Bundle packet=AsrClip.packet("a",wave,i);
                assertTrue(packet.getByteArray("pcm").length<=65536);
                byte[] result=receive.accept(packet);
                if(i+AsrClip.CHUNK<n)assertNull(result);else assertArrayEquals(wave,result);
            }
        }
        byte[] raw=new byte[80000];
        assertNull(receive.accept(AsrClip.packet("old",raw,0)));
        assertNull(receive.accept(AsrClip.packet("new",raw,0)));
        try{receive.accept(AsrClip.packet("old",raw,65536));fail();}
        catch(IllegalArgumentException expected){ }
        assertArrayEquals(raw,receive.accept(AsrClip.packet("new",raw,65536)));
        try{AsrClip.packet("oversize",new byte[AsrClip.LIMIT+1],0);fail();}
        catch(IllegalArgumentException expected){ }
    }
    @Test public void microphoneJobsCanBeCancelledAndCannotStartInBackground() {
        ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup();
        Activity a=controller.get();
        SpeechBridge sys=new SpeechBridge(a);
        RecBridge mic=new RecBridge(a);
        AsrLocal asr=new AsrLocal(a);
        try {
            String ticket=asr.begin("UWFY");
            assertFalse(ticket.startsWith("ERR:"));
            asr.cancel();
            assertEquals("ERR:cancelled",asr.poll(ticket));
            asr.foreground(false);
            assertTrue(asr.begin("UWFY").startsWith("ERR:"));
            mic.foreground(false);sys.foreground(false);
            assertTrue(mic.startRec().startsWith("ERR:"));
            assertTrue(sys.start().startsWith("ERR:"));
            assertFalse(sys.finished());assertEquals("",sys.result());
        } finally { asr.shutdown();controller.pause().stop().destroy(); }
    }
    @Test public void systemReaderResumesNearTheWordAndDiscardsOldCallbacks() throws Exception {
        final List<String> texts=new ArrayList<>(),ids=new ArrayList<>();
        SystemReader system=new SystemReader(new SystemReader.Speaker(){
            public boolean play(String phrase,String id) { texts.add(phrase);ids.add(id);return true; }
            public void stop(){ }
        });
        assertEquals("OK",system.read("今天我在这里。明天再见！"));
        system.event(ids.get(0),"playing",2);
        assertEquals("OK",system.pause());
        system.event(ids.get(0),"idle",0);
        assertEquals("paused",system.status().getString("phase"));
        assertEquals("OK",system.resume());
        assertEquals("我在这里。",texts.get(1));
        system.event(ids.get(0),"done",0);
        assertEquals(2,texts.size());
        system.event(ids.get(1),"playing",1);
        assertTrue(system.status().getDouble("progress")>0);
        system.event(ids.get(1),"done",0);
        assertEquals("明天再见！",texts.get(2));
        system.event(ids.get(2),"done",0);
        assertEquals(1d,system.status().getDouble("progress"),0);
        assertEquals("done",system.status().getString("phase"));
        system.read("第一条。");system.read("第二条。");
        system.event(ids.get(3),"error",0);
        assertEquals("preparing",system.status().getString("phase"));
        system.stop();
        system.event(ids.get(4),"playing",0);
        assertEquals("idle",system.status().getString("phase"));
    }
}
