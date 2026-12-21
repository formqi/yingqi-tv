package local.footballroom.tv;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Executor;
import org.json.*;

final class AppUpdates {
    private final Activity host;
    private final Executor io;
    private final boolean mobile;
    private final SharedPreferences prefs;
    private boolean busy;
    private volatile boolean cancelled;
    private YingqiDialog progress;
    private android.widget.ProgressBar bar;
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
                for(int i=0;i<assets.length();i++) {
                    JSONObject asset=assets.getJSONObject(i);
                    if(url.equals(asset.optString("browser_download_url"))) digest=asset.optString("digest");
                }
                String hash=digest;
                String notes=release.optString("body").trim();
                String summary=notes.substring(0,Math.min(300,notes.length()));
                host.runOnUiThread(() -> {
                    busy=false;
                    if(!active()) return;
                    prefs.edit().putLong("lastCheck",System.currentTimeMillis()).apply();
                    if(!updateAvailable(v,version(),notes,buildNumber())) { if(manual) message("当前版本 "+version()+"，暂无更新"); return; }
                    if(!hash.matches("sha256:[a-f0-9]{64}")) { if(manual)message("缺少对应安装包或校验值"); return; }
                    new YingqiDialog.Builder(host).setTitle("映栖台 "+v+" 可更新")
                            .setMessage((summary.isEmpty()?"":summary+"\n\n")+"从 GitHub 下载"+(mobile?"手机":"电视")+"版，校验成功后由系统确认安装。")
                            .setNegativeButton("稍后",null).setPositiveButton("下载更新",(d,w)->download(url,hash,v)).show();
                });
            } catch(Exception e) { host.runOnUiThread(()-> { busy=false; if(manual)message("检查失败，请稍后重试"); }); }
        });
    }

    private void download(String url,String hash,String version) {
        busy=true;
        cancelled=false;
        bar=new android.widget.ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        progress=new YingqiDialog.Builder(host).setTitle("下载映栖台 "+version).setView(bar)
                .setNegativeButton("取消下载",(d,i)->cancelled=true).show();
        progress.setOnCancelListener(d->cancelled=true);
        io.execute(()->{
            File dir=new File(host.getCacheDir(),"updates");
            File apk=new File(dir,"yingqi.apk");
            try {
                if(!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                try(OutputStream out=new java.security.DigestOutputStream(new FileOutputStream(apk),digest)) {
                    fetch(url,new FilterOutputStream(out){
                        long bytes,reported;
                        public void write(byte[] data,int off,int n)throws IOException{
                            if(cancelled||host.isDestroyed())throw new InterruptedIOException();
                            out.write(data,off,n);
                            bytes+=n;
                            if(bytes-reported>=262144){
                                reported=bytes;
                                String title=String.format(Locale.CHINA,"下载映栖台 %s · %.1f MB",version,bytes/1048576.0);
                                host.runOnUiThread(()->{if(progress!=null&&progress.isShowing())progress.setTitle(title);});
                            }
                        }
                    },100*1024*1024);
                }
                StringBuilder actual=new StringBuilder("sha256:");
                for(byte b:digest.digest()) actual.append(String.format(Locale.ROOT,"%02x",b&255));
                if(!hash.contentEquals(actual)) throw new IOException();
                PackageManager pm=host.getPackageManager();
                PackageInfo installed=pm.getPackageInfo(host.getPackageName(),PackageManager.GET_SIGNATURES);
                PackageInfo update=pm.getPackageArchiveInfo(apk.getPath(),PackageManager.GET_SIGNATURES);
                if(update==null || !installed.packageName.equals(update.packageName) || !version.equals(update.versionName)
                        || update.versionCode<=installed.versionCode || installed.signatures==null || installed.signatures.length==0
                        || !Arrays.equals(installed.signatures,update.signatures)) throw new IOException();
                host.runOnUiThread(()->{
                    busy=false;
                    if(progress!=null)progress.dismiss();
                    if(cancelled||host.isDestroyed()||host.isFinishing())return;
                    try {
                        host.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(
                                FileProvider.getUriForFile(host,host.getPackageName()+".updates",apk),
                                "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch(RuntimeException e) { message("无法打开系统安装器，请从 GitHub 手动更新"); }
                });
            } catch(Exception e) {
                apk.delete();
                host.runOnUiThread(()->{ busy=false; if(progress!=null)progress.dismiss(); if(!cancelled&&!host.isDestroyed())message("下载或校验失败，已停止安装"); });
            }
        });
    }
}
