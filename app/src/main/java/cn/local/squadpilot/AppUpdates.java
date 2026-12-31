package cn.local.squadpilot;

import android.app.*;
import android.content.Intent;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.concurrent.*;

final class AppUpdates {
    private static final String REPO="xudd2025-collab/SquadPilot";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    private static final String[] ROUTES={"https://gh-proxy.com/",""};
    private final Activity app;
    private final TextView button;
    private final PackageInfo installed;
    final String current;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean active,busy,manual,permission;
    private volatile boolean cancelled;
    private AlertDialog dialog;
    private File ready;
    private record Release(String version,String url){}

    @SuppressWarnings("deprecation")
    AppUpdates(Activity app,TextView button){
        this.app=app;
        this.button=button;
        try{
            installed=app.getPackageManager().getPackageInfo(app.getPackageName(),PackageManager.GET_SIGNATURES);
        }catch(PackageManager.NameNotFoundException e){throw new IllegalStateException(e);}
        current=installed.versionName;
    }
    void start(){
        active=true;
        if(permission){
            permission=false;
            if(app.getPackageManager().canRequestPackageInstalls())install();
            else {discard();toast("未允许安装，可稍后手动更新");}
        }else if(ready!=null)install();
        else if(dialog==null&&!busy)check(false);
    }
    void stop(){active=false;}
    private void discard(){
        if(ready!=null)ready.delete();
        ready=null;
    }
    void close(){
        cancelled=true;
        discard();
        worker.shutdownNow();
        if(dialog!=null)dialog.dismiss();
    }
    private void toast(String message){Toast.makeText(app,message,Toast.LENGTH_LONG).show();}
    private void show(AlertDialog d){
        dialog=d;
        d.setOnDismissListener(ignored->{if(dialog==d)dialog=null;});
        d.show();
    }
    void check(boolean byUser){
        if(dialog!=null)return;
        if(busy){manual|=byUser;return;}
        if(ready!=null){install();return;}
        busy=true;manual=byUser;
        button.setText("检查中…");
        worker.execute(()->{
            for(String route:ROUTES){
                if(cancelled)return;
                try{
                    var out=new ByteArrayOutputStream();
                    fetch(route+API,out,512*1024,null);
                    Release release=parse(new JSONObject(out.toString("UTF-8")));
                    app.runOnUiThread(()->checked(release));
                    return;
                }catch(Exception ignored){}
            }
            app.runOnUiThread(()->checked(null));
        });
    }
    private Release parse(JSONObject json)throws Exception{
        String tag=json.getString("tag_name");
        if(json.getBoolean("draft")||json.getBoolean("prerelease")||!tag.matches("v[0-9]{1,9}(\\.[0-9]{1,9}){1,3}"))
            throw new IOException();
        String version=tag.substring(1);
        String url="https://github.com/"+REPO+"/releases/download/"+tag+"/SquadPilot-"+version+".apk";
        JSONArray assets=json.getJSONArray("assets");
        for(int i=0;i<assets.length();i++)
            if(url.equals(assets.getJSONObject(i).getString("browser_download_url")))return new Release(version,url);
        throw new IOException();
    }
    private void checked(Release release){
        busy=false;
        if(app.isDestroyed()||app.isFinishing())return;
        button.setText("检查更新");
        if(!active)return;
        if(release==null){if(manual)toast("检查更新失败，请检查网络后重试");return;}
        if(!UpdateVersion.newer(release.version,current)){if(manual)toast("已是最新版本 "+current);return;}
        show(new AlertDialog.Builder(app).setTitle("发现新版本 "+release.version)
            .setMessage("当前版本 "+current+"\n将通过加速线路下载，校验通过后由系统确认安装。")
            .setNegativeButton("取消",null)
            .setPositiveButton("现在更新",(d,w)->download(release)).create());
    }
    private void fetch(String url,OutputStream out,int limit,AlertDialog progress)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try{
            c.setConnectTimeout(5500);c.setReadTimeout(limit>1000000?15000:6000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent","SquadPilot-Updater");
            if(c.getResponseCode()!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException();
            try(InputStream in=c.getInputStream()){
                byte[] buffer=new byte[32768];
                int received=0,total=c.getContentLength();
                long last=0;
                for(int n;(n=in.read(buffer))!=-1;){
                    if(cancelled||(limit-=n)<0)throw new IOException();
                    out.write(buffer,0,n);
                    received+=n;
                    long now=android.os.SystemClock.elapsedRealtime();
                    if(progress!=null&&now-last>=400){
                        last=now;
                        String line=url.startsWith(ROUTES[0])?"加速下载":"直连下载";
                        String size=String.format(java.util.Locale.CHINA,"%.1f",received/1048576.0);
                        if(total>0)size+=String.format(java.util.Locale.CHINA," / %.1f",total/1048576.0);
                        String text=line+"  "+size+" MB";
                        app.runOnUiThread(()->{if(progress.isShowing())progress.setMessage(text);});
                    }
                }
            }
        }finally{c.disconnect();}
    }
    @SuppressWarnings("deprecation")
    private boolean valid(File apk,String version){
        PackageInfo p=app.getPackageManager().getPackageArchiveInfo(apk.getPath(),PackageManager.GET_SIGNATURES);
        return p!=null&&installed.packageName.equals(p.packageName)&&version.equals(p.versionName)
            &&p.versionCode>installed.versionCode&&installed.signatures!=null&&installed.signatures.length>0
            &&Arrays.equals(installed.signatures,p.signatures);
    }
    private void download(Release release){
        busy=true;cancelled=false;
        AlertDialog progress=new AlertDialog.Builder(app).setTitle("正在下载 "+release.version)
            .setMessage("下载完成后将校验安装包，请稍候。")
            .setNegativeButton("取消",(d,w)->cancelled=true).create();
        progress.setOnCancelListener(d->cancelled=true);
        show(progress);
        worker.execute(()->{
            File dir=new File(app.getCacheDir(),"updates");
            File[] stale=dir.listFiles();
            if(stale!=null)for(File file:stale)
                if(file.getName().startsWith("release-")&&file.lastModified()<System.currentTimeMillis()-86400000L)
                    file.delete();
            for(String route:ROUTES){
                if(cancelled)break;
                File apk=null;
                try{
                    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
                    apk=File.createTempFile("release-", ".apk",dir);
                    try(var out=new FileOutputStream(apk)){fetch(route+release.url,out,200*1024*1024,progress);}
                    if(!cancelled&&valid(apk,release.version)){
                        File verified=apk;
                        app.runOnUiThread(()->finished(progress,verified));
                        return;
                    }
                }catch(Exception ignored){}
                if(apk!=null)apk.delete();
            }
            app.runOnUiThread(()->finished(progress,null));
        });
    }
    private void finished(AlertDialog progress,File apk){
        busy=false;
        if(cancelled||app.isDestroyed()||app.isFinishing()){
            if(apk!=null)apk.delete();
            cancelled=false;
            return;
        }
        progress.dismiss();
        ready=apk;
        if(!active)return;
        if(ready==null)toast("下载或签名校验失败，请稍后重试");
        else install();
    }
    private void install(){
        try{
            if(!app.getPackageManager().canRequestPackageInstalls()){
                permission=true;
                app.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+app.getPackageName())));
                return;
            }
            Uri uri=FileProvider.getUriForFile(app,app.getPackageName()+".updates",ready);
            app.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            ready=null;
        }catch(RuntimeException e){permission=false;discard();toast("无法打开安装页面，请检查系统安装权限");}
    }
}
