package cn.local.squadpilot;

import android.app.*;
import android.content.Intent;
import android.content.pm.*;
import android.net.Uri;
import android.provider.Settings;
import android.widget.*;
import androidx.core.content.FileProvider;
import cn.local.squadpilot.UpdateTransfer.Asset;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.*;

final class AppUpdates {
    private static final String REPO="xudd2025-collab/SquadPilot";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    private final Activity app;
    private final TextView button;
    private final PackageInfo installed;
    final String current;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean active,busy,manual,permission;
    private volatile boolean cancelled;
    private Dialog dialog;
    private Release pending;
    private File ready;
    private record Release(String version,Asset apk,Asset gzip,String notes){}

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
    private void show(Dialog d){
        dialog=d;
        d.setOnDismissListener(ignored->{
            if(dialog!=d)return;
            dialog=null;
            if(pending!=null){
                Release release=pending;
                pending=null;
                checked(release);
            }
        });
        d.show();
    }
    void showCurrent(){
        if(dialog!=null)return;
        StringBuilder notes=new StringBuilder();
        try(var reader=new BufferedReader(new InputStreamReader(app.getAssets().open("release.md"),StandardCharsets.UTF_8))){
            for(String line;(line=reader.readLine())!=null;)notes.append(line).append('\n');
        }catch(IOException ignored){}
        show(UpdateDialog.create(app,current,current,notes.toString(),"",null));
    }
    void check(boolean byUser){
        if(dialog!=null)return;
        if(busy){manual|=byUser;return;}
        if(ready!=null){install();return;}
        busy=true;manual=byUser;
        button.setText("检查中…");
        worker.execute(()->{
            try(var transfer=new UpdateTransfer(()->cancelled)){
                Release release=transfer.latest(API,json->parse(new JSONObject(json)));
                app.runOnUiThread(()->checked(release));
                return;
            }catch(IOException ignored){}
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
        Asset apk=null,gzip=null;
        for(int i=0;i<assets.length();i++){
            JSONObject asset=assets.getJSONObject(i);
            String link=asset.optString("browser_download_url");
            if(!url.equals(link)&&!(url+".gz").equals(link))continue;
            long size=asset.optLong("size",0);
            if(size<4||size>UpdateTransfer.MAX_APK)continue;
            String digest=asset.isNull("digest")?"":asset.optString("digest");
            try{
                Asset item=new Asset(link,(int)size,digest);
                if(url.equals(link))apk=item;
                else gzip=item;
            }catch(IllegalArgumentException ignored){}
        }
        if(apk==null)throw new IOException();
        if(gzip!=null&&(gzip.size()>=apk.size()||gzip.digest().isEmpty()||apk.digest().isEmpty()))gzip=null;
        return new Release(version,apk,gzip,json.optString("body",""));
    }
    private void checked(Release release){
        busy=false;
        if(app.isDestroyed()||app.isFinishing())return;
        button.setText("检查更新");
        if(!active)return;
        if(release==null){if(manual)toast("检查更新失败，请检查网络后重试");return;}
        if(!UpdateVersion.newer(release.version,current)){if(manual)toast("已是最新版本 "+current);return;}
        if(dialog!=null){pending=release;return;}
        String size=String.format(Locale.CHINA,"完整包 %.1f MB",release.apk.size()/1048576.0);
        if(release.gzip!=null)size+=String.format(Locale.CHINA,"  ·  压缩包 %.1f MB",release.gzip.size()/1048576.0);
        show(UpdateDialog.create(app,current,release.version,release.notes,size,()->download(release)));
    }
    private void progress(AlertDialog dialog,Release release,int bytes,int size,int rate){
        boolean packed=release.gzip!=null&&size==release.gzip.size();
        String mode=packed?"压缩下载":size<release.apk.size()?"增量下载":"完整下载";
        String speed=rate>=1048576?String.format(Locale.CHINA,"%.1f MB/s",rate/1048576.0):rate/1024+" KB/s";
        String message=bytes==size?(packed?"正在校验并解压安装包…":"正在校验安装包…"):
            bytes==0?"正在准备"+mode+"…":
            String.format(Locale.CHINA,"%s %d%%  ·  %s\n%.1f / %.1f MB",mode,
                bytes*100L/size,speed,bytes/1048576.0,size/1048576.0);
        app.runOnUiThread(()->{if(dialog.isShowing())dialog.setMessage(message);});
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
            .setMessage("正在测试下载速度，选择线路…")
            .setNegativeButton("取消",(d,w)->cancelled=true).create();
        progress.setOnCancelListener(d->cancelled=true);
        show(progress);
        worker.execute(()->{
            File dir=new File(app.getCacheDir(),"updates");
            File[] stale=dir.listFiles();
            if(stale!=null)for(File file:stale)
                if(file.getName().startsWith("release-")&&file.lastModified()<System.currentTimeMillis()-86400000L)
                    file.delete();
            File apk=null;
            try(var transfer=new UpdateTransfer(()->cancelled)){
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
                apk=File.createTempFile("release-", ".apk",dir);
                File base=new File(app.getApplicationInfo().sourceDir);
                if(transfer.download(release.apk,release.gzip,base,apk,
                        (bytes,total,rate)->progress(progress,release,bytes,total,rate),
                        file->valid(file,release.version))){
                    File verified=apk;
                    app.runOnUiThread(()->finished(progress,verified));
                    return;
                }
            }catch(IOException|RuntimeException ignored){}
            if(apk!=null)apk.delete();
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
