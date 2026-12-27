package com.example.hupuhub

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.JavascriptInterface
import android.webkit.WebViewClient
import org.json.JSONObject
import android.widget.LinearLayout
import android.widget.TextView

class LoginActivity : Activity() {
    private lateinit var webView: WebView
    private var finished = false
    private var waitingRisk = false
    private var polls = 0
    private var webWrite = false
    private var dispatched = false
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val title = TextView(this).apply {
            text = "虎扑登录"
            textSize = 18f
            setTextColor(Color.rgb(25, 25, 25))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(48, 36, 48, 36)
        }
        webView = WebView(this)
        root.addView(
            title,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(
            webView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        setContentView(root)

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        // 关键修复 v1.0.71：WebView 默认安卓移动 UA 访问
        // bbs.hupu.com/{tid}-1.html 会被 307 重定向到
        // m.hupu.com/bbs/...（真机视频移动页样式证实），
        // 页面内相对 fetch 落到 m.hupu.com/pcmapi/... 返回
        // 404 HTML，Dart 解析失败回退原生请求仍被判风险。
        // 写操作/安全校验统一桌面 UA，保持 bbs 同源。
        if (intent.getStringExtra("mode") == "webwrite" ||
            intent.getStringExtra("mode") == "refresh"
        ) {
            webView.settings.userAgentString =
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Safari/537.36"
        }
        // Dart 侧 Cookie（含 Set-Cookie 合并的新值）注入 WebView，
        // 保证页面登录态与软件一致，不靠 WebView 旧 Cookie。
        intent.getStringExtra("cookie")?.let { raw ->
            for (part in raw.split(";")) {
                val pair = part.trim()
                if (pair.contains("=")) {
                    cookieManager.setCookie(
                        "https://bbs.hupu.com",
                        "$pair; Domain=.hupu.com; Path=/"
                    )
                }
            }
            cookieManager.flush()
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url == null || url.contains("passport.hupu.com")) return
                if (webWrite) {
                    if (!dispatched) waitReadyThenDispatch(0)
                    return
                }
                checkLogin()
            }
        }
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun postResult(json: String) {
                handler.post { finishWebWrite(json) }
            }
        }, "HupuBridge")
        if (intent.getStringExtra("mode") == "webwrite") {
            // 写操作在已登录 WebView 页面内 fetch：真实网页环境
            // 天然带完整 Cookie/数美 JS 指纹/同源头（原生请求
            // v1.0.69 真机证实 Cookie 齐全仍被判账号风险）
            title.text = "正在处理…"
            webWrite = true
            waitingRisk = true
            val tid = intent.getStringExtra("tid") ?: ""
            val url = if (intent.getStringExtra("action") == "createThread") {
                "https://bbs.hupu.com/newpost?tabkey=1"
            } else {
                "https://bbs.hupu.com/$tid-1.html"
            }
            webView.loadUrl(url)
            handler.postDelayed({
                if (!finished && !dispatched) {
                    finishWebWrite(
                        JSONObject().put("stage", "page_timeout").toString()
                    )
                } else if (!finished) {
                    finishWebWrite(
                        JSONObject().put("stage", "fetch_timeout").toString()
                    )
                }
            }, 30000)
        } else if (intent.getStringExtra("mode") == "refresh") {
            title.text = "安全校验"
            waitingRisk = true
            webView.loadUrl("https://bbs.hupu.com/")
            pollRisk()
        } else {
            webView.loadUrl("https://passport.hupu.com/pc/login?project=www&from=pc")
        }
    }


    private fun finishWebWrite(json: String) {
        if (finished) return
        finished = true
        val merged = mergedCookies()
        val cookie = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra("cookie", cookie)
                .putExtra("risk_status", "ok")
                .putExtra("web_result", json)
        )
        finish()
    }

    // 等数美 JS 在页面里生成 smidV2（最多约 6 秒）再发请求；
    // 超时仍发，页面环境本身已是真实浏览器上下文
    private fun waitReadyThenDispatch(n: Int) {
        if (finished || dispatched) return
        webView.evaluateJavascript(
            "(function(){var m=document.cookie.match(/(?:^|; )smidV2=([^;]*)/);" +
                "return m?m[1].length:0;})()"
        ) { v ->
            val len = v?.trim('"')?.toIntOrNull() ?: 0
            if (len >= 20 || n >= 12) {
                dispatchWebWrite()
            } else {
                handler.postDelayed({ waitReadyThenDispatch(n + 1) }, 500)
            }
        }
    }

    private fun dispatchWebWrite() {
        if (finished || dispatched) return
        dispatched = true
        val action = intent.getStringExtra("action") ?: ""
        fun q(name: String) = JSONObject.quote(intent.getStringExtra(name) ?: "")
        val js = """
(function(){
  function ck(name){
    var parts=document.cookie.split(';');
    for(var i=0;i<parts.length;i++){
      var p=parts[i].trim();var eq=p.indexOf('=');
      if(eq>0&&p.substring(0,eq)===name){
        try{return decodeURIComponent(p.substring(eq+1));}
        catch(e){return p.substring(eq+1);}
      }
    }
    return '';
  }
  function thumb(){
    var parts=document.cookie.split(';');
    for(var i=0;i<parts.length;i++){
      var p=parts[i].trim();var eq=p.indexOf('=');
      if(eq>0&&p.substring(0,eq).indexOf('.thumbcache_')===0)return p.substring(eq+1);
    }
    try{
      for(var i=0;i<localStorage.length;i++){
        var k=localStorage.key(i);
        if(k&&k.indexOf('.thumbcache_')===0)return localStorage.getItem(k)||'';
      }
    }catch(e){}
    return '';
  }
  function sensorsId(){
    try{
      var raw=ck('sensorsdata2015jssdkcross');
      if(!raw)return '';
      var j=JSON.parse(raw);
      return j['${'$'}device_id']||'';
    }catch(e){return '';}
  }
  var puid=ck('ua')||(ck('u').split('|')[0]||'');
  var action=${JSONObject.quote(action)};
  var url='',body={};
  if(action==='light'||action==='cancelLight'){
    url='/pcmapi/pc/bbs/v1/reply/'+action;
    body={tid:${q("tid")},pid:${q("pid")},puid:puid,fid:${q("fid")},
      shumei_id:ck('smidV2'),deviceid:sensorsId()};
  }else if(action==='recommend'){
    url='/pcmapi/pc/bbs/v1/thread/recommend';
    body={tid:Number(${q("tid")})||0,fid:Number(${q("fid")})||0,
      recommendStatus:Number(${q("recommendStatus")})||0};
  }else if(action==='createReply'){
    url='/pcmapi/pc/bbs/v1/createReply';
    body={tid:Number(${q("tid")})||0,fid:Number(${q("fid")})||0,
      topicId:Number(${q("topicId")})||0,quoteId:Number(${q("quoteId")})||0,
      content:${q("content")},shumeiId:thumb(),deviceid:thumb()};
  }else if(action==='createThread'){
    url='/pcmapi/pc/bbs/v1/createThread';
    body={title:${q("title")},content:${q("content")},
      topicId:Number(${q("topicId")})||0,fid:0,
      shumeiId:thumb(),deviceid:thumb()};
  }
  var diag={sent:true,origin:location.origin,href:location.href,
    uaLen:ck('ua').length,uLen:ck('u').length,
    smidLen:ck('smidV2').length,
    shumeiLen:(body.shumei_id||body.shumeiId||'').length,
    deviceLen:(body.deviceid||'').length,
    puidLen:(body.puid||'').length,thumbLen:thumb().length};
  fetch(url,{method:'POST',credentials:'include',
    headers:{'Content-Type':'application/json'},
    body:JSON.stringify(body)})
  .then(function(r){return r.text().then(function(t){
    diag.stage='done';diag.http=r.status;diag.body=t;
    HupuBridge.postResult(JSON.stringify(diag));
  });})
  .catch(function(e){
    diag.stage='fetch_error';diag.error=String(e);
    HupuBridge.postResult(JSON.stringify(diag));
  });
})();
"""
        webView.evaluateJavascript(js, null)
    }

    private fun mergedCookies(): LinkedHashMap<String, String> {
        val manager = CookieManager.getInstance()
        val merged = linkedMapOf<String, String>()
        // 后写覆盖先写：bbs 最后，论坛域新值优先，避免 m 域旧 smidV2 覆盖
        val domains = listOf(
            "https://m.hupu.com",
            "https://passport.hupu.com",
            "https://my.hupu.com",
            "https://hupu.com",
            "https://bbs.hupu.com"
        )
        for (domain in domains) {
            val raw = manager.getCookie(domain) ?: continue
            for (part in raw.split(";")) {
                val pair = part.trim()
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    merged[pair.substring(0, eq)] = pair.substring(eq + 1)
                }
            }
        }
        return merged
    }

    private fun finishWith(merged: Map<String, String>, status: String = "ok") {
        if (finished) return
        finished = true
        val cookie = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        setResult(
            Activity.RESULT_OK,
            Intent().putExtra("cookie", cookie).putExtra("risk_status", status)
        )
        finish()
    }

    // smidV2 是数美 JS SDK 在页面里生成的 Cookie，服务器不下发；
    // 登录刚跳转就收 Cookie 必然缺失，写操作被判账号风险。
    // 登录后打开论坛页等 JS 生成（最多约 10 秒）再回带全部 Cookie。
    private fun pollRisk() {
        handler.postDelayed({
            if (finished) return@postDelayed
            polls++
            val merged = mergedCookies()
            val hasRisk = (merged["smidV2"]?.length ?: 0) >= 20
            if (hasRisk) {
                finishWith(merged, "ok")
            } else if (polls >= 20) {
                finishWith(merged, "timeout")
            } else {
                pollRisk()
            }
        }, 500)
    }

    private fun checkLogin() {
        if (finished || waitingRisk) return
        val merged = mergedCookies()
        val u = merged["u"]
        if (u.isNullOrEmpty()) return
        if ((merged["smidV2"]?.length ?: 0) >= 20) {
            finishWith(merged)
            return
        }
        waitingRisk = true
        webView.loadUrl("https://bbs.hupu.com/")
        pollRisk()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}
