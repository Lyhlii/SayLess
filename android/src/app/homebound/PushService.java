package app.homebound;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Restored from the original SayLess 0.4.0 Android build. */
public class PushService extends Service {
    private static final String CH_BG = "homebound_bg";
    private static final String CH_PUSH = "homebound_push";
    private static final int NID_BG = 2101;
    private static final int NID_PUSH = 2102;
    private static final String SP = "homebound";
    private static final String[] TYPES = {"music", "food", "place", "todo", "event", "movie", "note", "tip", "weather", "traffic"};
    private ExecutorService pool;
    private SharedPreferences sp;
    private Handler ui;
    private volatile boolean busy = false;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                PushService.this.check();
            } catch (Throwable unused) {
            }
            try {
                PushService.this.ui.postDelayed(this, 60000L);
            } catch (Exception unused2) {
            }
        }
    };

    private String wdesc(int i) {
        switch (i) {
            case 113:
                return "晴";
            case 119:
                return "阴";
            case 122:
                return "阴天";
            case 143:
            case 248:
                return "雾";
            case 176:
            case 293:
                return "零星小雨";
            case 179:
            case 323:
                return "零星小雪";
            case 182:
            case 185:
            case 281:
            case 284:
            case 311:
            case 314:
                return "冻雨";
            case 200:
                return "雷阵雨";
            case 227:
                return "吹雪";
            case 230:
                return "暴风雪";
            case 263:
            case 266:
                return "毛毛雨";
            case 296:
                return "小雨";
            case 299:
            case 302:
                return "中雨";
            case 305:
            case 308:
                return "大雨";
            case 317:
            case 320:
                return "雨夹雪";
            case 326:
                return "小雪";
            case 329:
            case 332:
                return "中雪";
            case 335:
            case 338:
                return "大雪";
            case 350:
            case 374:
            case 377:
                return "冰粒";
            case 353:
            case 356:
            case 359:
                return "阵雨";
            case 362:
            case 365:
                return "雨夹雪";
            case 368:
            case 371:
                return "阵雪";
            case 386:
            case 389:
                return "雷阵雨";
            case 392:
            case 395:
                return "雷阵雪";
            default:
                return "多云";
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static void startIfEnabled(Context context) {
        try {
            if ("1".equals(context.getSharedPreferences("homebound", 0).getString("homebound.bg.on", "0"))) {
                Intent intent = new Intent(context, PushService.class);
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(intent);
                } else {
                    context.startService(intent);
                }
            }
        } catch (Exception unused) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        this.sp = getSharedPreferences("homebound", 0);
        this.ui = new Handler(Looper.getMainLooper());
        this.pool = Executors.newSingleThreadExecutor();
        ensureChannels();
        startForegroundCompat();
        this.ui.postDelayed(this.tick, 12000L);
    }

    @Override
    public int onStartCommand(Intent intent, int i, int i2) {
        SharedPreferences sharedPreferences = this.sp;
        if (sharedPreferences == null || "1".equals(sharedPreferences.getString("homebound.bg.on", "0"))) {
            return 1;
        }
        stopSelf();
        return 2;
    }

    @Override
    public void onDestroy() {
        try {
            this.ui.removeCallbacksAndMessages(null);
        } catch (Exception unused) {
        }
        try {
            this.pool.shutdownNow();
        } catch (Exception unused2) {
        }
        super.onDestroy();
    }

    public void check() {
        if (!"1".equals(this.sp.getString("homebound.bg.on", "0"))) {
            stopSelf();
            return;
        }
        if (this.busy || "0".equals(this.sp.getString("homebound.push.on", "1"))) {
            return;
        }
        long jCurrentTimeMillis = System.currentTimeMillis();
        if (jCurrentTimeMillis - parseLong(this.sp.getString("homebound.ui", "0")) < 120000) {
            return;
        }
        JSONObject jSONObjectObj = obj(this.sp.getString("homebound.sug", "{}"));
        JSONArray jSONArrayOptJSONArray = jSONObjectObj.optString("date", "").equals(dayKey(jCurrentTimeMillis)) ? jSONObjectObj.optJSONArray("items") : null;
        if ((jSONArrayOptJSONArray == null ? 0 : jSONArrayOptJSONArray.length()) < cap() && jCurrentTimeMillis - jSONObjectObj.optLong("lastAt", 0L) >= gapMin() * 60 * 1000) {
            long jMinutesSinceTalk = minutesSinceTalk();
            if ((jMinutesSinceTalk < 0 || jMinutesSinceTalk >= 20) && jCurrentTimeMillis - parseLong(this.sp.getString("homebound.push.failAt", "0")) >= 600000) {
                this.busy = true;
                this.pool.submit(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            PushService.this.generate();
                        } catch (Throwable unused) {
                        }
                        PushService.this.busy = false;
                    }
                });
            }
        }
    }

    private int cap() {
        try {
            return Math.max(1, Math.min(5, Integer.parseInt(this.sp.getString("homebound.push.cap", "2").trim())));
        } catch (Exception unused) {
            return 2;
        }
    }

    private int gapMin() {
        String string = this.sp.getString("homebound.push.freq", "mid");
        if ("low".equals(string)) {
            return 180;
        }
        return "high".equals(string) ? 30 : 60;
    }

    public void generate() {
        PowerManager.WakeLock lock = null;
        try {
            PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            if (power != null) {
                try {
                    lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sayless:push");
                    lock.acquire(120000L);
                } catch (Exception ignored) { }
            }
            JSONObject config = obj(sp.getString("homebound.cfg", "{}"));
            String base = config.optString("base", "").trim();
            String key = config.optString("key", "").trim();
            String model = config.optString("model", "").trim();
            JSONArray models = config.optJSONArray("chatList");
            if (model.isEmpty() && models != null) model = models.optString(0, "");
            if (base.isEmpty() || key.isEmpty() || model.isEmpty()) return;
            String context = recent();
            if (context.isEmpty()) return;
            String tasks = todos();
            JSONObject conditions = weather();
            String response = extractJson(postChat(base,key,model,messages(conditions,context,tasks)));
            if (response == null) { fail(); return; }
            JSONObject result = new JSONObject(response);
            String say = result.optString("say","").trim();
            if (result.optBoolean("skip",false) || say.isEmpty()
                    || !grounded(result.optString("src",""),result.optString("quote",""),conditions,context,tasks)) {
                hush();
                return;
            }
            String type = result.optString("type","tip").trim();
            if (!allowed(type)) type = "tip";
            long now = System.currentTimeMillis();
            if (obj(sp.getString("homebound.sug.block","{}")).optLong(type,0L) > now) return;
            JSONObject state = obj(sp.getString("homebound.sug","{}"));
            String today = dayKey(now);
            JSONArray items = today.equals(state.optString("date","")) ? state.optJSONArray("items") : null;
            if (items == null) items = new JSONArray();
            if (items.length() >= cap()) return;
            for (int i=0; i<items.length(); i++) {
                JSONObject previous = items.optJSONObject(i);
                if (previous != null && say.equals(previous.optString("say",""))) return;
            }
            String reason = cut(result.optString("why",""),60);
            JSONObject item = new JSONObject().put("id","s"+now).put("type",type)
                .put("say",cut(say,80)).put("why",reason).put("query",result.optString("query","")).put("at",now);
            items.put(item);
            JSONArray old = state.optJSONArray("history");
            JSONArray history = new JSONArray().put(new JSONObject().put("say",cut(say,80))
                .put("why",reason).put("type",type).put("at",now));
            for (int i=0; old != null && i<old.length() && history.length()<20; i++) {
                if (old.optJSONObject(i)!=null) history.put(old.optJSONObject(i));
            }
            state.put("date",today).put("items",items).put("history",history).put("lastAt",now);
            sp.edit().putString("homebound.sug",state.toString()).apply();
            if (conditions != null) sp.edit().putString("homebound.wx",conditions.toString()).apply();
            sp.edit().putString("homebound.push.failAt","0").apply();
            notifyPush(say);
        } catch (Exception unavailable) {
            fail();
        } finally {
            try { if (lock != null && lock.isHeld()) lock.release(); }
            catch (Exception ignored) { }
        }
    }

    private void fail() {
        try {
            this.sp.edit().putString("homebound.push.failAt", String.valueOf(System.currentTimeMillis())).apply();
        } catch (Exception unused) {
        }
    }

    private boolean allowed(String str) {
        for (String str2 : TYPES) {
            if (str2.equals(str)) {
                return true;
            }
        }
        return false;
    }

    private long minutesSinceTalk() {
        long jMax;
        try {
            JSONArray jSONArrayArr = arr(this.sp.getString("homebound.sessions", "[]"));
            jMax = 0;
            for (int i = 0; i < jSONArrayArr.length(); i++) {
                try {
                    JSONObject jSONObjectOptJSONObject = jSONArrayArr.optJSONObject(i);
                    if (jSONObjectOptJSONObject != null) {
                        jMax = Math.max(jMax, jSONObjectOptJSONObject.optLong("updatedAt", 0L));
                    }
                } catch (Exception unused) {
                }
            }
        } catch (Exception unused2) {
            jMax = 0;
        }
        if (jMax == 0) {
            return -1L;
        }
        return (System.currentTimeMillis() - jMax) / 60000;
    }

    private String todos() {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        try {
            JSONArray jSONArrayArr = arr(this.sp.getString("homebound.todos", "[]"));
            int i2 = 0;
            for (int i3 = 0; i3 < jSONArrayArr.length() && i2 < 8; i3++) {
                JSONObject jSONObjectOptJSONObject = jSONArrayArr.optJSONObject(i3);
                if (jSONObjectOptJSONObject != null && !jSONObjectOptJSONObject.optBoolean("done", false)) {
                    String strTrim = jSONObjectOptJSONObject.optString("text", "").trim();
                    if (!strTrim.isEmpty()) {
                        sb.append("· ");
                        sb.append(strTrim);
                        sb.append("\n");
                        i2++;
                    }
                }
            }
        } catch (Exception unused) {
        }
        try {
            JSONArray jSONArrayArr2 = arr(this.sp.getString("homebound.notes", "[]"));
            for (int length = jSONArrayArr2.length() - 1; length >= 0 && i < 5; length--) {
                JSONObject jSONObjectOptJSONObject2 = jSONArrayArr2.optJSONObject(length);
                if (jSONObjectOptJSONObject2 != null) {
                    String strTrim2 = jSONObjectOptJSONObject2.optString("text", "").trim();
                    if (!strTrim2.isEmpty()) {
                        sb.append("· ");
                        sb.append(strTrim2);
                        sb.append("\n");
                        i++;
                    }
                }
            }
        } catch (Exception unused2) {
        }
        return sb.toString().trim();
    }

    private String norm(String str) {
        return str == null ? "" : str.replaceAll("[\\s，。、；：！？“”‘’（）《》【】…—\\-·,.!?;:'\"()\\[\\]\\/]", "");
    }

    private boolean grounded(String str, String str2, JSONObject jSONObject, String str3, String str4) {
        String strNorm;
        String strNorm2 = norm(str2);
        if (strNorm2.length() < ("weather".equals(str) ? 2 : 4)) {
            return false;
        }
        if ("talk".equals(str)) {
            strNorm = norm(str3);
        } else if ("todo".equals(str)) {
            strNorm = norm(str4);
        } else if ("past".equals(str)) {
            strNorm = norm(pastSays());
        } else {
            if (!"weather".equals(str)) {
                return false;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(jSONObject == null ? "" : jSONObject.optString("city", ""));
            sb.append(" ");
            sb.append(jSONObject == null ? "" : wdesc(jSONObject.optInt("code", 113)));
            sb.append(" ");
            sb.append(jSONObject != null ? String.valueOf(jSONObject.optInt("temp", 0)) : "");
            strNorm = norm(sb.toString());
        }
        return !strNorm.isEmpty() && strNorm.contains(strNorm2);
    }

    private String pastSays() {
        JSONArray jSONArrayOptJSONArray = null;
        StringBuilder sb = new StringBuilder();
        try {
            jSONArrayOptJSONArray = obj(this.sp.getString("homebound.sug", "{}")).optJSONArray("history");
        } catch (Exception unused) {
        }
        if (jSONArrayOptJSONArray == null) {
            return "";
        }
        long jCurrentTimeMillis = System.currentTimeMillis() - 259200000;
        int i = 0;
        for (int i2 = 0; i2 < jSONArrayOptJSONArray.length() && i < 5; i2++) {
            JSONObject jSONObjectOptJSONObject = jSONArrayOptJSONArray.optJSONObject(i2);
            if (jSONObjectOptJSONObject != null && jSONObjectOptJSONObject.optLong("at", 0L) > jCurrentTimeMillis) {
                String strTrim = jSONObjectOptJSONObject.optString("say", "").trim();
                if (!strTrim.isEmpty()) {
                    sb.append("· ");
                    sb.append(strTrim);
                    sb.append("\n");
                    i++;
                }
            }
        }
        return sb.toString().trim();
    }

    private void hush() throws JSONException {
        try {
            long jCurrentTimeMillis = System.currentTimeMillis();
            JSONObject jSONObjectObj = obj(this.sp.getString("homebound.sug", "{}"));
            jSONObjectObj.put("lastAt", jCurrentTimeMillis);
            jSONObjectObj.put("lastSkip", jCurrentTimeMillis);
            this.sp.edit().putString("homebound.sug", jSONObjectObj.toString()).apply();
        } catch (Exception unused) {
        }
    }

    private String recent() {
        try {
            JSONArray jSONArrayArr = arr(this.sp.getString("homebound.sessions", "[]"));
            ArrayList arrayList = new ArrayList();
            for (int i = 0; i < jSONArrayArr.length(); i++) {
                JSONObject jSONObjectOptJSONObject = jSONArrayArr.optJSONObject(i);
                if (jSONObjectOptJSONObject != null) {
                    arrayList.add(jSONObjectOptJSONObject);
                }
            }
            Collections.sort(arrayList, new Comparator<JSONObject>() {
                @Override
                public int compare(JSONObject jSONObject, JSONObject jSONObject2) {
                    return Long.compare(jSONObject2.optLong("updatedAt", 0L), jSONObject.optLong("updatedAt", 0L));
                }
            });
            StringBuilder sb = new StringBuilder();
            Iterator it = arrayList.iterator();
            int i2 = 0;
            while (it.hasNext()) {
                JSONArray jSONArrayOptJSONArray = ((JSONObject) it.next()).optJSONArray("messages");
                if (jSONArrayOptJSONArray != null && jSONArrayOptJSONArray.length() != 0) {
                    boolean z = false;
                    for (int iMax = Math.max(0, jSONArrayOptJSONArray.length() - 4); iMax < jSONArrayOptJSONArray.length(); iMax++) {
                        JSONObject jSONObjectOptJSONObject2 = jSONArrayOptJSONArray.optJSONObject(iMax);
                        if (jSONObjectOptJSONObject2 != null) {
                            String strTrim = jSONObjectOptJSONObject2.optString("content", "").replaceAll("\\s+", " ").trim();
                            if (!strTrim.isEmpty()) {
                                sb.append("user".equals(jSONObjectOptJSONObject2.optString("role")) ? "他：" : "你：");
                                sb.append(cut(strTrim, 90));
                                sb.append("\n");
                                z = true;
                            }
                        }
                    }
                    if (z) {
                        i2++;
                    }
                    if (i2 >= 3) {
                        break;
                    }
                }
            }
            return sb.toString().trim();
        } catch (Exception unused) {
            return "";
        }
    }

    private JSONObject weather() throws JSONException {
        String strEnc = "";
        try {
            String strTrim = this.sp.getString("homebound.city", "").trim();
            StringBuilder sb = new StringBuilder("https://wttr.in/");
            if (!strTrim.isEmpty()) {
                strEnc = enc(strTrim);
            }
            sb.append(strEnc);
            sb.append("?format=j1");
            JSONObject jSONObject = new JSONObject(get(sb.toString(), 8000));
            JSONArray jSONArrayOptJSONArray = jSONObject.optJSONArray("current_condition");
            JSONObject jSONObjectOptJSONObject = jSONArrayOptJSONArray == null ? null : jSONArrayOptJSONArray.optJSONObject(0);
            if (jSONObjectOptJSONObject == null) {
                return null;
            }
            JSONObject jSONObject2 = new JSONObject();
            if (strTrim.isEmpty()) {
                strTrim = area(jSONObject);
            }
            jSONObject2.put("city", strTrim);
            jSONObject2.put("temp", jSONObjectOptJSONObject.optInt("temp_C", 0));
            jSONObject2.put("code", jSONObjectOptJSONObject.optInt("weatherCode", 113));
            jSONObject2.put("wind", jSONObjectOptJSONObject.optInt("windspeedKmph", 0));
            jSONObject2.put("at", System.currentTimeMillis());
            return jSONObject2;
        } catch (Exception unused) {
            return null;
        }
    }

    private String area(JSONObject jSONObject) {
        try {
            return jSONObject.getJSONArray("nearest_area").getJSONObject(0).getJSONArray("areaName").getJSONObject(0).getString("value");
        } catch (Exception unused) {
            return "";
        }
    }

    private JSONArray messages(JSONObject jSONObject, String str, String str2) throws Exception {
        Date date = new Date();
        String str3 = new SimpleDateFormat("HH:mm", Locale.CHINA).format(date);
        String str4 = new SimpleDateFormat("M 月 d 日", Locale.CHINA).format(date);
        StringBuilder sb = new StringBuilder("现在 ");
        sb.append(str3);
        sb.append("，");
        sb.append(str4);
        sb.append("。\n");
        long jMinutesSinceTalk = minutesSinceTalk();
        if (jMinutesSinceTalk >= 0) {
            if (jMinutesSinceTalk < 60) {
                sb.append("他 ");
                sb.append(jMinutesSinceTalk);
                sb.append(" 分钟前跟你说过话。\n");
            } else if (jMinutesSinceTalk < 1440) {
                sb.append("他 ");
                sb.append(jMinutesSinceTalk / 60);
                sb.append(" 小时前跟你说过话。\n");
            } else {
                sb.append("他已经 ");
                sb.append(jMinutesSinceTalk / 1440);
                sb.append(" 天没来了。\n");
            }
        }
        if (jSONObject != null) {
            sb.append("外面：");
            sb.append(jSONObject.optString("city", ""));
            sb.append(" ");
            sb.append(jSONObject.optInt("temp", 0));
            sb.append("℃，");
            sb.append(wdesc(jSONObject.optInt("code", 113)));
            sb.append("，风 ");
            sb.append(jSONObject.optInt("wind", 0));
            sb.append(" km/h。\n");
        }
        sb.append("他最近说过的：\n");
        if (str.isEmpty()) {
            str = "（没说什么）";
        }
        sb.append(str);
        sb.append("\n他没做完的事：\n");
        if (str2.isEmpty()) {
            str2 = "（没有）";
        }
        sb.append(str2);
        String strPastSays = pastSays();
        if (!strPastSays.isEmpty()) {
            sb.append("\n你之前跟他说过的：\n");
            sb.append(strPastSays);
        }
        JSONArray jSONArray = new JSONArray();
        jSONArray.put(new JSONObject().put("role", "system").put("content", "你是 SayLess 的“多嘴”。看他最近说过的话、他没做完的事、外面的天气，挑一件此刻真值得说的，只说一句。\n最重要的一条：说不出就别说。没有真由头，输出 {\"skip\":true}，这一天就安静。凑一句不如不说，没人会怪你。\n硬规则：\n0) 允许跳过，跳过是正常结果，不算失败。\n1) 只能十类：music（推歌）/ food（推店或吃的）/ place（推地点）/ todo（要做的事）/ event（有具体时间的安排）/ movie（电影或剧）/ note（一句备忘）/ tip（一句提醒）/ weather（天气）/ traffic（路况）。\n2) 必须具体到名字：歌写“歌手《歌名》”，店写店名，地点写地名；说不出具体名字就别说了。\n3) 每一句都要有出处，多给两个字段 src 和 quote。src 只能是 talk（他真说过的话）/ todo（他没做完的事）/ weather（外面真实的天气）/ past（你自己之前跟他说过的话）。quote 必须从下面给你的材料里原样摘 6~20 个字，一个字都不许改；摘不出来就 {\"skip\":true}。\n3b) 你之前说过、隔了一天还没下文的事，可以顺口问一句后来怎么样（src 用 past）；这种一天最多一次，他没接就别再提。\n4) why 28 字以内，说清为什么是现在。\n5) weather 只能用给你的天气数据，不许编温度；traffic 只在他要出门或通勤时提，措辞用“可能会堵”，不要编具体路名。\n6) event 的 query 必须写成「标题|YYYY-MM-DD HH:mm」，时间不确定就别选 event；movie 的 query 写片名；note 的 query 写要记的那句话。\n7) 只输出一行 JSON，不要代码块、不要解释。\n有由头：{\"type\":\"music\",\"say\":\"今晚听 Nujabes 的《Aruarian Dance》，不吵\",\"why\":\"你说过这个节奏刚好\",\"src\":\"talk\",\"quote\":\"这个节奏刚好\",\"query\":\"Nujabes Aruarian Dance\"}\n没由头：{\"skip\":true}"));
        jSONArray.put(new JSONObject().put("role", "user").put("content", sb.toString()));
        return jSONArray;
    }

    private String postChat(String str, String str2, String str3, JSONArray jSONArray) throws Exception {
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("model", str3);
        jSONObject.put("messages", jSONArray);
        jSONObject.put("temperature", 0.8d);
        HttpURLConnection httpURLConnection = (HttpURLConnection) new URL(str + "/chat/completions").openConnection();
        httpURLConnection.setConnectTimeout(15000);
        httpURLConnection.setReadTimeout(40000);
        httpURLConnection.setRequestMethod("POST");
        httpURLConnection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        httpURLConnection.setRequestProperty("Authorization", "Bearer " + str2);
        httpURLConnection.setDoOutput(true);
        byte[] bytes = jSONObject.toString().getBytes("UTF-8");
        httpURLConnection.setFixedLengthStreamingMode(bytes.length);
        OutputStream outputStream = httpURLConnection.getOutputStream();
        try {
            outputStream.write(bytes);
            if (outputStream != null) {
                outputStream.close();
            }
            int responseCode = httpURLConnection.getResponseCode();
            String str4 = read((responseCode < 200 || responseCode >= 300) ? httpURLConnection.getErrorStream() : httpURLConnection.getInputStream());
            httpURLConnection.disconnect();
            if (responseCode < 200 || responseCode >= 300) {
                throw new Exception("HTTP " + responseCode);
            }
            JSONArray jSONArrayOptJSONArray = new JSONObject(str4).optJSONArray("choices");
            JSONObject jSONObjectOptJSONObject = jSONArrayOptJSONArray == null ? null : jSONArrayOptJSONArray.optJSONObject(0);
            JSONObject jSONObjectOptJSONObject2 = jSONObjectOptJSONObject != null ? jSONObjectOptJSONObject.optJSONObject("message") : null;
            return jSONObjectOptJSONObject2 == null ? "" : jSONObjectOptJSONObject2.optString("content", "");
        } catch (Throwable th) {
            if (outputStream != null) {
                try {
                    outputStream.close();
                } catch (Throwable th2) {
                    th.addSuppressed(th2);
                }
            }
            throw th;
        }
    }

    private String get(String str, int i) throws Exception {
        HttpURLConnection httpURLConnection = (HttpURLConnection) new URL(str).openConnection();
        httpURLConnection.setConnectTimeout(i);
        httpURLConnection.setReadTimeout(i);
        httpURLConnection.setRequestProperty("User-Agent", "SayLess/1.0");
        int responseCode = httpURLConnection.getResponseCode();
        String str2 = read((responseCode < 200 || responseCode >= 300) ? httpURLConnection.getErrorStream() : httpURLConnection.getInputStream());
        httpURLConnection.disconnect();
        if (responseCode >= 200 && responseCode < 300) {
            return str2;
        }
        throw new Exception("HTTP " + responseCode);
    }

    private String read(InputStream inputStream) throws Exception {
        if (inputStream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"));
        while (true) {
            String line = bufferedReader.readLine();
            if (line == null) {
                bufferedReader.close();
                return sb.toString();
            }
            sb.append(line);
            sb.append('\n');
        }
    }

    private void ensureChannels() {
        NotificationManager notificationManager;
        if (Build.VERSION.SDK_INT >= 26 && (notificationManager = (NotificationManager) getSystemService("notification")) != null) {
            NotificationChannel notificationChannel = new NotificationChannel("homebound_bg", "后台值守", 2);
            notificationChannel.setDescription("让它在你不用的时候也能到点想一句");
            notificationChannel.setShowBadge(false);
            notificationManager.createNotificationChannel(notificationChannel);
            NotificationChannel notificationChannel2 = new NotificationChannel("homebound_push", "到点推送", 3);
            notificationChannel2.setDescription("到点了，它说一句");
            notificationManager.createNotificationChannel(notificationChannel2);
        }
    }

    private PendingIntent openApp() {
        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(805306368);
        return PendingIntent.getActivity(this, 0, intent, 201326592);
    }

    private Notification bgNotification() {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            builder = new Notification.Builder(this, "homebound_bg");
        } else {
            builder = new Notification.Builder(this);
        }
        return builder.setContentTitle("到点推送在守着").setContentText("到点会替你想一句；点开看看").setSmallIcon(17301659).setOngoing(true).setShowWhen(false).setContentIntent(openApp()).build();
    }

    private void startForegroundCompat() {
        Notification notificationBgNotification = bgNotification();
        try {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(2101, notificationBgNotification, 1);
                } else {
                    startForeground(2101, notificationBgNotification);
                }
            } catch (Exception unused) {
            }
        } catch (Exception unused2) {
            startForeground(2101, notificationBgNotification);
        }
    }

    private void notifyPush(String str) {
        Notification.Builder builder;
        try {
            NotificationManager notificationManager = (NotificationManager) getSystemService("notification");
            if (notificationManager == null) {
                return;
            }
            ensureChannels();
            if (Build.VERSION.SDK_INT >= 26) {
                builder = new Notification.Builder(this, "homebound_push");
            } else {
                builder = new Notification.Builder(this);
            }
            builder.setContentTitle("到点推送").setContentText(str).setStyle(new Notification.BigTextStyle().bigText(str)).setSmallIcon(17301659).setAutoCancel(true).setContentIntent(openApp()).setDefaults(-1);
            notificationManager.notify(2102, builder.build());
        } catch (Exception unused) {
        }
    }

    private static JSONObject obj(String str) {
        try {
            if (str == null || str.isEmpty()) {
                str = "{}";
            }
            return new JSONObject(str);
        } catch (Exception unused) {
            return new JSONObject();
        }
    }

    private static JSONArray arr(String str) {
        try {
            if (str == null || str.isEmpty()) {
                str = "[]";
            }
            return new JSONArray(str);
        } catch (Exception unused) {
            return new JSONArray();
        }
    }

    private static long parseLong(String str) {
        try {
            return Long.parseLong(str);
        } catch (Exception unused) {
            return 0L;
        }
    }

    private static String dayKey(long j) {
        return new SimpleDateFormat("yyyy-M-d", Locale.CHINA).format(new Date(j));
    }

    private static String cut(String str, int i) {
        String strTrim = str == null ? "" : str.trim();
        return strTrim.length() <= i ? strTrim : strTrim.substring(0, i);
    }

    private static String enc(String str) {
        try {
            return URLEncoder.encode(str, "UTF-8").replace("+", "%20");
        } catch (Exception unused) {
            return str;
        }
    }

    private static String extractJson(String str) {
        if (str == null) {
            return null;
        }
        int iIndexOf = str.indexOf(123);
        int iLastIndexOf = str.lastIndexOf(125);
        if (iIndexOf < 0 || iLastIndexOf <= iIndexOf) {
            return null;
        }
        return str.substring(iIndexOf, iLastIndexOf + 1);
    }
}
