package local.footballroom.tv;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.Executor;
import org.json.*;

final class AppUpdates {
    private final Activity host;
    private final Executor io;
    private final boolean mobile;
    private final SharedPreferences prefs;
    private boolean busy;
    private UpdateTransfer current;
    private YingqiDialog progress;
    static String releaseVersion(String tag){
        String version=tag.replaceFirst("^(release-|v)","");
        return version.matches("[0-9]{1,6}([.][0-9]{1,6}){1,2}")?version:"";
    }
    private static final String REPO = "formqi/yingqi-tv";

    AppUpdates(Activity host,Executor io,boolean mobile) {
        this.host=host; this.io=io; this.mobile=mobile;
        prefs=host.getPreferences(Context.MODE_PRIVATE);
    }

    static boolean newer(String remote,String current) {
        if (!remote.matches("[0-9]{1,6}([.][0-9]{1,6}){1,2}") || !current.matches("[0-9.]+")) return false;
        String[] a=remote.split("[.]"), b=current.split("[.]");
        for (int i=0;i<3;i++) {
            int diff=(i<a.length?Integer.parseInt(a[i]):0)-(i<b.length?Integer.parseInt(b[i]):0);
            if (diff!=0) return diff>0;
        }
        return false;
    }

    static boolean updateAvailable(String remote,String local,String notes,int build){
        if(!remote.equals(local))return newer(remote,local);
        java.util.regex.Matcher marker=java.util.regex.Pattern.compile("(?m)^构建号 +([1-9][0-9]{0,8}) *\\r?$").matcher(notes);
        return build>0 && marker.find() && Integer.parseInt(marker.group(1))>build;
    }

    private int buildNumber(){
        try {return host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionCode;}
        catch(PackageManager.NameNotFoundException e){return 0;}
    }

    String version() {
        try { return host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionName; }
        catch (PackageManager.NameNotFoundException e) { return ""; }
    }

    private boolean active() { return !host.isFinishing() && !host.isDestroyed() && host.hasWindowFocus(); }
    private void message(String message) { UiFeedback.show(host,message,4200); }

