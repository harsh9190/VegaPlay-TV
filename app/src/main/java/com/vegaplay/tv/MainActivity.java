package com.vegaplay.tv;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.CookieManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.content.pm.ActivityInfo;

public class MainActivity extends Activity {
    private WebView webView;
    private FrameLayout rootLayout;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private int originalOrientation;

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
        setRequestedOrientation(originalOrientation);
        webView.requestFocus();
        enterImmersiveMode();
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        enterImmersiveMode();

        rootLayout = new FrameLayout(this);
        webView = new WebView(this);
        rootLayout.addView(webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(rootLayout);

        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.requestFocus(View.FOCUS_DOWN);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setMediaPlaybackRequiresUserGesture(false);
        webView.getSettings().setLoadWithOverviewMode(true);
        webView.getSettings().setUseWideViewPort(true);
        webView.getSettings().setUserAgentString(
            webView.getSettings().getUserAgentString().replace("; wv", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                originalOrientation = getRequestedOrientation();
                customView.setFocusable(true);
                customView.setFocusableInTouchMode(true);
                webView.setVisibility(View.GONE);
                rootLayout.addView(customView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
                // Let the fullscreen view participate in Android's normal focus
                // and key dispatch rather than manually consuming DPAD events.
                customView.requestFocus();
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                enterImmersiveMode();
            }

            @Override public void onHideCustomView() {
                exitFullscreen();
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return false;
            }
        });
        webView.loadUrl("https://vegaplay.im/");
    }

    private boolean handleFullscreenRemoteKey(KeyEvent event) {
        if (customView == null) return false;

        int code = event.getKeyCode();
        boolean supported =
            code == KeyEvent.KEYCODE_DPAD_UP ||
            code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_DPAD_LEFT ||
            code == KeyEvent.KEYCODE_DPAD_RIGHT ||
            code == KeyEvent.KEYCODE_DPAD_CENTER ||
            code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            code == KeyEvent.KEYCODE_MEDIA_PLAY ||
            code == KeyEvent.KEYCODE_MEDIA_PAUSE ||
            code == KeyEvent.KEYCODE_SPACE;

        if (!supported) return false;

        // First give the actual fullscreen view and its focused descendants
        // the original Android key event. This is important for native WebView
        // fullscreen controls, which cannot be focused by JS sent to the hidden
        // WebView alone.
        if (customView.dispatchKeyEvent(event)) return true;

        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;

        // If the fullscreen view did not consume the key, forward it to the page
        // for ordinary HTML5 video elements when the page has no key handler.
        String key = "";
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
            case KeyEvent.KEYCODE_MEDIA_PAUSE: key = "MediaPause"; break;
        }

        String js = "(function(){"
            + "var k=" + org.json.JSONObject.quote(key) + ";"
            + "var sel='button,[role=button],[tabindex],a,input,select,video';"
            + "var all=Array.from(document.querySelectorAll(sel)).filter(function(x){"
            + "var r=x.getBoundingClientRect(),s=getComputedStyle(x);"
            + "return r.width>0&&r.height>0&&s.visibility!=='hidden'&&s.display!=='none'&&!x.disabled;"
            + "});"
            + "var cur=document.activeElement,idx=all.indexOf(cur);"
            + "function move(d){"
            + "if(!all.length)return false;"
            + "var next;"
            + "if(idx<0){next=(d==='ArrowUp'||d==='ArrowLeft')?all.length-1:0;}"
            + "else{"
            + "var a=all[idx].getBoundingClientRect(),ax=a.left+a.width/2,ay=a.top+a.height/2,best=1e20,bi=-1;"
            + "all.forEach(function(el,i){if(i===idx)return;var r=el.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2,dx=x-ax,dy=y-ay,primary,secondary;"
            + "if(d==='ArrowRight'){if(dx<=2)return;primary=dx;secondary=Math.abs(dy);}"
            + "else if(d==='ArrowLeft'){if(dx>=-2)return;primary=-dx;secondary=Math.abs(dy);}"
            + "else if(d==='ArrowDown'){if(dy<=2)return;primary=dy;secondary=Math.abs(dx);}"
            + "else{if(dy>=-2)return;primary=-dy;secondary=Math.abs(dx);}"
            + "var score=primary+secondary*2;if(score<best){best=score;bi=i;}});"
            + "next=bi>=0?bi:(idx+(d==='ArrowLeft'||d==='ArrowUp'?-1:1)+all.length)%all.length;"
            + "}"
            + "all[next].setAttribute('tabindex','0');all[next].focus();all[next].scrollIntoView({block:'nearest',inline:'nearest'});"
            + "all[next].style.outline='3px solid #00a8ff';return true;}"
            + "if(k==='ArrowUp'||k==='ArrowDown'){move(k);return;}"
            + "if((k==='ArrowLeft'||k==='ArrowRight')&&idx>=0){move(k);return;}"
            + "if(k==='Enter'){if(idx>=0){cur.click();return;} }"
            + "var v=document.querySelector('video');"
            + "if(v){if(k==='ArrowLeft')v.currentTime=Math.max(0,v.currentTime-5);"
            + "else if(k==='ArrowRight')v.currentTime=Math.min(v.duration||Infinity,v.currentTime+5);"
            + "else if(k===' '||k==='MediaPlayPause'){if(v.paused)v.play();else v.pause();}"
            + "else if(k==='MediaPlay')v.play();else if(k==='MediaPause')v.pause();}"
            + "})();";
        if (webView != null) webView.evaluateJavascript(js, null);
        return true;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK &&
            event.getAction() == KeyEvent.ACTION_UP) {
            if (customView != null) {
                exitFullscreen();
                return true;
            }
            if (webView != null && webView.canGoBack()) {
                webView.goBack();
                return true;
            }
        }

        if (handleFullscreenRemoteKey(event)) return true;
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
