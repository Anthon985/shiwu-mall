package cn.shiwu.mall;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.view.View;
import android.webkit.*;
import android.graphics.Bitmap;

// The same local workspace and server-side role checks as on desktop.
public final class WorkspaceActivity extends Ui {
    private static final int PICK_IMAGE=80;
    private WebView browser;
    private ValueCallback<Uri[]> imageSelection;
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        var top=add(root,inset(row(),12,5));
        add(top,tap(icon("返回",INK),this::finish),44,44,0);
        flex(top,center(title("商家工作台")));
        add(top,link("刷新",()->browser.reload()),50,44,0);
        browser=add(root,new WebView(this),FULL,0,1);
        var config=browser.getSettings();
        config.setAllowFileAccess(false);
        config.setAllowContentAccess(false);
        config.setJavaScriptEnabled(true);
        config.setDomStorageEnabled(true);
        browser.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
                finishImageSelection(null);
                imageSelection=callback;
                var picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("image/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/jpeg","image/png","image/webp"});
                try{startActivityForResult(picker,PICK_IMAGE);}
                catch(ActivityNotFoundException unavailable){
                    finishImageSelection(null);
                    toast("设备没有可用的图片选择器");
                }
                return true;
            }
        });
        var workspace=Uri.parse(BuildConfig.API.replaceFirst("/api/$","/"));
        browser.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){
                var target=r.getUrl();
                return !BuildConfig.PUBLIC_ACCESS || !workspace.getScheme().equals(target.getScheme())
                    || !workspace.getEncodedAuthority().equals(target.getEncodedAuthority());
            }
            @Override public void onPageStarted(WebView w,String url,Bitmap favicon){progress.setVisibility(View.VISIBLE);}
            @Override public void onPageFinished(WebView w,String url){progress.setVisibility(View.GONE);}
        });
        browser.loadUrl(workspace.toString());
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_IMAGE)return;
        Uri uri=result==RESULT_OK&&data!=null?data.getData():null;
        if(uri==null||!"content".equals(uri.getScheme())||
            checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)!=PackageManager.PERMISSION_GRANTED){
            finishImageSelection(null);
        }else finishImageSelection(new Uri[]{uri});
    }
    private void finishImageSelection(Uri[] result){
        var callback=imageSelection;
        imageSelection=null;
        if(callback!=null)callback.onReceiveValue(result);
    }
    @Override protected void onDestroy(){
        finishImageSelection(null);
        root.removeView(browser);browser.destroy();super.onDestroy();
    }
}