    private static void fetch(String url,OutputStream out,int limit) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            c.setConnectTimeout(9000); c.setReadTimeout(18000);
            c.setRequestProperty("User-Agent","Yingqi-Android");
            if (c.getResponseCode()!=200 || !"https".equals(c.getURL().getProtocol())) throw new IOException();
            try(InputStream in=c.getInputStream()) {
                byte[] buf=new byte[32768];
                for(int n;(n=in.read(buf))!=-1;) {
                    limit-=n;
                    if(limit<0 || Thread.currentThread().isInterrupted()) throw new IOException();
                    out.write(buf,0,n);
                }
            }
        } finally { c.disconnect(); }
    }

    void check(boolean manual) {
        if (busy) { if(manual) message("已经在检查或下载更新"); return; }
        if (!manual && System.currentTimeMillis()-prefs.getLong("lastCheck",0)<86400000L) return;
        busy=true;
        if(manual) message("正在检查 GitHub 发布版本");
        io.execute(() -> {
            try {
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                fetch("https://api.github.com/repos/"+REPO+"/releases/latest",body,1048576);
                JSONObject release=new JSONObject(body.toString("UTF-8"));
                String tag=release.getString("tag_name");
                String v=releaseVersion(tag);
                if(v.isEmpty())throw new IOException();
                String file="yingqi-android-"+(mobile?"mobile":"tv")+"-"+v+".apk";
                String url="https://github.com/"+REPO+"/releases/download/"+tag+"/"+file;
                JSONArray assets=release.getJSONArray("assets");
                String digest="";
                long length=0;
                for(int i=0;i<assets.length();i++) {
                    JSONObject asset=assets.getJSONObject(i);
                    if(url.equals(asset.optString("browser_download_url"))){digest=asset.optString("digest");length=asset.optLong("size");}
                }
                String hash=digest;
                long size=length;
                String notes=release.optString("body").trim();
                String summary=notes.substring(0,Math.min(300,notes.length()));
                host.runOnUiThread(() -> {
                    busy=false;
                    if(!active()) return;
                    prefs.edit().putLong("lastCheck",System.currentTimeMillis()).apply();
                    if(!updateAvailable(v,version(),notes,buildNumber())) { if(manual) message("当前版本 "+version()+"，暂无更新"); return; }
                    if(!hash.matches("sha256:[a-f0-9]{64}")||size<=0||size>UpdateTransfer.MAX) {
                        if(manual)message("安装包大小或校验信息无效"); return;
                    }
                    File partial=new File(host.getCacheDir(),"updates/"+hash.substring(7)+".part");
                    new YingqiDialog.Builder(host).setTitle("映栖台 "+v+" 可更新")
                            .setMessage((summary.isEmpty()?"":summary+"\n\n")+"从 GitHub 下载"+(mobile?"手机":"电视")+"版，校验成功后由系统确认安装。")
                            .setNegativeButton("稍后",null).setPositiveButton(partial.length()>0?"继续下载":"下载更新",(d,w)->download(url,hash,v,size)).show();
                });
            } catch(Exception e) { host.runOnUiThread(()-> { busy=false; if(manual)message("检查失败，请稍后重试"); }); }
        });
    }

    void close(){
        if(current!=null)current.pause();
        if(progress!=null)progress.dismiss();
    }

    private void download(String url,String hash,String version,long size) {
        if(busy||host.isDestroyed()||host.isFinishing())return;
        busy=true;
        UpdateTransfer task=new UpdateTransfer(size,u->(HttpURLConnection)u.openConnection());
        current=task;
        progress=new YingqiDialog.Builder(host).setTitle("下载映栖台 "+version)
                .setView(new UpdateMeter(host,task))
                .setNegativeButton("暂停下载",(d,i)->task.pause()).show();
        progress.setOnCancelListener(d->task.pause());
        io.execute(()->{
            File dir=new File(host.getCacheDir(),"updates");
            File apk;
            try{
                apk=task.download(dir,url,hash);
            }catch(Exception failure){
                host.runOnUiThread(()->{
                    if(!finish(task))return;
                    new YingqiDialog.Builder(host).setTitle("下载未完成")
                        .setMessage("请检查网络或存储空间。重试时会优先续传，校验不通过的文件会重新下载。")
                        .setNegativeButton("稍后",null)
                        .setPositiveButton("重试",(d,w)->download(url,hash,version,size)).show();
                });
                return;
            }
            try {
                PackageManager pm=host.getPackageManager();
                PackageInfo installed=pm.getPackageInfo(host.getPackageName(),PackageManager.GET_SIGNATURES);
                PackageInfo update=pm.getPackageArchiveInfo(apk.getPath(),PackageManager.GET_SIGNATURES);
                if(update==null || !installed.packageName.equals(update.packageName) || !version.equals(update.versionName)
                        || update.versionCode<=installed.versionCode || installed.signatures==null || installed.signatures.length==0
                        || !Arrays.equals(installed.signatures,update.signatures)) throw new IOException();
                host.runOnUiThread(()->{
                    if(!finish(task))return;
                    try {
                        host.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(
                                FileProvider.getUriForFile(host,host.getPackageName()+".updates",apk),
                                "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch(RuntimeException e) { message("无法打开系统安装器，请从 GitHub 手动更新"); }
                });
            } catch(Exception e) {
                apk.delete();
                host.runOnUiThread(()->{
                    if(finish(task))message("安装包版本或签名不匹配，已停止安装");
                });
            }
        });
    }

    private boolean finish(UpdateTransfer task){
        if(task!=current)return false;
        busy=false;
        current=null;
        if(progress!=null)progress.dismiss();
        progress=null;
        if(host.isDestroyed()||host.isFinishing())return false;
        if(task.paused){message("已暂停，可在「检查更新」中继续下载");return false;}
        return true;
    }
}
