package br.com.lucas.pcremote;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.pm.ActivityInfo;
import android.net.Uri;
import android.security.keystore.*;
import android.util.Base64;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.regex.*;

public class MainActivity extends Activity {
    private String PC="",RELAY="",computerName="Meu computador";
    private AppUpdates updates;
    private static String endpoint(String value){if(!value.matches("http://[0-9.]+:(8770|8765)"))throw new IllegalArgumentException("Use o endereço Tailscale com a porta indicada.");try{URI uri=new URI(value);String[] octets=uri.getHost().split("\\.");if(octets.length!=4)throw new Exception();int a=Integer.parseInt(octets[0]),b=Integer.parseInt(octets[1]);for(String octet:octets)if(Integer.parseInt(octet)>255)throw new Exception();if(a!=100||b<64||b>127)throw new Exception();return value;}catch(Exception e){throw new IllegalArgumentException("O endereço precisa pertencer à sua rede Tailscale.");}}
    private void connections(){PC=getPreferences(0).getString("pc_address",ConnectionDefaults.PC);RELAY=getPreferences(0).getString("relay_address",ConnectionDefaults.RELAY);computerName=getPreferences(0).getString("computer_name",ConnectionDefaults.NAME);if(!PC.isEmpty()&&!RELAY.isEmpty())getPreferences(0).edit().putString("pc_address",PC).putString("relay_address",RELAY).putString("computer_name",computerName).apply();}
    private void connectionDialog(){LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(dp(20),0,dp(20),0);EditText pc=new EditText(this),relay=new EditText(this),name=new EditText(this);pc.setHint("PC: http://100.x.x.x:8770");pc.setText(PC);relay.setHint("Notebook: http://100.x.x.x:8765");relay.setText(RELAY);name.setHint("Nome do computador");name.setText(computerName);fields.addView(name);fields.addView(pc);fields.addView(relay);new AlertDialog.Builder(this).setTitle("Seus endereços Tailscale").setView(fields).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",(d,w)->{try{String p=endpoint(pc.getText().toString().trim()),r=endpoint(relay.getText().toString().trim());if(!p.endsWith(":8770")||!r.endsWith(":8765"))throw new IllegalArgumentException("PC usa porta 8770; notebook usa 8765.");boolean changed=!p.equals(PC);PC=p;RELAY=r;computerName=name.getText().toString().trim();if(computerName.isEmpty())computerName="Meu computador";getPreferences(0).edit().putString("pc_address",PC).putString("relay_address",RELAY).putString("computer_name",computerName).apply();if(changed){token="";getPreferences(0).edit().remove("iv").remove("credential").apply();}home();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();}
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView pcState, relayState, message;
    private Button screenButton;
    private WebView screen;
    private LinearLayout screenHeader;
    private boolean immersive=false;
    private boolean light=false;
    private int BG,CARD,INK,MUTED,VIOLET,MINT;
    private void palette(){light=getPreferences(0).getString("appearance","dark").equals("light");BG=Color.parseColor(light?"#F3F4FA":"#0A0F1C");CARD=Color.parseColor(light?"#FFFFFF":"#151D2F");INK=Color.parseColor(light?"#192139":"#F1F4FF");MUTED=Color.parseColor(light?"#626F89":"#94A1BC");VIOLET=Color.parseColor(light?"#7052CC":"#B9A8FF");MINT=Color.parseColor(light?"#14775A":"#7EEEC2");getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);}
    private void theme(String mode){getPreferences(0).edit().putString("appearance",mode).apply();palette();home();}
    private volatile String token="";
    private boolean refreshing=false, visible=false, opening=false;
    private final Runnable poll=new Runnable(){ public void run(){ if(visible&&screen==null){refresh();handler.postDelayed(this,10000);} }};
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state);connections();updates=new AppUpdates(this,value->{if(message!=null)message.setText(value);});palette();getWindow().getDecorView().setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);try{token=loadToken();}catch(Exception e){getPreferences(0).edit().remove("iv").remove("credential").apply();}home();}
    @Override public void onResume(){super.onResume();if(updates!=null)updates.onResume();visible=true;handler.removeCallbacks(poll);handler.post(poll);}
    @Override public void onPause(){super.onPause();visible=false;handler.removeCallbacks(poll);if(screen!=null)closeScreen();}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);io.shutdownNow();if(updates!=null)updates.close();super.onDestroy();}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(INK);v.setFontFeatureSettings("kern");v.setPadding(0,dp(5),0,dp(5));return v;}
    private TextView label(String value,int size,int color,boolean bold){TextView v=text(value,size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    private Button button(LinearLayout parent,String title,Runnable action){return actionButton(parent,title,CARD,INK,action);}
    private Button actionButton(LinearLayout parent,String title,int color,int ink,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(15);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(ink);b.setBackground(shape(color,16));b.setBackgroundTintList(null);b.setMinHeight(dp(54));b.setPadding(dp(14),dp(12),dp(14),dp(12));b.setStateListAnimator(null);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(56));lp.topMargin=dp(10);parent.addView(b,lp);b.setOnClickListener(v->action.run());return b;}
    private LinearLayout card(LinearLayout parent){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(20),dp(17),dp(20),dp(19));v.setBackground(shape(CARD,24));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(18);parent.addView(v,lp);return v;}
    private void home(){
        LinearLayout outer=new LinearLayout(this);outer.setOrientation(1);outer.setGravity(Gravity.CENTER_HORIZONTAL);outer.setBackgroundColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setFillViewport(true);LinearLayout column=new LinearLayout(this);column.setOrientation(1);column.setPadding(dp(24),dp(22),dp(24),dp(30));int width=Math.min(getResources().getDisplayMetrics().widthPixels,dp(680));scroll.addView(column,new ScrollView.LayoutParams(-1,-2));outer.addView(scroll,new LinearLayout.LayoutParams(width,-1));setContentView(outer);
        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this);logo.setImageResource(getResources().getIdentifier("icon","drawable",getPackageName()));logo.setBackground(shape(BG,18));brand.addView(logo,new LinearLayout.LayoutParams(dp(54),dp(54)));
        LinearLayout names=new LinearLayout(this);names.setOrientation(1);names.setPadding(dp(14),0,0,0);names.addView(label("Órbita",30,INK,true));names.addView(label("SEU PC, POR PERTO",10,MUTED,true));brand.addView(names);column.addView(brand);
        column.addView(label("Seu espaço. De qualquer lugar.",16,MUTED,false));
        LinearLayout connection=card(column);connection.addView(label("MEU COMPUTADOR",11,VIOLET,true));connection.addView(label(computerName,27,INK,true));
        pcState=label("●  PC: verificando…",14,MUTED,false);relayState=label("Notebook: verificando…",12,MUTED,false);connection.addView(pcState);connection.addView(relayState);
        screenButton=actionButton(connection,"↗  Acessar minha tela",VIOLET,BG,()->openScreen());screenButton.setEnabled(false);
        actionButton(connection,"Ligar ou acordar",(light?Color.rgb(225,246,237):Color.rgb(35,58,57)),MINT,()->busy(()->wake()));
        LinearLayout power=card(column);power.addView(label("ENERGIA",11,MUTED,true));
        LinearLayout row=new LinearLayout(this);row.setOrientation(0);power.addView(row);
        String[] titles={"☾  Suspender","↻  Reiniciar","Desligar"};String[] actions={"suspender","reiniciar","desligar"};
        for(int i=0;i<3;i++){final String action=actions[i];LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=dp(7);row.addView(cell,lp);Button bt=actionButton(cell,titles[i],(light?Color.rgb(241,243,250):Color.rgb(29,39,61)),i==2?(light?Color.rgb(176,48,70):Color.rgb(255,168,177)):INK,()->confirm(action,action.equals("suspender")?"Suspender o PC? A conexão será encerrada.":(action.equals("reiniciar")?"Reiniciar":"Desligar")+" o PC? Salve seus arquivos antes de continuar."));bt.setTextSize(12);bt.setPadding(dp(3),0,dp(3),0);}
        LinearLayout settings=card(column);settings.addView(label("SEUS DISPOSITIVOS",11,MUTED,true));
        settings.addView(label("Aparência",15,INK,true));
        LinearLayout themeRow=new LinearLayout(this);settings.addView(themeRow);for(String mode:new String[]{"light","dark"}){LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(mode.equals("dark"))lp.leftMargin=dp(8);themeRow.addView(cell,lp);boolean selected=light==mode.equals("light");actionButton(cell,(mode.equals("light")?"☀  Claro":"☾  Escuro")+(selected?"  ✓":""),selected?VIOLET:(light?Color.rgb(241,243,250):Color.rgb(29,39,61)),selected?BG:INK,()->theme(mode));}
        button(settings,"Verificar atualizações",()->updates.check());button(settings,"Configurar conexão",()->connectionDialog());button(settings,"Parear este aparelho",()->pairDialog());button(settings,"Atualizar conexão",()->refresh());
        TextView forget=label("Remover este pareamento",12,MUTED,false);forget.setPadding(0,dp(18),0,dp(8));forget.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Remover aparelho?").setMessage("Você poderá parear novamente com um código do PC.").setNegativeButton("Cancelar",null).setPositiveButton("Remover",(d,w)->{token="";getPreferences(0).edit().remove("iv").remove("credential").apply();refresh();}).show());settings.addView(forget);
        message=label("Deixe o Tailscale conectado e o notebook ligado para acordar seu PC.",13,MUTED,false);message.setPadding(dp(4),dp(20),dp(4),dp(12));column.addView(message);column.addView(label("ÓRBITA  /  ACESSO PESSOAL",10,VIOLET,true));refresh();
    }
    private interface Work {String run() throws Exception;}
    private void busy(Work job){io.execute(()->{try{String result=job.run();runOnUiThread(()->{if(message!=null)message.setText(result);refresh();});}catch(Exception e){runOnUiThread(()->{if(message!=null)message.setText(error(e));});}});}
    private String error(Exception e){if(e instanceof SocketTimeoutException||e instanceof ConnectException||e instanceof NoRouteToHostException)return "Sem resposta. Confira o Tailscale e se o aparelho está ligado.";return e.getMessage()==null?"Não foi possível concluir a operação.":e.getMessage();}
    private static class Reply{int status;String body,version;}
    private Reply request(String base,String path,String method,String body,boolean auth)throws Exception{
        if(base.isEmpty())throw new IOException("Configure os endereços do PC e do notebook.");endpoint(base);HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection();c.setConnectTimeout(2500);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);c.setRequestMethod(method);
        if(auth&&!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
        try{if(body!=null){byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);c.setRequestProperty("Content-Type",base.equals(RELAY)?"application/x-www-form-urlencoded":"application/json");try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
            Reply r=new Reply();r.status=c.getResponseCode();r.version=c.getHeaderField("X-AcordarPC-Version");InputStream input=r.status<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(input!=null)try(InputStream in=input){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("Resposta inválida.");out.write(b,0,n);}}r.body=out.toString("UTF-8");return r;
        }finally{c.disconnect();}
    }
    private JSONObject api(String path,String method,JSONObject body)throws Exception{Reply r=request(PC,path,method,body==null?null:body.toString(),true);if(r.status!=200)throw new IOException(r.body.length()>0?r.body:"PC respondeu com erro "+r.status);return new JSONObject(r.body);}
    private void refresh(){if(refreshing||screen!=null||pcState==null)return;refreshing=true;io.execute(()->{
        String p="PC: sem resposta — desligado ou sem conexão",n="Notebook: sem resposta";boolean ready=false;
        try{Reply r=request(PC,"/status","GET",null,true);if(r.status==200){JSONObject j=new JSONObject(r.body);p="PC: ligado"+(j.optBoolean("dryRun")?" · modo de teste":"");ready=j.optBoolean("screen");if(!ready)p+=" · tela indisponível";}else if(r.status==401||r.status==403)p="PC: acessível — pareie este aparelho";else p="PC: agente respondeu com erro "+r.status;}catch(Exception ignored){}
        try{Reply r=request(RELAY,"/","GET",null,false);n=r.status==200&&"3".equals(r.version)?"Notebook: pronto para acordar o PC":r.status==403?"Notebook: aparelho sem autorização":"Notebook: respondeu com erro "+r.status;}catch(Exception ignored){}
        final String fp=p,fn=n;final boolean fr=ready;runOnUiThread(()->{refreshing=false;if(screen==null){pcState.setText("●  "+fp);pcState.setTextColor(fp.startsWith("PC: ligado")?MINT:MUTED);relayState.setText(fn);screenButton.setEnabled(fr);screenButton.setAlpha(fr?1f:.45f);}});
    });}
    private String wake()throws Exception{Reply page=request(RELAY,"/","GET",null,false);if(page.status!=200||!"3".equals(page.version))throw new IOException("Notebook indisponível ou aparelho não autorizado no botão de despertar.");Matcher m=Pattern.compile("name='nonce' value='([a-f0-9]{64})'").matcher(page.body);if(!m.find())throw new IOException("O botão do notebook retornou uma resposta inesperada.");Reply r=request(RELAY,"/acordar","POST","nonce="+m.group(1),false);if(r.status!=200)throw new IOException(r.status==429?"Aguarde três segundos para acordar novamente.":"O notebook recusou o comando. Confira a autorização deste aparelho.");return "O notebook enviou o comando. Aguarde o PC responder; isso pode levar um minuto.";}
    private void confirm(String action,String prompt){new AlertDialog.Builder(this).setTitle("Confirmar energia").setMessage(prompt).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->busy(()->api("/action","POST",new JSONObject().put("action",action).put("confirm",true)).getString("message"))).show();}
    private void pairDialog(){EditText code=new EditText(this);code.setHint("Código de 10 números");code.setInputType(2);code.setSingleLine(true);new AlertDialog.Builder(this).setTitle("Parear com o PC").setMessage("No PC, abra Parear-aparelho.cmd. Digite o código mostrado. Ele vale por dez minutos e autoriza um aparelho da sua conta Tailscale.").setView(code).setNegativeButton("Cancelar",null).setPositiveButton("Parear",(d,w)->busy(()->{String value=code.getText().toString().trim();if(!value.matches("[0-9]{10}"))throw new IOException("Digite os dez números do código.");JSONObject result=api("/pair","POST",new JSONObject().put("code",value).put("name",Build.MANUFACTURER+" "+Build.MODEL));String newToken=result.getString("token");saveToken(newToken);token=newToken;return "Aparelho pareado com o PC.";})).show();}
    private void openScreen(){if(opening||screen!=null)return;opening=true;io.execute(()->{try{JSONObject session=api("/ticket","POST",new JSONObject());runOnUiThread(()->{opening=false;if(visible&&!isFinishing())showScreen(session);});}catch(Exception e){runOnUiThread(()->{opening=false;if(message!=null)message.setText(error(e));});}});}
    private void showScreen(JSONObject session){
        try{session.put("theme",light?"light":"dark");session.put("endpoint",PC.replace("http://","ws://"));}catch(JSONException ignored){}
        screen=new WebView(this);screen.setBackgroundColor(BG);WebSettings s=screen.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);s.setCacheMode(WebSettings.LOAD_NO_CACHE);screen.setKeepScreenOn(true);screen.addJavascriptInterface(new DisplayControls(),"OrbitaDisplay");setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        screen.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!"https".equals(u.getScheme())||!"appassets.androidplatform.net".equals(u.getHost()))return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));String p=u.getPath();if(p==null||p.contains(".."))return null;try{String mime=p.endsWith(".js")?"text/javascript":p.endsWith(".css")?"text/css":"text/html";return new WebResourceResponse(mime,"UTF-8",asset(p.substring(1)));}catch(IOException e){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}}
            @Override public void onPageFinished(WebView v,String url){if(url.equals("https://appassets.androidplatform.net/screen.html"))v.evaluateJavascript("window.connectPC("+session.toString()+")",null);}
        });
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BG);
        screenHeader=new LinearLayout(this);screenHeader.setGravity(Gravity.CENTER_VERTICAL);screenHeader.setPadding(dp(12),0,dp(12),0);
        TextView back=label("‹  Órbita",17,INK,true);back.setPadding(dp(8),0,dp(18),0);back.setGravity(Gravity.CENTER_VERTICAL);back.setOnClickListener(v->closeScreen());screenHeader.addView(back,new LinearLayout.LayoutParams(-2,-1));
        TextView caption=label("SESSÃO REMOTA",10,MUTED,true);caption.setGravity(Gravity.CENTER_VERTICAL);screenHeader.addView(caption,new LinearLayout.LayoutParams(0,-1,1));
        root.addView(screenHeader,new LinearLayout.LayoutParams(-1,dp(40)));root.addView(screen,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);screen.loadUrl("https://appassets.androidplatform.net/screen.html");
    }
    public class DisplayControls {
        @JavascriptInterface public void reconnect(){io.execute(()->{try{JSONObject session=api("/ticket","POST",new JSONObject());session.put("theme",light?"light":"dark");session.put("endpoint",PC.replace("http://","ws://"));runOnUiThread(()->{if(screen!=null&&visible)screen.evaluateJavascript("window.connectPC("+session.toString()+")",null);});}catch(Exception e){String result=JSONObject.quote(error(e));runOnUiThread(()->{if(screen!=null)screen.evaluateJavascript("window.retryFailed("+result+")",null);});}});}
        @JavascriptInterface public void fullscreen(boolean value){runOnUiThread(()->displayImmersive(value));}
        @JavascriptInterface public void rotate(){runOnUiThread(()->{boolean wide=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;setRequestedOrientation(wide?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);});}
    }
    private void displayImmersive(boolean value){immersive=value;if(screenHeader!=null)screenHeader.setVisibility(value?View.GONE:View.VISIBLE);getWindow().getDecorView().setSystemUiVisibility(value?(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION):(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));if(screen!=null)screen.evaluateJavascript("window.setFullscreenState&&window.setFullscreenState("+value+")",null);}
    private InputStream asset(String path)throws IOException{if(!path.equals("screen.html"))return getAssets().open(path);try(InputStream input=getAssets().open(path)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[4096];int n;while((n=input.read(bytes))!=-1)out.write(bytes,0,n);String html=out.toString("UTF-8").replace("__PC_WS_ORIGIN__",endpoint(PC).replace("http://","ws://"));return new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8));}}
    private void closeScreen(){if(screen!=null){displayImmersive(false);screen.removeJavascriptInterface("OrbitaDisplay");screen.loadUrl("about:blank");screen.destroy();screen=null;screenHeader=null;setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);home();handler.removeCallbacks(poll);if(visible)handler.postDelayed(poll,10000);}}
    @Override public void onBackPressed(){if(screen!=null){if(immersive)displayImmersive(false);else closeScreen();}else super.onBackPressed();}
    private javax.crypto.SecretKey key()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias("pc-remote")){KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder("pc-remote",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();}return (javax.crypto.SecretKey)ks.getKey("pc-remote",null);}
    private void saveToken(String value)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());getPreferences(0).edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).putString("credential",Base64.encodeToString(c.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP)).commit();}
    private String loadToken()throws Exception{String v=getPreferences(0).getString("credential","");if(v.isEmpty())return "";Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(getPreferences(0).getString("iv",""),Base64.NO_WRAP)));return new String(c.doFinal(Base64.decode(v,Base64.NO_WRAP)),StandardCharsets.UTF_8);}
}
