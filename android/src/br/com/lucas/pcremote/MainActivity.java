package br.com.lucas.pcremote;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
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
    private String powerFailureSeen="";
    private static String endpoint(String value){if(!value.matches("http://[0-9.]+:(8770|8765)"))throw new IllegalArgumentException("Use o endereço Tailscale com a porta indicada.");try{URI uri=new URI(value);String[] octets=uri.getHost().split("\\.");if(octets.length!=4)throw new Exception();int a=Integer.parseInt(octets[0]),b=Integer.parseInt(octets[1]);for(String octet:octets)if(Integer.parseInt(octet)>255)throw new Exception();if(a!=100||b<64||b>127)throw new Exception();return value;}catch(Exception e){throw new IllegalArgumentException("O endereço precisa pertencer à sua rede Tailscale.");}}
    private void connections(){PC=getPreferences(0).getString("pc_address",ConnectionDefaults.PC);RELAY=getPreferences(0).getString("relay_address",ConnectionDefaults.RELAY);computerName=getPreferences(0).getString("computer_name",ConnectionDefaults.NAME);if(!PC.isEmpty()&&!RELAY.isEmpty())getPreferences(0).edit().putString("pc_address",PC).putString("relay_address",RELAY).putString("computer_name",computerName).apply();}
    private void connectionDialog(){LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(dp(20),0,dp(20),0);EditText pc=new EditText(this),relay=new EditText(this),name=new EditText(this);pc.setHint("PC: http://100.x.x.x:8770");pc.setText(PC);relay.setHint("Notebook: http://100.x.x.x:8765");relay.setText(RELAY);name.setHint("Nome do computador");name.setText(computerName);fields.addView(name);fields.addView(pc);fields.addView(relay);new AlertDialog.Builder(this).setTitle("Seus endereços Tailscale").setView(fields).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",(d,w)->{try{String p=endpoint(pc.getText().toString().trim()),r=endpoint(relay.getText().toString().trim());if(!p.endsWith(":8770")||!r.endsWith(":8765"))throw new IllegalArgumentException("PC usa porta 8770; notebook usa 8765.");boolean changed=!p.equals(PC);PC=p;RELAY=r;computerName=name.getText().toString().trim();if(computerName.isEmpty())computerName="Meu computador";getPreferences(0).edit().putString("pc_address",PC).putString("relay_address",RELAY).putString("computer_name",computerName).apply();if(changed){token="";getPreferences(0).edit().remove("iv").remove("credential").apply();}home();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();}
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView pcState, relayState, message;
    private Button screenButton;
    private final java.util.List<Button> powerButtons=new java.util.ArrayList<>();
    private TextView powerHint;
    private boolean pcAuthenticated=false;
    private WebView screen;
    private JSONObject currentSession;
    private String screenAsset="";
    private LinearLayout screenHeader;
    private boolean immersive=false;
    private int previousOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private boolean closingScreen=false,wakePending=false,powerPending=false;
    private Button wakeButton;

    private boolean light=false;
    private int BG,CARD,INK,MUTED,VIOLET,MINT;
    private void palette(){light=getPreferences(0).getString("appearance","dark").equals("light");BG=Color.parseColor(light?"#F3F4FA":"#0A0F1C");CARD=Color.parseColor(light?"#FFFFFF":"#151D2F");INK=Color.parseColor(light?"#192139":"#F1F4FF");MUTED=Color.parseColor(light?"#626F89":"#94A1BC");VIOLET=Color.parseColor(light?"#7052CC":"#B9A8FF");MINT=Color.parseColor(light?"#14775A":"#7EEEC2");getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);}
    private void theme(String mode){getPreferences(0).edit().putString("appearance",mode).apply();palette();home();}
    private volatile String token="";
    private boolean refreshing=false, visible=false, opening=false;
    private final Runnable poll=new Runnable(){ public void run(){ if(visible&&screen==null){refresh();handler.postDelayed(this,10000);} }};
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state);if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);connections();updates=new AppUpdates(this,value->{if(message!=null)message.setText(value);});palette();getWindow().getDecorView().setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(immersive?0:insets.getSystemWindowInsetLeft(),immersive?0:insets.getSystemWindowInsetTop(),immersive?0:insets.getSystemWindowInsetRight(),immersive?0:insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);try{token=loadToken();}catch(Exception e){getPreferences(0).edit().remove("iv").remove("credential").apply();}home();}
    @Override public void onResume(){super.onResume();if(updates!=null)updates.onResume();visible=true;if(screen!=null){screen.onResume();screen.evaluateJavascript("window.resumeSession&&window.resumeSession()",null);applyScreenBars();}handler.removeCallbacks(poll);handler.post(poll);}
    @Override public void onPause(){super.onPause();visible=false;handler.removeCallbacks(poll);if(screen!=null){screen.evaluateJavascript("window.pauseSession&&window.pauseSession()",null);screen.onPause();}}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);if(screen!=null){screen.removeJavascriptInterface("OrbitaDisplay");screen.stopLoading();screen.destroy();screen=null;}io.shutdownNow();if(updates!=null)updates.close();super.onDestroy();}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(INK);v.setFontFeatureSettings("kern");v.setPadding(0,dp(5),0,dp(5));return v;}
    private TextView label(String value,int size,int color,boolean bold){TextView v=text(value,size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    private Button button(LinearLayout parent,String title,Runnable action){return actionButton(parent,title,CARD,INK,action);}
    private Button actionButton(LinearLayout parent,String title,int color,int ink,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(15);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(ink);b.setBackground(shape(color,16));b.setBackgroundTintList(null);b.setMinHeight(dp(54));b.setPadding(dp(14),dp(12),dp(14),dp(12));b.setStateListAnimator(null);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(56));lp.topMargin=dp(10);parent.addView(b,lp);b.setOnClickListener(v->action.run());return b;}
    private LinearLayout card(LinearLayout parent){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(20),dp(17),dp(20),dp(19));v.setBackground(shape(CARD,24));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(18);parent.addView(v,lp);return v;}
    private LinearLayout drawer(LinearLayout parent,String title,String key){
        LinearLayout box=card(parent);box.setPadding(dp(16),dp(6),dp(16),dp(12));
        boolean expanded=getPreferences(0).getBoolean(key,false);
        Button toggle=actionButton(box,title+(expanded?"  ▴":"  ▾"),CARD,INK,()->{});toggle.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);toggle.setContentDescription(title+(expanded?", expandido":", recolhido"));
        LinearLayout body=new LinearLayout(this);body.setOrientation(1);body.setVisibility(expanded?View.VISIBLE:View.GONE);box.addView(body);
        toggle.setOnClickListener(v->{boolean open=body.getVisibility()!=View.VISIBLE;body.setVisibility(open?View.VISIBLE:View.GONE);toggle.setText(title+(open?"  ▴":"  ▾"));toggle.setContentDescription(title+(open?", expandido":", recolhido"));getPreferences(0).edit().putBoolean(key,open).apply();});return body;
    }
    private void home(){
        powerButtons.clear();
        LinearLayout outer=new LinearLayout(this);outer.setOrientation(1);outer.setGravity(Gravity.START);outer.setBackgroundColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setFillViewport(true);LinearLayout column=new LinearLayout(this);column.setOrientation(1);column.setPadding(dp(24),dp(20),dp(24),dp(28));int width=Math.min(getResources().getDisplayMetrics().widthPixels,dp(680));scroll.addView(column,new ScrollView.LayoutParams(-1,-2));outer.addView(scroll,new LinearLayout.LayoutParams(width,-1));setContentView(outer);
        LinearLayout brand=new LinearLayout(this);brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(this);logo.setImageResource(getResources().getIdentifier("icon","drawable",getPackageName()));brand.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout names=new LinearLayout(this);names.setOrientation(1);names.setPadding(dp(14),0,0,0);names.addView(label("Órbita",29,INK,true));names.addView(label("SEU PC, POR PERTO",10,MUTED,true));brand.addView(names);column.addView(brand);
        column.addView(label("Seu espaço. De qualquer lugar.",15,MUTED,false));
        LinearLayout connection=card(column);connection.addView(label("MEU COMPUTADOR",11,VIOLET,true));connection.addView(label(computerName,26,INK,true));
        pcState=label("●  PC: verificando…",14,MUTED,false);relayState=label("Notebook: verificando…",12,MUTED,false);connection.addView(pcState);connection.addView(relayState);
        message=label("Deixe o Tailscale conectado nos seus aparelhos.",13,MUTED,false);message.setPadding(0,dp(8),0,dp(6));connection.addView(message);
        screenButton=actionButton(connection,"↗  Acessar minha tela",VIOLET,BG,()->openScreen());screenButton.setEnabled(false);
        wakeButton=actionButton(connection,"Ligar ou acordar",(light?Color.rgb(225,246,237):Color.rgb(35,58,57)),MINT,()->wakePc());wakeButton.setEnabled(!wakePending);
        LinearLayout power=card(column);power.addView(label("ENERGIA",11,MUTED,true));LinearLayout row=new LinearLayout(this);power.addView(row);
        String[] titles={"☾  Suspender","↻  Reiniciar","Desligar"};String[] actions={"suspender","reiniciar","desligar"};
        for(int i=0;i<3;i++){final String action=actions[i];LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=dp(7);row.addView(cell,lp);Button bt=actionButton(cell,titles[i],(light?Color.rgb(241,243,250):Color.rgb(29,39,61)),i==2?(light?Color.rgb(176,48,70):Color.rgb(255,168,177)):INK,()->confirm(action,action.equals("suspender")?"Suspender o PC? A conexão será encerrada.":(action.equals("reiniciar")?"Reiniciar":"Desligar")+" o PC? Salve seus arquivos antes de continuar."));bt.setTextSize(12);bt.setPadding(dp(3),0,dp(3),0);powerButtons.add(bt);bt.setEnabled(pcAuthenticated&&!powerPending);bt.setAlpha(pcAuthenticated?1f:.45f);}
        powerHint=label(pcAuthenticated?"Os pedidos de energia exigem confirmação.":"Conecte e pareie este aparelho para usar os controles de energia.",12,MUTED,false);power.addView(powerHint);
        LinearLayout devices=drawer(column,"Conexões","drawer_connections");button(devices,"Configurar conexão",()->connectionDialog());button(devices,"Parear este aparelho",()->pairDialog());button(devices,"Atualizar conexão",()->refresh());
        button(devices,"Remover este pareamento",()->new AlertDialog.Builder(this).setTitle("Remover aparelho?").setMessage("Você poderá parear novamente com um código do PC.").setNegativeButton("Cancelar",null).setPositiveButton("Remover",(d,w)->{token="";getPreferences(0).edit().remove("iv").remove("credential").apply();refresh();}).show());
        LinearLayout settings=drawer(column,"Ajustes","drawer_settings");settings.addView(label("Aparência",15,INK,true));LinearLayout themeRow=new LinearLayout(this);settings.addView(themeRow);
        for(String mode:new String[]{"light","dark"}){LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(mode.equals("dark"))lp.leftMargin=dp(8);themeRow.addView(cell,lp);boolean selected=light==mode.equals("light");actionButton(cell,(mode.equals("light")?"☀  Claro":"☾  Escuro")+(selected?"  ✓":""),selected?VIOLET:(light?Color.rgb(241,243,250):Color.rgb(29,39,61)),selected?BG:INK,()->theme(mode));}
        button(settings,"Transmissão de tela",()->new AlertDialog.Builder(this).setTitle("Modo de transmissão").setSingleChoiceItems(new String[]{"Vídeo acelerado (recomendado)","Compatibilidade"},getPreferences(0).getString("stream_mode","auto").equals("vnc")?1:0,(dialog,index)->{getPreferences(0).edit().putString("stream_mode",index==0?"auto":"vnc").apply();dialog.dismiss();Toast.makeText(this,"Modo salvo para a próxima conexão.",Toast.LENGTH_SHORT).show();}).setNegativeButton("Cancelar",null).show());button(settings,"Verificar atualizações",()->updates.check());settings.addView(label("Conexão privada pelo Tailscale. O notebook deve ficar ligado e conectado ao PC pelo cabo.",12,MUTED,false));
        column.addView(label("ÓRBITA  /  ACESSO PESSOAL",10,VIOLET,true));refresh();
    }
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);if(screen==null&&!closingScreen)home();else if(screen!=null){applyScreenBars();screen.requestLayout();}}
    private interface Work {String run() throws Exception;}
    private void busy(Work job){io.execute(()->{try{String result=job.run();runOnUiThread(()->{if(message!=null)message.setText(result);refresh();});}catch(Exception e){runOnUiThread(()->{if(message!=null)message.setText(error(e));});}});}
    private String error(Exception e){if(e instanceof SocketTimeoutException||e instanceof ConnectException||e instanceof NoRouteToHostException)return "Sem resposta. Confira o Tailscale e se o aparelho está ligado.";return e.getMessage()==null?"Não foi possível concluir a operação.":e.getMessage();}
    private static class Reply{int status;String body,version;}
    private Reply request(String base,String path,String method,String body,boolean auth)throws Exception{
        if(base.isEmpty())throw new IOException("Configure os endereços do PC e do notebook.");endpoint(base);HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection();c.setConnectTimeout(base.equals(RELAY)?8000:4000);c.setReadTimeout(base.equals(RELAY)?10000:path.equals("/pair")?18000:7000);c.setInstanceFollowRedirects(false);c.setRequestMethod(method);
        if(auth&&!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);
        try{if(body!=null){byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);c.setRequestProperty("Content-Type",base.equals(RELAY)?"application/x-www-form-urlencoded":"application/json");try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
            Reply r=new Reply();r.status=c.getResponseCode();r.version=c.getHeaderField("X-AcordarPC-Version");InputStream input=r.status<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();if(input!=null)try(InputStream in=input){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("Resposta inválida.");out.write(b,0,n);}}r.body=out.toString("UTF-8");return r;
        }finally{c.disconnect();}
    }
    private JSONObject api(String path,String method,JSONObject body)throws Exception{Reply r=request(PC,path,method,body==null?null:body.toString(),true);if(r.status!=200)throw new IOException(r.body.length()>0?r.body:"PC respondeu com erro "+r.status);return new JSONObject(r.body);}
    private void refresh(){
        if(refreshing||screen!=null||pcState==null)return;refreshing=true;
        java.util.concurrent.atomic.AtomicInteger remaining=new java.util.concurrent.atomic.AtomicInteger(2);
        io.execute(()->{String state="PC: sem resposta — desligado ou sem conexão",failure="",failureId="";boolean authenticated=false,ready=false;
            try{Reply reply=request(PC,"/status","GET",null,true);if(reply.status==200){authenticated=true;JSONObject data=new JSONObject(reply.body);state="PC: ligado"+(data.optBoolean("dryRun")?" · modo de teste":"");ready=data.optBoolean("screen");if(!ready)state+=" · tela indisponível";JSONObject operation=data.optJSONObject("lastPower");if(operation!=null&&"failed".equals(operation.optString("state"))){failure=operation.optString("message","O Windows recusou o pedido de energia.");failureId=operation.optString("id");}}else if(reply.status==401||reply.status==403)state="PC: acessível — pareie este aparelho";else state="PC: agente respondeu com erro "+reply.status;}catch(Exception ignored){}
            final String label=state,problem=failure,id=failureId;final boolean auth=authenticated,screenReady=ready;
            runOnUiThread(()->{pcAuthenticated=auth;if(screen==null){pcState.setText("●  "+label);pcState.setTextColor(auth?MINT:MUTED);screenButton.setEnabled(screenReady);screenButton.setAlpha(screenReady?1f:.45f);for(Button button:powerButtons){button.setEnabled(auth&&!powerPending);button.setAlpha(auth?1f:.45f);}if(powerHint!=null)powerHint.setText(auth?"Os pedidos de energia exigem confirmação.":"Conecte e pareie este aparelho para usar os controles de energia.");if(!problem.isEmpty()&&!powerFailureSeen.equals(id)){powerFailureSeen=id;message.setText(problem);Toast.makeText(this,problem,Toast.LENGTH_LONG).show();}}if(remaining.decrementAndGet()==0)refreshing=false;});
        });
        io.execute(()->{String state="Notebook: sem resposta";try{Reply reply=request(RELAY,"/","GET",null,false);state=reply.status==200&&"3".equals(reply.version)?"Notebook: pronto para acordar o PC":reply.status==403?"Notebook: aparelho sem autorização":"Notebook: respondeu com erro "+reply.status;}catch(Exception ignored){}final String label=state;runOnUiThread(()->{if(screen==null)relayState.setText(label);if(remaining.decrementAndGet()==0)refreshing=false;});});
    }
    private Reply relayPage()throws Exception{Exception last=null;for(int attempt=0;attempt<2;attempt++){try{return request(RELAY,"/","GET",null,false);}catch(SocketTimeoutException|ConnectException|NoRouteToHostException e){last=e;if(attempt==0)Thread.sleep(500);}}throw last;}
    private void wakePc(){if(wakePending)return;wakePending=true;wakeButton.setEnabled(false);message.setText("Conectando ao notebook para acordar o PC…");io.execute(()->{String result;try{result=wake();}catch(Exception e){result=error(e);}String note=result;runOnUiThread(()->{wakePending=false;if(wakeButton!=null)wakeButton.setEnabled(true);if(message!=null)message.setText(note);Toast.makeText(this,note,Toast.LENGTH_LONG).show();refresh();});});}
    private String wake()throws Exception{
        Reply page=relayPage();if(page.status==403)throw new IOException("Este aparelho não está autorizado no notebook. Autorize o celular no intermediário.");if(page.status!=200||!"3".equals(page.version))throw new IOException("Notebook indisponível. Confira se está ligado, com o Tailscale conectado.");Matcher m=Pattern.compile("name='nonce' value='([a-f0-9]{64})'").matcher(page.body);if(!m.find())throw new IOException("O botão do notebook retornou uma resposta inesperada.");Reply r;
        try{r=request(RELAY,"/acordar","POST","nonce="+m.group(1),false);}catch(SocketTimeoutException e){throw new IOException("O envio não foi confirmado. Aguarde e atualize a conexão antes de tentar novamente.");}
        if(r.status==429)return "O notebook já recebeu um comando recentemente. Aguarde o PC responder.";if(r.status==403)throw new IOException("O notebook recusou este aparelho. Confira sua autorização no intermediário.");if(r.status!=200)throw new IOException("O notebook recusou o comando ("+r.status+").");return "Comando enviado pelo notebook. Aguarde o PC acordar e atualizar o estado.";
    }
    private void confirm(String action,String prompt){if(powerPending)return;if(!pcAuthenticated){Toast.makeText(this,"Conecte e pareie este aparelho com o PC primeiro.",Toast.LENGTH_LONG).show();return;}new AlertDialog.Builder(this).setTitle("Confirmar energia").setMessage(prompt).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->{if(powerPending)return;powerPending=true;for(Button button:powerButtons)button.setEnabled(false);message.setText("Enviando pedido para "+action+"…");io.execute(()->{try{JSONObject reply=api("/action","POST",new JSONObject().put("action",action).put("confirm",true));String note=reply.getString("message");runOnUiThread(()->{powerPending=false;message.setText(note);Toast.makeText(this,note,Toast.LENGTH_LONG).show();refresh();});}catch(Exception e){String note=error(e);runOnUiThread(()->{powerPending=false;refresh();message.setText(note);new AlertDialog.Builder(this).setTitle("Comando não confirmado").setMessage(note).setPositiveButton("Entendi",null).show();});}});}).show();}
    private void pairDialog(){EditText code=new EditText(this);code.setHint("Código de 10 números");code.setInputType(2);code.setSingleLine(true);new AlertDialog.Builder(this).setTitle("Parear com o PC").setMessage("No PC, abra Parear-aparelho.cmd. Digite o código mostrado. Ele vale por dez minutos e autoriza um aparelho da sua conta Tailscale.").setView(code).setNegativeButton("Cancelar",null).setPositiveButton("Parear",(d,w)->busy(()->{String value=code.getText().toString().trim();if(!value.matches("[0-9]{10}"))throw new IOException("Digite os dez números do código.");JSONObject result=api("/pair","POST",new JSONObject().put("code",value).put("name",Build.MANUFACTURER+" "+Build.MODEL));String newToken=result.getString("token");saveToken(newToken);token=newToken;return "Aparelho pareado com o PC.";})).show();}
    private void openScreen(){if(opening||screen!=null)return;opening=true;io.execute(()->{try{JSONObject session=screenTicket();runOnUiThread(()->{opening=false;if(visible&&!isFinishing())showScreen(session);});}catch(Exception e){runOnUiThread(()->{opening=false;if(message!=null)message.setText(error(e));});}});}
    private JSONObject screenTicket()throws Exception{return api("/ticket","POST",new JSONObject().put("mode",getPreferences(0).getString("stream_mode","auto")).put("profile",getPreferences(0).getString("stream_profile","balanced")));}
    private void enrichSession(JSONObject session){try{session.put("theme",light?"light":"dark");session.put("endpoint",PC.replace("http://","ws://"));}catch(JSONException ignored){}}
    private String sessionAsset(JSONObject session){return "video".equals(session.optString("renderer"))?"screen.html":"screen-vnc.html";}
    private void deliverSession(JSONObject session){if(screen==null)return;enrichSession(session);currentSession=session;String next=sessionAsset(session);if(!next.equals(screenAsset)){screenAsset=next;screen.loadUrl("https://appassets.androidplatform.net/"+screenAsset);}else screen.evaluateJavascript("window.connectPC("+session.toString()+")",null);}
    private void showScreen(JSONObject session){
        handler.removeCallbacks(poll);
        enrichSession(session);currentSession=session;screenAsset=sessionAsset(session);
        if((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)WebView.setWebContentsDebuggingEnabled(true);
        screen=new WebView(this);screen.setBackgroundColor(BG);WebSettings s=screen.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);s.setCacheMode(WebSettings.LOAD_NO_CACHE);screen.setKeepScreenOn(true);screen.setLayerType(View.LAYER_TYPE_HARDWARE,null);screen.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT,true);screen.addJavascriptInterface(new DisplayControls(),"OrbitaDisplay");previousOrientation=getRequestedOrientation();
        screen.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!"https".equals(u.getScheme())||!"appassets.androidplatform.net".equals(u.getHost()))return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));String p=u.getPath();if(p==null||p.contains(".."))return null;try{String mime=p.endsWith(".js")?"text/javascript":p.endsWith(".css")?"text/css":"text/html";return new WebResourceResponse(mime,"UTF-8",asset(p.substring(1)));}catch(IOException e){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}}
            @Override public void onPageFinished(WebView v,String url){if(v==screen&&url.equals("https://appassets.androidplatform.net/"+screenAsset)&&currentSession!=null)v.evaluateJavascript("window.connectPC("+currentSession.toString()+")",null);}
        });
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BG);
        screenHeader=new LinearLayout(this);screenHeader.setGravity(Gravity.CENTER_VERTICAL);screenHeader.setPadding(dp(12),0,dp(12),0);
        TextView back=label("‹  Órbita",17,INK,true);back.setPadding(dp(8),0,dp(18),0);back.setGravity(Gravity.CENTER_VERTICAL);back.setOnClickListener(v->closeScreen());screenHeader.addView(back,new LinearLayout.LayoutParams(-2,-1));
        TextView caption=label("SESSÃO REMOTA",10,MUTED,true);caption.setGravity(Gravity.CENTER_VERTICAL);screenHeader.addView(caption,new LinearLayout.LayoutParams(0,-1,1));
        root.addView(screenHeader,new LinearLayout.LayoutParams(-1,dp(40)));root.addView(screen,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);screen.loadUrl("https://appassets.androidplatform.net/"+screenAsset);applyScreenBars();
    }
    public class DisplayControls {
        @JavascriptInterface public void reconnect(){if(screen==null||isFinishing())return;io.execute(()->{try{JSONObject session=screenTicket();runOnUiThread(()->{if(screen!=null&&visible)deliverSession(session);});}catch(Exception e){String result=JSONObject.quote(error(e));runOnUiThread(()->{if(screen!=null)screen.evaluateJavascript("window.retryFailed("+result+")",null);});}});}
        @JavascriptInterface public void quality(String profile){if(!profile.equals("fast")&&!profile.equals("balanced")&&!profile.equals("detail"))return;getPreferences(0).edit().putString("stream_profile",profile).putString("stream_mode","auto").apply();reconnect();}
        @JavascriptInterface public void compatible(){getPreferences(0).edit().putString("stream_mode","vnc").apply();reconnect();}
        @JavascriptInterface public void fullscreen(boolean value){runOnUiThread(()->displayImmersive(value));}
        @JavascriptInterface public void rotate(){runOnUiThread(()->{boolean wide=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;setRequestedOrientation(wide?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);});}
    }
    private void applyScreenBars(){
        View decor=getWindow().getDecorView();
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);WindowInsetsController controls=getWindow().getInsetsController();if(controls!=null){controls.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);if(immersive)controls.hide(WindowInsets.Type.systemBars());else controls.show(WindowInsets.Type.systemBars());}}
        if(Build.VERSION.SDK_INT>=28){WindowManager.LayoutParams attrs=getWindow().getAttributes();attrs.layoutInDisplayCutoutMode=immersive?WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES:WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;getWindow().setAttributes(attrs);}
        decor.setSystemUiVisibility(immersive?(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION):(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        if(immersive)decor.setPadding(0,0,0,0);decor.requestApplyInsets();
    }
    private void displayImmersive(boolean value){immersive=value;if(value&&screen!=null){android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);keyboard.hideSoftInputFromWindow(screen.getWindowToken(),0);}if(screenHeader!=null)screenHeader.setVisibility(value?View.GONE:View.VISIBLE);applyScreenBars();if(screen!=null)screen.evaluateJavascript("window.setFullscreenState&&window.setFullscreenState("+value+")",null);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus&&screen!=null&&immersive)applyScreenBars();}
    private InputStream asset(String path)throws IOException{if(!path.equals("screen.html")&&!path.equals("screen-vnc.html"))return getAssets().open(path);try(InputStream input=getAssets().open(path)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[4096];int n;while((n=input.read(bytes))!=-1)out.write(bytes,0,n);String html=out.toString("UTF-8").replace("__PC_WS_ORIGIN__",endpoint(PC).replace("http://","ws://"));return new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8));}}
    private void closeScreen(){if(screen==null||closingScreen)return;closingScreen=true;WebView old=screen;screen=null;currentSession=null;screenAsset="";immersive=false;screenHeader=null;applyScreenBars();old.removeJavascriptInterface("OrbitaDisplay");old.stopLoading();old.loadUrl("about:blank");if(old.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)old.getParent()).removeView(old);old.destroy();setRequestedOrientation(previousOrientation);home();closingScreen=false;handler.removeCallbacks(poll);if(visible)handler.postDelayed(poll,10000);}
    @Override public void onBackPressed(){if(screen!=null){if(immersive)displayImmersive(false);else closeScreen();}else super.onBackPressed();}
    private javax.crypto.SecretKey key()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias("pc-remote")){KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder("pc-remote",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();}return (javax.crypto.SecretKey)ks.getKey("pc-remote",null);}
    private void saveToken(String value)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());getPreferences(0).edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).putString("credential",Base64.encodeToString(c.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP)).commit();}
    private String loadToken()throws Exception{String v=getPreferences(0).getString("credential","");if(v.isEmpty())return "";Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(getPreferences(0).getString("iv",""),Base64.NO_WRAP)));return new String(c.doFinal(Base64.decode(v,Base64.NO_WRAP)),StandardCharsets.UTF_8);}
}
