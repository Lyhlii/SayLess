package app.homebound;

import android.app.Activity;
import android.content.SharedPreferences;
import android.webkit.JavascriptInterface;

/**
 * 存储桥：WebView 里 localStorage 在 file:// 下不一定能用，
 * 一写就抛异常，整个 app 会黑屏。所以配置和记录都存在这里。
 *
 *   window.STORE.set('key', 'value')
 *   window.STORE.get('key')      → 'value' 或 ''
 *   window.STORE.del('key')
 *   window.STORE.ok()            → 能不能用
 */
public class StoreBridge {

    private final SharedPreferences sp;

    public StoreBridge(Activity activity) {
        sp = activity.getSharedPreferences("homebound", Activity.MODE_PRIVATE);
    }

    @JavascriptInterface
    public boolean ok() {
        return sp != null;
    }

    @JavascriptInterface
    public String get(String key) {
        try{ return sp.getString(key, ""); }catch (Exception e){ return ""; }
    }

    @JavascriptInterface
    public String set(String key, String value) {
        try{
            sp.edit().putString(key, value == null ? "" : value).apply();
            return "OK";
        }catch (Exception e){
            return "ERR:" + e.getMessage();
        }
    }

    @JavascriptInterface
    public String del(String key) {
        try{ sp.edit().remove(key).apply(); return "OK"; }
        catch (Exception e){ return "ERR:" + e.getMessage(); }
    }
}
