package com.vegaplay.tv;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

public class MainActivity extends Activity {
    private WebView webView;
    private FrameLayout rootLayout;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private volatile boolean domPlayerFullscreen = false;
    private long lastBackPressTime = 0L;
    private static final long DOUBLE_BACK_TIMEOUT_MS = 500L;

    public class VegaTvBridge {
        @JavascriptInterface public void setPlayerFullscreen(boolean active) {
            domPlayerFullscreen = active;
        }
    }

    private void enterImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }

    private void exitFullscreen() {
        if (customView == null) return;
        rootLayout.removeView(customView);
        customView = null;
        if (customViewCallback != null) {
            customViewCallback.onCustomViewHidden();
            customViewCallback = null;
        }
        webView.setVisibility(View.VISIBLE);
        webView.requestFocus();
        enterImmersiveMode();
    }

    private void installTvPlayerMode(WebView view) {
        String js = "(function(){"
            + "if(window.__vegaTvPatchInstalled)return;window.__vegaTvPatchInstalled=true;"
            + "var css='.vega-tv-fullscreen{position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;margin:0!important;border:0!important;border-radius:0!important;z-index:2147483647!important;background:#000!important;}html.vega-tv-fullscreen,body.vega-tv-fullscreen{width:100%!important;height:100%!important;overflow:hidden!important;background:#000!important;} .vega-tv-focused{outline:3px solid #00a8ff!important;outline-offset:3px!important;}';"
            + "var st=document.createElement('style');st.textContent=css;(document.head||document.documentElement).appendChild(st);"
            + "var active=null;function enter(el){if(!el)return;active=el;window.VegaTvBridge&&window.VegaTvBridge.setPlayerFullscreen(true);el.classList.add('vega-tv-fullscreen');document.documentElement.classList.add('vega-tv-fullscreen');document.body&&document.body.classList.add('vega-tv-fullscreen');setTimeout(function(){el.focus&&el.focus();},50);}"
            + "function leave(){window.VegaTvBridge&&window.VegaTvBridge.setPlayerFullscreen(false);if(active)active.classList.remove('vega-tv-fullscreen');active=null;document.documentElement.classList.remove('vega-tv-fullscreen');document.body&&document.body.classList.remove('vega-tv-fullscreen');}"
            + "try{Object.defineProperty(document,'fullscreenElement',{configurable:true,get:function(){return active;}});}catch(e){}"
            + "document.addEventListener('keydown',function(e){if(e.key==='Escape'&&active){e.preventDefault();e.stopPropagation();}},true);"
            + "var styleFocus=function(){document.querySelectorAll('.vega-tv-focused').forEach(function(x){x.classList.remove('vega-tv-focused');});var a=document.activeElement;if(a&&a!==document.body)a.classList.add('vega-tv-focused');};"
            + "document.addEventListener('focusin',styleFocus,true);"
            + "})();";
        view.addJavascriptInterface(new VegaTvBridge(), "VegaTvBridge");
        view.evaluateJavascript(js, null);
    }

    private String remoteKeyScript(String key) {
        return "(function(){var k=" + org.json.JSONObject.quote(key) + ";"
            + "var v=document.querySelector('video');if(!v)return;"
            + "var root=window.__vegaPlayerRoot;"
            + "if(!root||!root.contains(v)){root=v.closest('.plyr,.jwplayer,.video-js,.dplayer,.artplayer,.flowplayer,[class*=player],[id*=player]')||v.parentElement||v;window.__vegaPlayerRoot=root;}"
            + "function vis(x){var r=x.getBoundingClientRect();if(r.width<3||r.height<3||x.disabled||x.closest('[aria-hidden=true],[hidden]'))return false;for(var n=x;n;n=n.parentElement){var s=getComputedStyle(n);if(s.display==='none'||s.visibility==='hidden'||parseFloat(s.opacity||'1')<0.08)return false;if(n===root)break;}return true;}"
            + "function showSeekFeedback(delta){var box=document.getElementById('vega-seek-feedback');if(!box){box=document.createElement('div');box.id='vega-seek-feedback';box.style.cssText='position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:2147483647;background:rgba(0,0,0,.78);color:white;padding:18px 26px;border-radius:12px;font:600 24px Arial,sans-serif;pointer-events:none;text-align:center;text-shadow:0 1px 2px #000';(document.body||document.documentElement).appendChild(box);}box.textContent=(delta>0?'+':'')+delta+' seconds';box.style.display='block';clearTimeout(window.__vegaSeekTimer);window.__vegaSeekTimer=setTimeout(function(){box.style.display='none';},1000);}"
            + "var progressSel='.plyr__progress input[type=range],.plyr__progress,[class*=progress-control],[class*=progress-holder],[class*=slider-time],[class*=seekbar],[class*=seek-bar],.dplayer-bar-wrap,[role=slider],input[type=range],[aria-valuenow]';"
            + "var sel='button,[role=button],[role=menuitem],[role=option],[role=menuitemradio],[role=slider],[tabindex],a,input,select,[aria-label],.jw-slider-time,.vjs-progress-holder,.dplayer-bar-wrap';"
            + "function progressControl(){var all=Array.from(root.querySelectorAll('input[type=range],[role=slider],[aria-valuenow],.jw-slider-time,.vjs-progress-holder,.dplayer-bar-wrap,.plyr__progress,[class*=seekbar],[class*=seek-bar],[class*=progress-control],[class*=progress-holder]')).filter(vis);var p=all.find(function(x){return x.matches('input[type=range],[role=slider],[aria-valuenow]');})||all.find(function(x){return /progress|seek|time/.test((x.className||'').toString().toLowerCase());})||null;if(p){if(!p.hasAttribute('tabindex'))p.setAttribute('tabindex','0');p.setAttribute('data-vega-progress-focus','1');}return p;}"
            + "function playButton(){var all=Array.from(root.querySelectorAll(sel)).filter(vis);return all.find(function(x){var t=((x.getAttribute('aria-label')||'')+' '+(x.getAttribute('title')||'')+' '+(x.innerText||'')+' '+(x.className||'')).toLowerCase();return /play|pause/.test(t)&&!/playlist/.test(t);})||null;}"
            + "function focusPlay(){var p=playButton();if(!p)return false;var old=document.activeElement;if(old&&old!==document.body&&old!==v){try{old.blur();}catch(e){}}if(!p.hasAttribute('tabindex'))p.setAttribute('tabindex','0');p.focus();p.classList.add('vega-tv-focused');return true;}"
            + "function wakeControls(){var b=root.getBoundingClientRect(),px=Math.round(b.left+b.width/2),py=Math.round(b.top+b.height/2),target=document.elementFromPoint(px,py)||v;['mousemove','pointermove','mouseover','pointerover'].forEach(function(t){try{target.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,clientX:px,clientY:py,view:window}));}catch(e){}});setTimeout(focusPlay,180);setTimeout(focusPlay,500);}"
            + "var cur=document.activeElement;if(cur&&cur!==document.body&&cur!==v&&!vis(cur)){try{cur.blur();}catch(e){}cur=document.body;}"
            + "var menu=Array.from(root.querySelectorAll('[role=menu],[role=listbox],[data-state=open],[aria-expanded=true]')).some(vis);"
            + "var items=Array.from(root.querySelectorAll(sel)).filter(vis).filter(function(x){return x!==v;});"
            + "if((k==='ArrowUp'||k==='ArrowDown')&&!items.length){wakeControls();return;}if((k==='ArrowLeft'||k==='ArrowRight')&&!items.length){try{var delta=k==='ArrowLeft'?-5:5;v.currentTime=Math.max(0,Math.min(v.duration||Infinity,v.currentTime+delta));showSeekFeedback(delta);}catch(e){}return;}"
            + "function move(d){if(!items.length)return false;var i=items.indexOf(cur),n=-1;if(i<0)n=0;else{var r=cur.getBoundingClientRect(),cx=r.left+r.width/2,cy=r.top+r.height/2,best=1e30;items.forEach(function(x,j){if(j===i)return;var q=x.getBoundingClientRect(),dx=q.left+q.width/2-cx,dy=q.top+q.height/2-cy,p,t;if(d==='ArrowRight'){if(dx<=1)return;p=dx;t=Math.abs(dy);}else if(d==='ArrowLeft'){if(dx>=-1)return;p=-dx;t=Math.abs(dy);}else if(d==='ArrowDown'){if(dy<=1)return;p=dy;t=Math.abs(dx);}else{if(dy>=-1)return;p=-dy;t=Math.abs(dx);}var z=p+2*t;if(z<best){best=z;n=j;}});if(n<0)return false;}items.forEach(function(x){x.classList.remove('vega-tv-focused');});var x=items[n];if(!x.hasAttribute('tabindex'))x.setAttribute('tabindex','0');x.focus();x.classList.add('vega-tv-focused');return true;}"
            + "if(k==='ArrowUp'||k==='ArrowDown'){if(!items.length){wakeControls();return;}var pb=playButton(),pc=progressControl();if(!cur||cur===document.body||cur===v||!vis(cur)){if(pc&&k==='ArrowUp'){pc.focus();pc.classList.add('vega-tv-focused');return;}if(pb){pb.focus();pb.classList.add('vega-tv-focused');return;}}if(cur===pc&&k==='ArrowDown'&&pb){pb.focus();pb.classList.add('vega-tv-focused');return;}if(move(k))return;var ordered=items.slice().sort(function(a,b){var ra=a.getBoundingClientRect(),rb=b.getBoundingClientRect();return ra.top-rb.top||ra.left-rb.left;});var ix=ordered.indexOf(cur);if(ix<0)ix=0;var step=k==='ArrowDown'?1:-1;var nx=Math.max(0,Math.min(ordered.length-1,ix+step));if(ordered[nx]===cur)nx=(ix+step+ordered.length)%ordered.length;var target=ordered[nx];if(target){target.focus();target.classList.add('vega-tv-focused');return;}if(pc&&k==='ArrowUp'){pc.focus();pc.classList.add('vega-tv-focused');return;}}"
            + "else if(k==='ArrowLeft'||k==='ArrowRight'){try{var delta=k==='ArrowLeft'?-5:5;v.currentTime=Math.max(0,Math.min(v.duration||Infinity,v.currentTime+delta));showSeekFeedback(delta);}catch(e){}return;}"
            + "else if(k==='Enter'){var a=document.activeElement,pc=progressControl();if(a&&a!==document.body&&a!==v&&vis(a)){if(a===pc||a.hasAttribute('data-vega-progress-focus')){return;}try{a.click();}catch(e){}return;}var p=playButton();if(p){p.click();return;}if(v.paused)v.play();else v.pause();return;}"
            + "else if(k==='Escape'){var a=document.activeElement;if(a&&a!==document.body&&a!==v){try{a.blur();}catch(e){}}root.querySelectorAll('.vega-tv-focused').forEach(function(x){x.classList.remove('vega-tv-focused');});var b=root.getBoundingClientRect(),px=Math.max(2,Math.min(innerWidth-2,Math.round(b.left+b.width-8))),py=Math.max(2,Math.min(innerHeight-2,Math.round(b.top+8))),target=document.elementFromPoint(px,py)||root;['mousemove','pointermove','mouseover'].forEach(function(t){try{target.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,clientX:px,clientY:py,view:window}));}catch(e){}});['mouseout','mouseleave','pointerout','pointerleave'].forEach(function(t){try{target.dispatchEvent(new MouseEvent(t,{bubbles:true,cancelable:true,clientX:px,clientY:py,view:window}));}catch(e){}});return;}"
            + "else if(k===' '||k==='MediaPlayPause'){if(v.paused)v.play();else v.pause();return;}else if(k==='MediaPlay'){v.play();return;}else if(k==='MediaPause'){v.pause();return;}"
            + "})();";
    }

    private boolean handleRemoteKey(KeyEvent event) {
        int code = event.getKeyCode();
        boolean supported = code == KeyEvent.KEYCODE_DPAD_UP ||
            code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_LEFT ||
            code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_CENTER ||
            code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE ||
            code == KeyEvent.KEYCODE_SPACE;
        if (!supported) return false;
        if (customView == null && !domPlayerFullscreen) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        String key;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: key = "ArrowUp"; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: key = "ArrowDown"; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: key = "ArrowLeft"; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: key = "ArrowRight"; break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: key = "Enter"; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE: key = " "; break;
            case KeyEvent.KEYCODE_MEDIA_PLAY: key = "MediaPlay"; break;
            default: key = "MediaPause"; break;
        }
        if (customView != null) {
            if (webView != null) webView.evaluateJavascript(remoteKeyScript(key), null);
            return true;
        }
        if (webView != null) webView.evaluateJavascript(remoteKeyScript(key), null);
        return true;
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        enterImmersiveMode();
        rootLayout = new FrameLayout(this);
        webView = new WebView(this);
        rootLayout.addView(webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(rootLayout);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.requestFocus();
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        webView.getSettings().setLoadWithOverviewMode(true);
        webView.getSettings().setUseWideViewPort(true);
        webView.getSettings().setUserAgentString(webView.getSettings().getUserAgentString().replace("; wv", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) { callback.onCustomViewHidden(); return; }
                customView = view;
                customViewCallback = callback;
                webView.setVisibility(View.GONE);
                rootLayout.addView(customView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                customView.setFocusable(true);
                customView.setFocusableInTouchMode(true);
                customView.requestFocus();
                enterImmersiveMode();
            }
            @Override public void onHideCustomView() { exitFullscreen(); }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return false; }
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                installTvPlayerMode(view);
            }
        });
        webView.loadUrl("https://vegaplay.im/");
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP && event.getRepeatCount() == 0) {
                if (customView != null || domPlayerFullscreen) {
                    long now = SystemClock.uptimeMillis();
                    boolean isQuickSecondBack = lastBackPressTime > 0L &&
                        now - lastBackPressTime <= DOUBLE_BACK_TIMEOUT_MS;
                    lastBackPressTime = isQuickSecondBack ? 0L : now;
                    if (isQuickSecondBack) {
                        if (customView != null) {
                            exitFullscreen();
                        } else if (webView != null) {
                            webView.evaluateJavascript("(function(){if(document.fullscreenElement&&document.exitFullscreen){document.exitFullscreen();}})()", null);
                        }
                    } else if (webView != null) {
                        webView.evaluateJavascript(remoteKeyScript("Escape"), null);
                    }
                    return true;
                }
                lastBackPressTime = 0L;
                if (webView != null) {
                    webView.evaluateJavascript("(function(){if(document.fullscreenElement&&document.exitFullscreen){document.exitFullscreen();return;}})()", null);
                    if (webView.canGoBack()) webView.goBack();
                }
            }
            return true;
        }
        if (handleRemoteKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enterImmersiveMode();
    }

    @Override protected void onDestroy() {
        if (customView != null) exitFullscreen();
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }
}
