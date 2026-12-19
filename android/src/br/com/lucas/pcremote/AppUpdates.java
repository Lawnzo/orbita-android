package br.com.lucas.pcremote;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Public HTTPS updates. No account token or personal connection settings leave the device. */
final class AppUpdates {
    static final String REPO="Lawnzo/orbita-android";
    static final String RELEASE_PREFIX="https://github.com/"+REPO+"/releases/download/";
    private final Activity host;
    private final Consumer<String> status;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean busy=false,waitingPermission=false;
    private final File apk;
    AppUpdates(Activity host,Consumer<String> status){this.host=host;this.status=status;apk=new File(host.getCacheDir(),"orbita-update.apk");}
    private void ui(Runnable task){host.runOnUiThread(()->{if(!host.isFinishing()&&!host.isDestroyed())task.run();});}
    private void note(String text){ui(()->status.accept(text));}
    void close(){worker.shutdownNow();}
    static boolean releaseUrl(String value){try{URL u=new URL(value);return value.startsWith(RELEASE_PREFIX)&&u.getUserInfo()==null&&u.getPort()==-1&&u.getQuery()==null&&u.getRef()==null&&u.getPath().split("/").length==7;}catch(Exception e){return false;}}
    private static boolean trusted(URL url){return "https".equals(url.getProtocol())&&url.getUserInfo()==null&&url.getPort()==-1&&Arrays.asList("api.github.com","github.com","release-assets.githubusercontent.com","objects.githubusercontent.com").contains(url.getHost());}
    private HttpsURLConnection open(String address)throws Exception{
        URL url=new URL(address);
        for(int hop=0;hop<6;hop++){
            if(!trusted(url))throw new IOException("Destino de atualização recusado.");
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(20000);c.setRequestProperty("User-Agent","Orbita-Android");c.setRequestProperty("Accept","application/vnd.github+json");int code=c.getResponseCode();
            if(code==301||code==302||code==303||code==307||code==308){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("Download sem destino.");url=new URL(url,location);continue;}
            if(code!=200){c.disconnect();throw new IOException(code==404?"Nenhuma atualização publicada ainda.":code==403||code==429?"O GitHub limitou a consulta. Tente novamente mais tarde.":"Não foi possível consultar a atualização ("+code+").");}return c;
        }throw new IOException("Redirecionamentos demais no download.");
    }
    private JSONObject json(String url)throws Exception{HttpsURLConnection c=open(url);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>524288)throw new IOException("Metadados de atualização muito grandes.");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}finally{c.disconnect();}}
    static String asset(JSONObject release,String name)throws Exception{JSONArray assets=release.getJSONArray("assets");for(int i=0;i<assets.length();i++){JSONObject entry=assets.getJSONObject(i);if(name.equals(entry.optString("name"))){String url=entry.getString("browser_download_url");if(!releaseUrl(url)||!url.endsWith("/"+name))throw new IOException("Arquivo fora da versão oficial.");return url;}}throw new IOException("A versão publicada está incompleta.");}
    private int installedVersion()throws Exception{return host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionCode;}
    void check(){if(busy)return;busy=true;status.accept("Consultando atualizações no GitHub…");worker.execute(()->{try{
        JSONObject release=json("https://api.github.com/repos/"+REPO+"/releases/latest");if(release.optBoolean("draft")||release.optBoolean("prerelease"))throw new IOException("A versão ainda está em teste.");
        JSONObject meta=json(asset(release,"update.json"));int version=meta.getInt("versionCode");String name=meta.getString("versionName"),hash=meta.getString("sha256").toLowerCase(Locale.ROOT),url=asset(release,"Orbita.apk");
        if(!hash.matches("[0-9a-f]{64}")||name.length()>32)throw new IOException("Metadados de atualização inválidos.");
        ui(()->{busy=false;if(version<=safeVersion()){status.accept("Você já está na versão mais recente da Órbita.");return;}new AlertDialog.Builder(host).setTitle("Órbita "+name+" disponível").setMessage("Baixar a atualização oficial? Seu pareamento será mantido. O Android pedirá confirmação para instalar.").setNegativeButton("Agora não",null).setPositiveButton("Baixar e atualizar",(d,w)->download(url,hash,version)).show();});
    }catch(Exception e){note("Atualização: "+friendly(e));ui(()->busy=false);}});}
    private int safeVersion(){try{return installedVersion();}catch(Exception e){return Integer.MAX_VALUE;}}
    private String friendly(Exception e){return e instanceof SocketTimeoutException?"a conexão demorou demais. Tente novamente.":e.getMessage()==null?"não foi possível concluir.":e.getMessage();}
    private void download(String url,String hash,int version){if(busy)return;busy=true;status.accept("Baixando a atualização…");worker.execute(()->{File partial=new File(host.getCacheDir(),"orbita-update.part");try{
        HttpsURLConnection c=open(url);MessageDigest digest=MessageDigest.getInstance("SHA-256");long count=0,lastNotice=0;try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(partial)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Download cancelado.");count+=n;if(count>64L*1024*1024)throw new IOException("Atualização maior que o limite permitido.");out.write(b,0,n);digest.update(b,0,n);if(count-lastNotice>262144){lastNotice=count;note("Baixando atualização · "+(count/1024)+" KB");}}}finally{c.disconnect();}
        StringBuilder actual=new StringBuilder();for(byte value:digest.digest())actual.append(String.format(Locale.ROOT,"%02x",value&255));if(!hash.equals(actual.toString()))throw new IOException("O arquivo baixado não corresponde à versão publicada.");
        verifyPackage(partial,version);if(apk.exists()&&!apk.delete())throw new IOException("Não foi possível substituir o download anterior.");if(!partial.renameTo(apk))throw new IOException("Não foi possível finalizar o download.");ui(()->{busy=false;install();});
    }catch(Exception e){partial.delete();note("Atualização: "+friendly(e));ui(()->busy=false);}});}
    private void verifyPackage(File file,int version)throws Exception{
        PackageManager pm=host.getPackageManager();PackageInfo candidate=pm.getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNATURES),current=pm.getPackageInfo(host.getPackageName(),PackageManager.GET_SIGNATURES);
        if(candidate==null||!host.getPackageName().equals(candidate.packageName)||candidate.versionCode!=version||candidate.versionCode<=current.versionCode||candidate.signatures==null||!Arrays.equals(candidate.signatures,current.signatures))throw new IOException("Atualização recusada: versão, aplicativo ou assinatura diferente.");
    }
    private void install(){if(!apk.isFile())return;if(!host.getPackageManager().canRequestPackageInstalls()){new AlertDialog.Builder(host).setTitle("Permitir atualização da Órbita").setMessage("O Android precisa autorizar a Órbita a abrir o instalador. Ative a permissão para este aplicativo e volte.").setNegativeButton("Cancelar",null).setPositiveButton("Abrir configuração",(d,w)->{waitingPermission=true;host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+host.getPackageName())));}).show();return;}
        try{Uri uri=Uri.parse("content://"+host.getPackageName()+".updates/orbita-update.apk");Intent install=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);install.setClipData(ClipData.newRawUri("Atualização Órbita",uri));host.startActivity(install);status.accept("Confirme a atualização na janela do Android.");}catch(Exception e){status.accept("Não foi possível abrir o instalador do Android.");}}
    void onResume(){if(waitingPermission){waitingPermission=false;if(host.getPackageManager().canRequestPackageInstalls())install();}}
}
