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
    private ActivityLog activity;
    private int page=0;
    private boolean wideLayout=false;
    private LinearLayout recentActivity;
    private long wakeWaitSince=0;
    private String powerFailureSeen="";
    private static String endpoint(String value){if(!value.matches("http://[0-9.]+:(8770|8765)"))throw new IllegalArgumentException("Use o endereço Tailscale com a porta indicada.");try{URI uri=new URI(value);String[] octets=uri.getHost().split("\\.");if(octets.length!=4)throw new Exception();int a=Integer.parseInt(octets[0]),b=Integer.parseInt(octets[1]);for(String octet:octets)if(Integer.parseInt(octet)>255)throw new Exception();if(a!=100||b<64||b>127)throw new Exception();return value;}catch(Exception e){throw new IllegalArgumentException("O endereço precisa pertencer à sua rede Tailscale.");}}
    private void connections(){PC=getPreferences(0).getString("pc_address",ConnectionDefaults.PC);RELAY=getPreferences(0).getString("relay_address",ConnectionDefaults.RELAY);computerName=getPreferences(0).getString("computer_name",ConnectionDefaults.NAME);if(!PC.isEmpty()&&!RELAY.isEmpty())getPreferences(0).edit().putString("pc_address",PC).putString("relay_address",RELAY).putString("computer_name",computerName).apply();}
    private void connectionDialog(){LinearLayout fields=new LinearLayout(this);fields.setOrientation(1);fields.setPadding(dp(20),0,dp(20),0);EditText pc=new EditText(this),relay=new EditText(this),name=new EditText(this);pc.setHint("PC: http://100.x.x.x:8770");pc.setText(PC);relay.setHint("Notebook: http://100.x.x.x:8765");relay.setText(RELAY);name.setHint("Nome do computador");name.setText(computerName);fields.addView(name);fields.addView(pc);fields.addView(relay);new AlertDialog.Builder(this).setTitle("Seus endereços Tailscale").setView(fields).setNegativeButton("Cancelar",null).setPositiveButton("Salvar",(d,w)->{try{String p=endpoint(pc.getText().toString().trim()),r=endpoint(relay.getText().toString().trim());if(!p.endsWith(":8770")||!r.endsWith(":8765"))throw new IllegalArgumentException("PC usa porta 8770; notebook usa 8765.");boolean changed=!p.equals(PC);PC=p;RELAY=r;computerName=name.getText().toString().trim();if(computerName.isEmpty())computerName="Meu computador";getPreferences(0).edit().putString("pc_address",PC).putString("relay_address",RELAY).putString("computer_name",computerName).apply();if(changed){pcAuthenticated=false;token="";getPreferences(0).edit().remove("iv").remove("credential").apply();}home();}catch(Exception e){Toast.makeText(this,e.getMessage(),Toast.LENGTH_LONG).show();}}).show();}
    private final ExecutorService io=Executors.newFixedThreadPool(3);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView pcState, pcDetail, relayState, message;
    private Button screenButton;
    private final java.util.List<Button> powerButtons=new java.util.ArrayList<>();
    private TextView powerHint;
    private boolean pcAuthenticated=false;
    private WebView screen;
    private boolean reconnecting;
    private volatile NativeVideo nativeVideo;
    private boolean nativeReady=false;
    private long nativeDiagnosticAt=0;
    private JSONObject currentSession;
    private String screenAsset="";
    private boolean immersive=false;
    private int previousOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private boolean closingScreen=false,wakePending=false,powerPending=false;
    private Button wakeButton;

    private boolean light=false;
    private int BG,CARD,INK,MUTED,VIOLET,MINT,LINE;
    private void palette(){light=getPreferences(0).getString("appearance","dark").equals("light");setTheme(light?android.R.style.Theme_Material_Light_NoActionBar:android.R.style.Theme_Material_NoActionBar);BG=Color.parseColor(light?"#F4F5F8":"#191D25");CARD=Color.parseColor(light?"#FFFFFF":"#242932");INK=Color.parseColor(light?"#222631":"#F3F4F7");MUTED=Color.parseColor(light?"#626A78":"#ADB4C0");VIOLET=Color.parseColor(light?"#7052B7":"#BDA6EE");MINT=Color.parseColor(light?"#19734F":"#8BE1AF");LINE=Color.parseColor(light?"#D6DAE2":"#515966");getWindow().getDecorView().setBackgroundColor(BG);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0);}
    private void theme(String mode){getPreferences(0).edit().putString("appearance",mode).apply();palette();home();}
    private volatile String token="";
    private boolean refreshing=false, visible=false, opening=false;
    private final Runnable poll=new Runnable(){ public void run(){ if(visible&&screen==null){refresh();handler.postDelayed(this,wakeWaitSince>0?3000:10000);} }};
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state);if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);connections();activity=new ActivityLog(this);wakeWaitSince=getPreferences(0).getLong("wake_wait_since",0);updates=new AppUpdates(this,value->{if(message!=null)message.setText(value);});palette();if(getPreferences(0).getString("view_mode","fit").equals("stretch"))getPreferences(0).edit().putString("view_mode","fit").apply();if(!getPreferences(0).getBoolean("video_native_v18",false)){getPreferences(0).edit().putBoolean("video_native_v18",true).putString("stream_profile","balanced").putString("stream_renderer","native").putString("stream_mode","auto").apply();}getWindow().getDecorView().setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(immersive?0:insets.getSystemWindowInsetLeft(),immersive?0:insets.getSystemWindowInsetTop(),immersive?0:insets.getSystemWindowInsetRight(),immersive?0:insets.getSystemWindowInsetBottom());return insets.consumeSystemWindowInsets();});getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);try{token=loadToken();}catch(Exception e){getPreferences(0).edit().remove("iv").remove("credential").apply();}home();}
    @Override public void onResume(){super.onResume();if(updates!=null)updates.onResume();visible=true;if(screen!=null){screen.onResume();screen.evaluateJavascript("window.resumeSession&&window.resumeSession()",null);applyScreenBars();}handler.removeCallbacks(poll);handler.post(poll);}
    @Override public void onPause(){super.onPause();visible=false;handler.removeCallbacks(poll);if(nativeVideo!=null)nativeVideo.pause();if(screen!=null){screen.evaluateJavascript("window.pauseSession&&window.pauseSession()",null);screen.onPause();}}
    @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);if(nativeVideo!=null){nativeVideo.pause();nativeVideo=null;}if(screen!=null){screen.removeJavascriptInterface("OrbitaDisplay");screen.stopLoading();screen.destroy();screen=null;}io.shutdownNow();if(updates!=null)updates.close();super.onDestroy();}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String value,int size){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(INK);v.setFontFeatureSettings("kern");v.setPadding(0,dp(5),0,dp(5));return v;}
    private TextView label(String value,int size,int color,boolean bold){TextView v=text(value,size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;}
    private Button button(LinearLayout parent,String title,Runnable action){return actionButton(parent,title,CARD,INK,action);}
    private Button actionButton(LinearLayout parent,String title,int color,int ink,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(15);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(ink);b.setBackground(shape(color,10));b.setBackgroundTintList(null);b.setMinHeight(dp(54));b.setPadding(dp(14),dp(12),dp(14),dp(12));b.setStateListAnimator(null);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(56));lp.topMargin=dp(10);parent.addView(b,lp);b.setOnClickListener(v->action.run());return b;}
    private GradientDrawable border(int color,int radius){GradientDrawable d=shape(color,radius);d.setStroke(dp(1),LINE);return d;}
    private LinearLayout card(LinearLayout parent){LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(18),dp(16),dp(18),dp(16));v.setBackground(border(CARD,12));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(18);parent.addView(v,lp);return v;}
    private ImageView icon(String kind,int color,int size){ImageView v=new ImageView(this);v.setImageDrawable(new OrbitaIcon(kind,color));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);v.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));return v;}
    private void divider(LinearLayout parent){View line=new View(this);line.setBackgroundColor(LINE);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));lp.topMargin=dp(14);lp.bottomMargin=dp(10);parent.addView(line,lp);}
    private final class Feedback extends TextView {
        Feedback(){super(MainActivity.this);setTextSize(13);setTextColor(MUTED);setPadding(0,dp(12),0,0);setVisibility(View.GONE);setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);}
        @Override public void setText(CharSequence value,BufferType type){super.setText(value,type);setVisibility(value==null||value.length()==0?View.GONE:View.VISIBLE);}
    }
    private void record(String action,String status,String detail){
        String safe=detail==null?"":detail;
        if(!token.isEmpty())safe=safe.replace(token,"[credencial]");
        final String value=safe;
        runOnUiThread(()->{activity.add(action,status,value);if(page==2&&screen==null)home();else if(page==0&&screen==null&&recentActivity!=null)renderRecentActivity();});
    }
    private LinearLayout brand(){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.addView(icon("orbit",VIOLET,30));
        TextView name=label("Órbita",22,INK,true);name.setPadding(dp(10),0,0,0);row.addView(name);return row;
    }
    private Button textButton(String title,int color,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(color);b.setPadding(dp(10),0,dp(10),0);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(light?0x14000000:0x24ffffff),shape(Color.TRANSPARENT,8),null));
        b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout navigation(){
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(wideLayout?1:0);nav.setPadding(dp(wideLayout?14:4),dp(wideLayout?24:6),dp(wideLayout?14:4),dp(6));nav.setBackgroundColor(light?Color.WHITE:0xff1d222b);
        if(wideLayout){LinearLayout brand=brand();brand.setPadding(dp(10),0,0,dp(30));nav.addView(brand);}
        String[] tabs={"Dispositivos","Ferramentas","Log de eventos","Ajustes"},icons={"device","tools","log","settings"};
        for(int i=0;i<tabs.length;i++){
            final int index=i;boolean selected=page==i;int color=selected?(wideLayout?(light?Color.WHITE:BG):VIOLET):INK;
            LinearLayout tab=new LinearLayout(this);tab.setOrientation(wideLayout?0:1);tab.setGravity(wideLayout?Gravity.CENTER_VERTICAL:Gravity.CENTER);
            tab.setPadding(dp(wideLayout?12:2),dp(wideLayout?0:4),dp(wideLayout?8:2),dp(wideLayout?0:4));int fill=selected?(wideLayout?VIOLET:(light?0xffeee8f8:0xff302a40)):Color.TRANSPARENT;
            tab.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(light?0x18000000:0x24ffffff),shape(fill,10),null));tab.addView(icon(icons[i],color,23));
            TextView title=label(tabs[i],wideLayout?14:10,color,selected);title.setGravity(wideLayout?Gravity.START:Gravity.CENTER);title.setMaxLines(wideLayout?1:2);title.setPadding(dp(wideLayout?12:0),dp(wideLayout?0:3),0,0);
            tab.addView(title,new LinearLayout.LayoutParams(wideLayout?0:-1,-2,wideLayout?1:0));tab.setSelected(selected);tab.setClickable(true);tab.setFocusable(true);tab.setContentDescription(tabs[i]+(selected?", selecionado":""));
            LinearLayout.LayoutParams lp=wideLayout?new LinearLayout.LayoutParams(-1,dp(52)):new LinearLayout.LayoutParams(0,dp(68),1);if(wideLayout)lp.bottomMargin=dp(8);nav.addView(tab,lp);tab.setOnClickListener(v->{page=index;home();});
        }return nav;
    }
    private LinearLayout pageFrame(String title){
        powerButtons.clear();pcState=null;pcDetail=null;relayState=null;screenButton=null;wakeButton=null;powerHint=null;recentActivity=null;message=null;
        wideLayout=getResources().getConfiguration().smallestScreenWidthDp>=600&&getResources().getDisplayMetrics().widthPixels>=dp(840);
        LinearLayout outer=new LinearLayout(this);outer.setOrientation(wideLayout?0:1);outer.setBackgroundColor(BG);ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
        LinearLayout column=new LinearLayout(this);column.setOrientation(1);column.setPadding(dp(wideLayout?28:16),dp(wideLayout?24:12),dp(wideLayout?28:16),dp(24));scroll.addView(column,new ScrollView.LayoutParams(-1,-2));
        if(wideLayout){outer.addView(navigation(),new LinearLayout.LayoutParams(dp(208),-1));outer.addView(scroll,new LinearLayout.LayoutParams(0,-1,1));}
        else{outer.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));outer.addView(navigation(),new LinearLayout.LayoutParams(-1,-2));LinearLayout brand=brand();brand.setPadding(0,0,0,dp(12));column.addView(brand);}
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(label(title,!wideLayout&&page==2?21:24,INK,true),new LinearLayout.LayoutParams(0,-2,1));
        if(page==0){Button edit=textButton(PC.isEmpty()?"+ Adicionar":"Editar",VIOLET,()->connectionDialog());edit.setContentDescription(PC.isEmpty()?"Adicionar computador":"Editar conexão do computador");heading.addView(edit,new LinearLayout.LayoutParams(-2,dp(48)));}
        if(page==2){Button clear=textButton("Limpar",MUTED,()->new AlertDialog.Builder(this).setTitle("Limpar log de eventos?").setMessage("O histórico será removido apenas deste aparelho.").setNegativeButton("Cancelar",null).setPositiveButton("Limpar",(d,w)->{activity.clear();home();}).show());heading.addView(clear,new LinearLayout.LayoutParams(-2,dp(48)));}
        column.addView(heading);setContentView(outer);return column;
    }
    private void section(LinearLayout parent,String title){TextView text=label(title,12,MUTED,true);text.setPadding(dp(2),dp(24),0,dp(6));parent.addView(text);}
    private void settingRow(LinearLayout parent,String title,String detail,Runnable action){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(15),dp(10),dp(12),dp(10));row.setMinimumHeight(dp(68));row.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(light?0x14000000:0x24ffffff),shape(CARD,14),null));row.setClickable(true);row.setFocusable(true);row.setContentDescription(title+(detail.isEmpty()?"":", "+detail));
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(1);copy.addView(label(title,15,INK,false));if(!detail.isEmpty())copy.addView(label(detail,12,MUTED,false));row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));row.addView(label("›",22,MUTED,false));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(3);parent.addView(row,lp);row.setOnClickListener(v->action.run());
    }
    private void home(){
        String[] titles={"Dispositivos","Ferramentas","Log de eventos","Ajustes"};LinearLayout column=pageFrame(titles[page]);
        if(page==0)computerPage(column);else if(page==1)toolsPage(column);else if(page==2)activityPage(column);else settingsPage(column);
    }
    private void computerPage(LinearLayout column){
        LinearLayout device=card(column),top=new LinearLayout(this);top.setOrientation(wideLayout?0:1);top.setGravity(Gravity.CENTER_VERTICAL);device.addView(top);
        LinearLayout identity=new LinearLayout(this);identity.setGravity(Gravity.CENTER_VERTICAL);ImageView monitor=icon("device",INK,42);LinearLayout.LayoutParams monitorLp=new LinearLayout.LayoutParams(dp(42),dp(42));monitorLp.rightMargin=dp(16);identity.addView(monitor,monitorLp);
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(1);identity.addView(copy,new LinearLayout.LayoutParams(0,-2,1));copy.addView(label(computerName,wideLayout?21:19,INK,true));pcState=label(PC.isEmpty()?"Sem configuração":"Verificando estado…",13,MUTED,false);copy.addView(pcState);pcDetail=label(PC.isEmpty()?"Adicione a conexão do computador":"Consultando a conexão",12,MUTED,false);copy.addView(pcDetail);
        top.addView(identity,wideLayout?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=new LinearLayout(this);actions.setGravity(Gravity.CENTER_VERTICAL);LinearLayout.LayoutParams actionsLp=new LinearLayout.LayoutParams(wideLayout?dp(310):-1,-2);actionsLp.topMargin=dp(wideLayout?0:8);if(wideLayout)actionsLp.leftMargin=dp(20);top.addView(actions,actionsLp);
        LinearLayout first=new LinearLayout(this),second=new LinearLayout(this);first.setOrientation(1);second.setOrientation(1);actions.addView(first,new LinearLayout.LayoutParams(0,-2,1));LinearLayout.LayoutParams secondLp=new LinearLayout.LayoutParams(0,-2,1);secondLp.leftMargin=dp(10);actions.addView(second,secondLp);
        screenButton=actionButton(first,"Abrir tela",VIOLET,light?Color.WHITE:BG,()->openScreen());screenButton.setEnabled(false);screenButton.setAlpha(.45f);
        wakeButton=actionButton(first,"Ligar PC",VIOLET,light?Color.WHITE:BG,()->wakePc());screenButton.setVisibility(View.GONE);
        Button energy=actionButton(second,"Energia  ⌄",CARD,INK,()->{});energy.setContentDescription("Energia");energy.setBackground(border(CARD,10));energy.setEnabled(pcAuthenticated&&!powerPending);energy.setAlpha(pcAuthenticated?1f:.45f);powerButtons.add(energy);energy.setOnClickListener(v->powerMenu(energy));
        powerHint=label("Energia disponível após conectar e parear.",12,MUTED,false);powerHint.setVisibility(pcAuthenticated?View.GONE:View.VISIBLE);device.addView(powerHint);
        message=new Feedback();device.addView(message);if(wakeWaitSince>0)message.setText("Por favor, aguarde enquanto o computador está iniciando");
        if(PC.isEmpty()||RELAY.isEmpty())settingRow(device,"Configurar conexão","Endereços do PC e do notebook",()->connectionDialog());else if(token.isEmpty())settingRow(device,"Parear aparelho","Autorizar acesso ao computador",()->pairDialog());
        divider(device);LinearLayout footer=new LinearLayout(this);footer.setGravity(Gravity.CENTER_VERTICAL);footer.addView(icon("connection",MUTED,20));relayState=label(RELAY.isEmpty()?"Notebook não configurado":"Notebook: verificando…",12,MUTED,false);relayState.setPadding(dp(10),0,dp(4),0);footer.addView(relayState,new LinearLayout.LayoutParams(0,-2,1));
        Button update=textButton("Atualizar",VIOLET,()->{record("Conexão","Verificando","Consultando o estado do PC e do notebook.");refresh();});update.setContentDescription("Atualizar estado do computador");footer.addView(update,new LinearLayout.LayoutParams(-2,dp(48)));device.addView(footer);
        recentActivity=card(column);renderRecentActivity();updateWakeButton();refresh();
    }
    private void toolsPage(LinearLayout column){
        LinearLayout tool=card(column),row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);tool.addView(row);ImageView displays=icon("displays",INK,36);LinearLayout.LayoutParams iconLp=new LinearLayout.LayoutParams(dp(36),dp(36));iconLp.rightMargin=dp(16);row.addView(displays,iconLp);
        LinearLayout copy=new LinearLayout(this);copy.setOrientation(1);row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);copy.addView(heading);heading.addView(label("Segunda tela",19,INK,true));
        TextView badge=label("Em breve",11,light?Color.WHITE:BG,true);badge.setBackground(shape(VIOLET,6));badge.setPadding(dp(8),dp(4),dp(8),dp(4));LinearLayout.LayoutParams badgeLp=new LinearLayout.LayoutParams(-2,-2);badgeLp.leftMargin=dp(12);heading.addView(badge,badgeLp);
        copy.addView(label("Usar este tablet como monitor do PC",13,MUTED,false));Button activate=button(tool,"Ativar",()->{});activate.setEnabled(false);activate.setAlpha(.4f);
        if(wideLayout){tool.removeView(activate);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(116),dp(48));lp.leftMargin=dp(18);row.addView(activate,lp);}
    }
    private void renderRecentActivity(){
        if(recentActivity==null)return;recentActivity.removeAllViews();LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);heading.addView(label("Log de eventos",17,INK,true),new LinearLayout.LayoutParams(0,-2,1));heading.addView(textButton("Ver todos",VIOLET,()->{page=2;home();}),new LinearLayout.LayoutParams(-2,dp(48)));recentActivity.addView(heading);
        JSONArray entries=activity.snapshot();if(entries.length()==0)recentActivity.addView(label("Nenhum evento registrado.",13,MUTED,false));java.text.SimpleDateFormat clock=new java.text.SimpleDateFormat("HH:mm",java.util.Locale.getDefault());
        for(int i=entries.length()-1;i>=Math.max(0,entries.length()-3);i--){JSONObject event=entries.optJSONObject(i);if(event==null)continue;if(i<entries.length()-1)divider(recentActivity);
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.TOP);row.setPadding(0,dp(8),0,dp(6));TextView time=label(clock.format(new java.util.Date(event.optLong("time"))),12,MUTED,false);row.addView(time,new LinearLayout.LayoutParams(dp(54),-2));
            LinearLayout copy=new LinearLayout(this);copy.setOrientation(1);copy.addView(label(event.optString("action")+" · "+event.optString("status"),13,INK,true));TextView detail=label(event.optString("detail"),12,MUTED,false);detail.setMaxLines(2);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);copy.addView(detail);row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));recentActivity.addView(row);
        }
    }
    private void powerMenu(View anchor){
        PopupMenu menu=new PopupMenu(this,anchor);String[] labels={"Suspender","Reiniciar","Desligar"};String[] actions={"suspender","reiniciar","desligar"};
        for(int i=0;i<labels.length;i++)menu.getMenu().add(0,i,i,labels[i]);
        menu.setOnMenuItemClickListener(item->{String action=actions[item.getItemId()];confirm(action,action.equals("suspender")?"Suspender o PC? A conexão será encerrada.":labels[item.getItemId()]+" o PC? Salve seus arquivos antes de continuar.");return true;});menu.show();
    }
    private void activityPage(LinearLayout column){
        message=new Feedback();column.addView(message);JSONArray entries=activity.snapshot();
        if(entries.length()==0){TextView empty=label("Nenhum evento registrado.",16,MUTED,false);empty.setPadding(0,dp(32),0,0);column.addView(empty);return;}
        java.text.SimpleDateFormat format=new java.text.SimpleDateFormat("dd/MM · HH:mm:ss",java.util.Locale.getDefault());
        for(int i=entries.length()-1;i>=0;i--){JSONObject event=entries.optJSONObject(i);if(event==null)continue;LinearLayout row=new LinearLayout(this);row.setOrientation(1);row.setPadding(dp(15),dp(13),dp(15),dp(13));row.setBackground(shape(CARD,14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);column.addView(row,lp);
            LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.addView(label(event.optString("action"),15,INK,true),new LinearLayout.LayoutParams(0,-2,1));top.addView(label(format.format(new java.util.Date(event.optLong("time"))),11,MUTED,false));row.addView(top);
            String status=event.optString("status");int color=status.equals("Erro")||status.equals("Não confirmado")?(light?0xffad3445:0xffffa8b1):status.equals("Concluído")||status.equals("Confirmado")||status.equals("Envio confirmado")?MINT:VIOLET;row.addView(label(status,12,color,true));row.addView(label(event.optString("detail"),13,MUTED,false));}
    }
    private void settingsPage(LinearLayout column){
        message=new Feedback();column.addView(message);
        LinearLayout connection=column,preferences=column;
        if(wideLayout){LinearLayout groups=new LinearLayout(this);column.addView(groups);connection=new LinearLayout(this);connection.setOrientation(1);preferences=new LinearLayout(this);preferences.setOrientation(1);LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.rightMargin=dp(24);groups.addView(connection,left);groups.addView(preferences,new LinearLayout.LayoutParams(0,-2,1));}
        section(connection,"Conexão");settingRow(connection,"Endereços","PC e notebook",()->connectionDialog());settingRow(connection,"Pareamento",token.isEmpty()?"Não pareado":"Aparelho autorizado",()->pairDialog());
        if(!token.isEmpty())settingRow(connection,"Remover pareamento","Revogar o acesso deste aparelho",()->new AlertDialog.Builder(this).setTitle("Remover pareamento?").setMessage("Será necessário um novo código do PC para conectar novamente.").setNegativeButton("Cancelar",null).setPositiveButton("Remover",(d,w)->{token="";getPreferences(0).edit().remove("iv").remove("credential").apply();record("Pareamento","Removido","A credencial foi removida deste aparelho.");home();}).show());
        section(preferences,"Preferências");settingRow(preferences,"Aparência",light?"Clara":"Escura",()->new AlertDialog.Builder(this).setTitle("Aparência").setSingleChoiceItems(new String[]{"Clara","Escura"},light?0:1,(dialog,index)->{dialog.dismiss();theme(index==0?"light":"dark");}).setNegativeButton("Cancelar",null).show());
        settingRow(preferences,"Transmissão",getPreferences(0).getString("stream_mode","auto").equals("vnc")?"Compatibilidade":"Vídeo acelerado",()->new AlertDialog.Builder(this).setTitle("Transmissão").setSingleChoiceItems(new String[]{"Vídeo acelerado","Compatibilidade"},getPreferences(0).getString("stream_mode","auto").equals("vnc")?1:0,(dialog,index)->{getPreferences(0).edit().putString("stream_mode",index==0?"auto":"vnc").apply();dialog.dismiss();home();}).setNegativeButton("Cancelar",null).show());
        String profile=getPreferences(0).getString("stream_profile","balanced");
        settingRow(preferences,"Perfil de vídeo",profile.equals("fast")?"720p · 60 FPS":profile.equals("detail")?"1080p · 30 FPS":"1080p · 60 FPS",()->new AlertDialog.Builder(this).setTitle("Perfil de vídeo").setSingleChoiceItems(new String[]{"1080p · 60 FPS","720p · 60 FPS","1080p · 30 FPS"},profile.equals("fast")?1:profile.equals("detail")?2:0,(dialog,index)->{getPreferences(0).edit().putString("stream_profile",index==1?"fast":index==2?"detail":"balanced").apply();dialog.dismiss();home();}).setNegativeButton("Cancelar",null).show());
        settingRow(preferences,"Renderizador",getPreferences(0).getString("stream_renderer","native").equals("native")?"Nativo (MediaCodec)":"WebView",()->new AlertDialog.Builder(this).setTitle("Renderizador de vídeo").setSingleChoiceItems(new String[]{"Nativo (MediaCodec)","WebView"},getPreferences(0).getString("stream_renderer","native").equals("native")?0:1,(dialog,index)->{getPreferences(0).edit().putString("stream_renderer",index==0?"native":"web").apply();dialog.dismiss();home();}).setNegativeButton("Cancelar",null).show());
        String videoCodec=getPreferences(0).getString("stream_codec","avc");
        settingRow(preferences,"Codec de vídeo",videoCodec.equals("hevc")?"H.265 (HEVC)":"H.264 (AVC)",()->new AlertDialog.Builder(this).setTitle("Codec de vídeo").setSingleChoiceItems(new String[]{"H.264 (AVC)","H.265 (HEVC)"},videoCodec.equals("hevc")?1:0,(dialog,index)->{getPreferences(0).edit().putString("stream_codec",index==1?"hevc":"avc").putString("stream_renderer","native").putString("stream_mode","auto").apply();dialog.dismiss();home();}).setNegativeButton("Cancelar",null).show());
        settingRow(preferences,"Resolução da sessão",matchDisplay()?"Ajustar à proporção deste aparelho":"Manter resolução do PC",()->new AlertDialog.Builder(this).setTitle("Resolução da sessão").setMessage("No vídeo acelerado, usa uma tela virtual em Full HD ou superior para preencher este aparelho sem recortar ou deformar. O monitor físico pode ficar sem imagem durante a sessão; ele é restaurado ao sair ou após detectar a desconexão. Exige o componente Windows atualizado.").setSingleChoiceItems(new String[]{"Ajustar à proporção deste aparelho","Manter resolução do PC"},matchDisplay()?0:1,(dialog,index)->{getPreferences(0).edit().putBoolean("match_display",index==0).apply();dialog.dismiss();home();}).setNegativeButton("Cancelar",null).show());
        String fit=getPreferences(0).getString("view_mode","fit");String fitLabel=fit.equals("fill")?"Preencher com proporção original":"Ajustar: tela inteira";
        settingRow(preferences,"Enquadramento do vídeo",fitLabel,()->new AlertDialog.Builder(this).setTitle("Enquadramento do vídeo").setSingleChoiceItems(new String[]{"Ajustar: tela inteira, sem recorte","Preencher: proporção original, pode recortar"},fit.equals("fill")?1:0,(dialog,index)->{getPreferences(0).edit().putString("view_mode",index==1?"fill":"fit").apply();dialog.dismiss();home();}).setNegativeButton("Cancelar",null).show());
        section(preferences,"Aplicativo");settingRow(preferences,"Verificar atualizações","Versão "+appVersion(),()->updates.check());
    }
    private String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){return "";}}
    @Override public void onConfigurationChanged(Configuration config){super.onConfigurationChanged(config);if(screen==null&&!closingScreen)home();else if(screen!=null){applyScreenBars();screen.requestLayout();}}
    private interface Work {String run() throws Exception;}
    private void busy(Work job){record("Pareamento","Iniciado","Autorizando este aparelho no PC.");io.execute(()->{try{String result=job.run();runOnUiThread(()->{record("Pareamento","Concluído",result);home();if(message!=null)message.setText(result);refresh();});}catch(Exception e){runOnUiThread(()->{record("Pareamento","Erro",error(e));if(message!=null)message.setText(error(e));});}});}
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
        if(refreshing||screen!=null||PC.isEmpty())return;refreshing=true;
        java.util.concurrent.atomic.AtomicInteger remaining=new java.util.concurrent.atomic.AtomicInteger(2);
        io.execute(()->{String state="Sem resposta",failure="",failureId="";boolean authenticated=false,ready=false,reachable=false;
            try{Reply reply=request(PC,"/status","GET",null,true);if(reply.status==200){reachable=true;authenticated=true;JSONObject data=new JSONObject(reply.body);state="Online";ready=data.optBoolean("screen");if(!ready)state="Online · tela indisponível";JSONObject operation=data.optJSONObject("lastPower");if(operation!=null&&"failed".equals(operation.optString("state"))){failure=operation.optString("message","O Windows recusou o pedido de energia.");failureId=operation.optString("id");}}else if(reply.status==401||reply.status==403){reachable=true;state="Acessível · pareamento necessário";}else state="Sem resposta do agente";}catch(Exception ignored){}
            final String label=state,problem=failure,id=failureId;final boolean auth=authenticated,screenReady=ready,responded=reachable;
            runOnUiThread(()->{pcAuthenticated=auth;observeWake(responded,auth);if(screen==null&&pcState!=null){pcState.setText("●  "+label);pcState.setTextColor(auth?MINT:MUTED);if(pcDetail!=null)pcDetail.setText(screenReady?"Pronto para conectar":auth?"A tela não está disponível":responded?"Autorize este aparelho para conectar":"Ligue o PC ou confira o Tailscale");screenButton.setEnabled(screenReady&&!opening);screenButton.setAlpha(screenReady?1f:.45f);screenButton.setVisibility(auth?View.VISIBLE:View.GONE);for(Button button:powerButtons){button.setEnabled(auth&&!powerPending);button.setAlpha(auth?1f:.45f);}if(powerHint!=null)powerHint.setVisibility(auth?View.GONE:View.VISIBLE);updateWakeButton();}if(!problem.isEmpty()&&!powerFailureSeen.equals(id)){powerFailureSeen=id;record("Energia","Erro",problem);if(message!=null)message.setText(problem);}if(remaining.decrementAndGet()==0)refreshing=false;});
        });
        io.execute(()->{String state="Notebook: sem resposta";try{Reply reply=request(RELAY,"/","GET",null,false);state=reply.status==200&&"3".equals(reply.version)?"Notebook conectado":reply.status==403?"Notebook: aparelho não autorizado":"Notebook: conexão indisponível";}catch(Exception ignored){}final String label=state;runOnUiThread(()->{if(screen==null&&relayState!=null)relayState.setText(label);if(remaining.decrementAndGet()==0)refreshing=false;});});
    }
    private void updateWakeButton(){if(wakeButton!=null){wakeButton.setVisibility(pcAuthenticated?View.GONE:View.VISIBLE);wakeButton.setText(wakeWaitSince>0?"Aguardando PC…":wakePending?"Enviando…":"Ligar PC");wakeButton.setEnabled(!wakePending&&wakeWaitSince==0&&!RELAY.isEmpty()&&!pcAuthenticated);wakeButton.setAlpha(wakeButton.isEnabled()?1f:.45f);}}
    private void observeWake(boolean reachable,boolean authenticated){
        if(wakeWaitSince==0)return;
        if(reachable){wakeWaitSince=0;getPreferences(0).edit().remove("wake_wait_since").apply();String detail=authenticated?"O PC respondeu e está conectado.":"O PC respondeu. Pareie este aparelho para acessar a tela.";record("Ligar PC","Concluído",detail);if(message!=null)message.setText(detail);updateWakeButton();}
        else if(System.currentTimeMillis()-wakeWaitSince>=90000){wakeWaitSince=0;getPreferences(0).edit().remove("wake_wait_since").apply();String detail="O notebook confirmou o envio, mas o PC não respondeu em 90 segundos. Não foi possível confirmar se ele ligou.";record("Ligar PC","Não confirmado",detail);if(message!=null)message.setText(detail);updateWakeButton();}
    }
    private Reply relayPage()throws Exception{Exception last=null;for(int attempt=0;attempt<2;attempt++){try{return request(RELAY,"/","GET",null,false);}catch(SocketTimeoutException|ConnectException|NoRouteToHostException e){last=e;if(attempt==0)Thread.sleep(500);}}throw last;}
    private void wakePc(){
        if(wakePending||wakeWaitSince>0)return;wakePending=true;updateWakeButton();
        record("Ligar PC","Conectando","Conectando ao notebook.");if(message!=null)message.setText("Conectando ao notebook…");
        io.execute(()->{try{wake();runOnUiThread(()->{wakePending=false;wakeWaitSince=System.currentTimeMillis();getPreferences(0).edit().putLong("wake_wait_since",wakeWaitSince).apply();record("Ligar PC","Aguardando","Por favor, aguarde enquanto o computador está iniciando");if(message!=null)message.setText("Por favor, aguarde enquanto o computador está iniciando");updateWakeButton();refresh();handler.removeCallbacks(poll);handler.postDelayed(poll,2000);});}
            catch(Exception e){String note=error(e);runOnUiThread(()->{wakePending=false;record("Ligar PC","Não confirmado",note);if(message!=null)message.setText(note);updateWakeButton();});}});
    }
    private String wake()throws Exception{
        Reply page=relayPage();if(page.status==403)throw new IOException("Este aparelho não está autorizado no notebook.");if(page.status!=200||!"3".equals(page.version))throw new IOException("O notebook não respondeu. Verifique sua conexão.");
        record("Ligar PC","Notebook conectado","O notebook respondeu e autorizou este aparelho.");
        Matcher m=Pattern.compile("name='nonce' value='([a-f0-9]{64})'").matcher(page.body);if(!m.find())throw new IOException("O notebook retornou uma resposta inesperada.");Reply r;
        record("Ligar PC","Enviando","Enviando o pedido ao notebook.");
        try{r=request(RELAY,"/acordar","POST","nonce="+m.group(1),false);}catch(SocketTimeoutException e){throw new IOException("Sem confirmação do notebook. O comando pode ter sido enviado; aguarde e atualize o estado antes de tentar novamente.");}
        if(r.status==429)throw new IOException("O notebook limitou o envio. Aguarde alguns segundos antes de tentar novamente.");if(r.status==403)throw new IOException("O notebook recusou este aparelho.");if(r.status!=200)throw new IOException("O notebook não confirmou o envio.");
        record("Ligar PC","Envio confirmado","O notebook confirmou o envio do pacote de ativação.");return "Envio confirmado pelo notebook.";
    }
    private void confirm(String action,String prompt){
        if(powerPending)return;if(!pcAuthenticated){Toast.makeText(this,"Conecte e pareie este aparelho com o PC primeiro.",Toast.LENGTH_LONG).show();return;}
        String title=action.equals("suspender")?"Suspender PC":action.equals("reiniciar")?"Reiniciar PC":"Desligar PC";
        new AlertDialog.Builder(this).setTitle(title+"?").setMessage(prompt).setNegativeButton("Cancelar",null).setPositiveButton("Confirmar",(d,w)->{if(powerPending)return;powerPending=true;for(Button button:powerButtons)button.setEnabled(false);record(title,"Enviando","Enviando o pedido ao PC.");if(message!=null)message.setText("Enviando pedido…");io.execute(()->{
            try{JSONObject reply=api("/action","POST",new JSONObject().put("action",action).put("confirm",true));String note=reply.getString("message");runOnUiThread(()->{powerPending=false;record(title,"Confirmado","O agente do PC confirmou o recebimento do pedido. "+note);if(message!=null)message.setText(note);refresh();});}
            catch(Exception e){String note=error(e);runOnUiThread(()->{powerPending=false;record(title,"Não confirmado",note);refresh();if(message!=null)message.setText(note);new AlertDialog.Builder(this).setTitle("Comando não confirmado").setMessage(note).setPositiveButton("Entendi",null).show();});}});}).show();
    }
    private void pairDialog(){EditText code=new EditText(this);code.setHint("Código de 10 números");code.setInputType(2);code.setSingleLine(true);new AlertDialog.Builder(this).setTitle("Parear com o PC").setMessage("No PC, abra Parear-aparelho.cmd. Digite o código mostrado. Ele vale por dez minutos e autoriza um aparelho da sua conta Tailscale.").setView(code).setNegativeButton("Cancelar",null).setPositiveButton("Parear",(d,w)->busy(()->{String value=code.getText().toString().trim();if(!value.matches("[0-9]{10}"))throw new IOException("Digite os dez números do código.");JSONObject result=api("/pair","POST",new JSONObject().put("code",value).put("name",Build.MANUFACTURER+" "+Build.MODEL));String newToken=result.getString("token");saveToken(newToken);token=newToken;return "Aparelho pareado com o PC.";})).show();}
    private void openScreen(){if(opening||screen!=null)return;opening=true;record("Tela remota","Conectando","Solicitando uma sessão ao PC.");if(screenButton!=null){screenButton.setEnabled(false);screenButton.setText("Conectando…");}io.execute(()->{try{JSONObject session=screenTicket();runOnUiThread(()->{opening=false;if(visible&&!isFinishing()){record("Tela remota","Autorizada","O PC autorizou a sessão de tela.");showScreen(session);}else if(screenButton!=null){screenButton.setEnabled(true);screenButton.setText("Abrir tela");}});}catch(Exception e){runOnUiThread(()->{opening=false;record("Tela remota","Erro",error(e));if(message!=null)message.setText(error(e));if(screenButton!=null){screenButton.setText("Abrir tela");screenButton.setEnabled(pcAuthenticated);}});}});}
    private JSONObject screenTicket()throws Exception{return screenTicket(false);}
    private JSONObject screenTicket(boolean temporaryCompatibility)throws Exception{
        String mode=temporaryCompatibility?"vnc":getPreferences(0).getString("stream_mode","auto");
        JSONObject options=new JSONObject().put("mode",mode).put("profile",getPreferences(0).getString("stream_profile","balanced"));
        if(matchDisplay()&&!mode.equals("vnc")){
            android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
            options.put("displayProtocol",2);options.put("display",new JSONObject().put("width",Math.max(metrics.widthPixels,metrics.heightPixels)).put("height",Math.min(metrics.widthPixels,metrics.heightPixels)));
        }
        if(!options.optString("mode").equals("vnc")&&getPreferences(0).getString("stream_renderer","native").equals("native")&&getPreferences(0).getString("stream_codec","avc").equals("hevc")){
            String profile=options.optString("profile");boolean fast=profile.equals("fast");JSONObject dimensions=options.optJSONObject("display");
            boolean tabletRatio=dimensions!=null&&Math.abs(dimensions.optDouble("width")/dimensions.optDouble("height")-1.6)<.005;
            int width=fast?1280:1920,height=tabletRatio?(fast?800:1200):(fast?720:1080),fps=profile.equals("detail")?30:60;
            if(!NativeVideo.supportsHevc(width,height,fps))throw new IOException("O aparelho não anuncia H.265 por hardware nesta resolução. Selecione H.264 nos ajustes.");
            options.put("videoCodec","hevc");
        }
        JSONObject session=api("/ticket","POST",options);
        if(options.has("videoCodec")&&!session.optString("videoCodec").equals("hevc"))throw new IOException("Atualize o componente de transmissão do PC para usar H.265.");
        if(options.has("display")&&session.optInt("displayProtocol",0)<2)throw new IOException("Atualize o componente de vídeo do PC para transmitir a tela completa em Full HD.");
        if(temporaryCompatibility&&"vnc".equals(session.optString("renderer")))session.put("temporaryCompatibility",true);
        return session;
    }
    private boolean matchDisplay(){return getPreferences(0).getBoolean("match_display",getResources().getConfiguration().smallestScreenWidthDp>=600);}
    private void enrichSession(JSONObject session){try{session.put("touchMode",getPreferences(0).getString("touch_mode","direct"));session.put("theme",light?"light":"dark");session.put("endpoint",PC.replace("http://","ws://"));session.put("nativeVideo","video".equals(session.optString("renderer"))&&getPreferences(0).getString("stream_renderer","native").equals("native"));session.put("viewMode",matchDisplay()?"fit":getPreferences(0).getString("view_mode","fit"));android.util.DisplayMetrics metrics=new android.util.DisplayMetrics();getWindowManager().getDefaultDisplay().getRealMetrics(metrics);session.put("displayWidth",metrics.widthPixels);session.put("displayHeight",metrics.heightPixels);}catch(JSONException ignored){}}
    private String sessionAsset(JSONObject session){return "video".equals(session.optString("renderer"))?"screen.html":"screen-vnc.html";}
    private void deliverSession(JSONObject session){if(screen==null)return;enrichSession(session);currentSession=session;String next=sessionAsset(session);if(!next.equals(screenAsset)){screenAsset=next;screen.loadUrl("https://appassets.androidplatform.net/"+screenAsset);}else connectWebSession(screen,session);}
    private int nativePageAttempts=0;
    private void connectWebSession(WebView view,JSONObject session){
        if(nativeVideo!=null)nativeVideo.pause();nativeReady=false;
        if(!session.optBoolean("nativeVideo")){view.evaluateJavascript("window.connectPC("+session.toString()+")",null);return;}
        String script="(()=>{if(typeof window.nativeVideoEvent!=='function'){window.pcSession="+session.toString()+";return false;}window.connectPC("+session.toString()+");return true;})()";
        view.evaluateJavascript(script,ready->{if((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)android.util.Log.d("OrbitaNative","page ready="+ready+" attempt="+nativePageAttempts);if(view!=screen||currentSession!=session)return;if("true".equals(ready)){nativePageAttempts=0;if(nativeVideo!=null){nativeDiagnosticAt=SystemClock.elapsedRealtime()-24000;nativeVideo.start(nativeTicket(session));}}else if(++nativePageAttempts<40)handler.postDelayed(()->{if(view==screen&&currentSession==session)connectWebSession(view,session);},80);});
    }
    protected JSONObject nativeTicket(JSONObject session){return session;}
    protected void nativeEvent(JSONObject event){
        if(screen==null||currentSession==null||!currentSession.optBoolean("nativeVideo"))return;
        String type=event.optString("type");
        if(type.equals("ready")&&!nativeReady){nativeReady=true;record("Tela remota","Vídeo nativo",event.optBoolean("hardware")?"Decodificação por hardware e saída direta na superfície do Android.":"Decodificação por software. O aparelho pode não atingir 60 FPS.");}
        if(type.equals("stats")&&SystemClock.elapsedRealtime()-nativeDiagnosticAt>=30000){nativeDiagnosticAt=SystemClock.elapsedRealtime();record("Transmissão","Diagnóstico","Recebidos: "+event.optInt("receivedFps")+" FPS; decodificados: "+event.optInt("decodedFps")+" FPS; renderizados: "+event.optInt("presentedFps")+" FPS; processamento: "+event.optDouble("decodeMs")+" ms; "+event.optDouble("mbps")+" Mbps.");}
        if(type.equals("error"))record("Tela remota","Erro",event.optString("message"));
        screen.evaluateJavascript("window.nativeVideoEvent&&window.nativeVideoEvent("+event.toString()+")",null);
    }
    private void showScreen(JSONObject session){
        handler.removeCallbacks(poll);
        enrichSession(session);currentSession=session;screenAsset=sessionAsset(session);
        if((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)WebView.setWebContentsDebuggingEnabled(true);
        nativeVideo=new NativeVideo(this,this::nativeEvent);
        screen=new WebView(this);screen.setBackgroundColor(Color.TRANSPARENT);WebSettings s=screen.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(false);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);s.setCacheMode(WebSettings.LOAD_NO_CACHE);screen.setKeepScreenOn(true);screen.setLayerType(View.LAYER_TYPE_HARDWARE,null);screen.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT,true);screen.addJavascriptInterface(new DisplayControls(),"OrbitaDisplay");previousOrientation=getRequestedOrientation();
        screen.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){Uri u=r.getUrl();if(!"https".equals(u.getScheme())||!"appassets.androidplatform.net".equals(u.getHost()))return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));String p=u.getPath();if(p==null||p.contains(".."))return null;try{String mime=p.endsWith(".js")?"text/javascript":p.endsWith(".css")?"text/css":"text/html";return new WebResourceResponse(mime,"UTF-8",asset(p.substring(1)));}catch(IOException e){return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));}}
            @Override public void onPageFinished(WebView v,String url){if(v==screen&&url.equals("https://appassets.androidplatform.net/"+screenAsset)&&currentSession!=null)connectWebSession(v,currentSession);}
        });
        FrameLayout content=new FrameLayout(this);content.setBackgroundColor(BG);
        content.addView(nativeVideo,new FrameLayout.LayoutParams(-1,-1));content.addView(screen,new FrameLayout.LayoutParams(-1,-1));
        immersive=true;setContentView(content);screen.loadUrl("https://appassets.androidplatform.net/"+screenAsset);applyScreenBars();
    }
    public class DisplayControls {
        @JavascriptInterface public void videoInput(String value){if(value.length()>32)return;try{byte[] bytes=Base64.decode(value,Base64.NO_WRAP);if(nativeVideo!=null)nativeVideo.input(bytes);}catch(Exception ignored){}}
        @JavascriptInterface public void videoViewport(String value){if(nativeVideo!=null&&value.length()<500)nativeVideo.position(value);}
        @JavascriptInterface public void touchMode(String mode){
            if("direct".equals(mode)||"trackpad".equals(mode))getPreferences(0).edit().putString("touch_mode",mode).apply();
        }
        @JavascriptInterface public void stopVideo(){runOnUiThread(()->{if(nativeVideo!=null)nativeVideo.pause();});}
        @JavascriptInterface public void nativeRenderer(){getPreferences(0).edit().putString("stream_renderer","native").apply();reconnect();}
        @JavascriptInterface public void webVideo(){getPreferences(0).edit().putString("stream_renderer","web").apply();reconnect();}

        @JavascriptInterface public void viewMode(String mode){if(mode.equals("fit")||mode.equals("fill"))getPreferences(0).edit().putString("view_mode",mode).apply();}
        @JavascriptInterface public void reconnect(){reconnectWithMode(false);}
        @JavascriptInterface public void reconnectCompatible(){reconnectWithMode(true);}
        private void reconnectWithMode(boolean temporaryCompatibility){
            runOnUiThread(()->{
                WebView target=screen;
                if(target==null||!visible||isFinishing()||reconnecting)return;
                reconnecting=true;
                if(nativeVideo!=null)nativeVideo.pause();
                io.execute(()->{
                    try{
                        JSONObject session=screenTicket(temporaryCompatibility);
                        runOnUiThread(()->{
                            reconnecting=false;
                            if(screen==target&&visible)deliverSession(session);
                        });
                    }catch(Exception failure){
                        String message=JSONObject.quote(error(failure));
                        runOnUiThread(()->{
                            reconnecting=false;
                            if(screen==target&&visible)target.evaluateJavascript("window.retryFailed&&window.retryFailed("+message+")",null);
                        });
                    }
                });
            });
        }
        @JavascriptInterface public void quality(String profile){if(!profile.equals("fast")&&!profile.equals("balanced")&&!profile.equals("detail"))return;getPreferences(0).edit().putString("stream_profile",profile).putString("stream_mode","auto").apply();reconnect();}
        @JavascriptInterface public void compatible(){getPreferences(0).edit().putString("stream_mode","vnc").apply();reconnect();}
        @JavascriptInterface public void fullscreen(boolean value){runOnUiThread(()->displayImmersive(value));}
        @JavascriptInterface public void leave(){runOnUiThread(()->closeScreen());}
        @JavascriptInterface public void rotate(){runOnUiThread(()->{boolean wide=getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;setRequestedOrientation(wide?ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);});}
    }
    private void applyScreenBars(){
        View decor=getWindow().getDecorView();
        if(Build.VERSION.SDK_INT>=30){getWindow().setDecorFitsSystemWindows(false);WindowInsetsController controls=getWindow().getInsetsController();if(controls!=null){controls.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);if(immersive)controls.hide(WindowInsets.Type.systemBars());else controls.show(WindowInsets.Type.systemBars());}}
        if(Build.VERSION.SDK_INT>=28){WindowManager.LayoutParams attrs=getWindow().getAttributes();attrs.layoutInDisplayCutoutMode=immersive?WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES:WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;getWindow().setAttributes(attrs);}
        decor.setSystemUiVisibility(immersive?(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION):(light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        if(immersive)decor.setPadding(0,0,0,0);decor.requestApplyInsets();
    }
    private void displayImmersive(boolean value){immersive=value;if(value&&screen!=null){android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);keyboard.hideSoftInputFromWindow(screen.getWindowToken(),0);}applyScreenBars();if(screen!=null)screen.evaluateJavascript("window.setFullscreenState&&window.setFullscreenState("+value+")",null);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus&&screen!=null&&immersive)applyScreenBars();}
    private InputStream asset(String path)throws IOException{if(!path.equals("screen.html")&&!path.equals("screen-vnc.html"))return getAssets().open(path);try(InputStream input=getAssets().open(path)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[4096];int n;while((n=input.read(bytes))!=-1)out.write(bytes,0,n);String html=out.toString("UTF-8").replace("__PC_WS_ORIGIN__",endpoint(PC).replace("http://","ws://"));return new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8));}}
    private void closeScreen(){if(screen==null||closingScreen)return;closingScreen=true;if(nativeVideo!=null){nativeVideo.pause();nativeVideo=null;}WebView old=screen;screen=null;currentSession=null;screenAsset="";immersive=false;applyScreenBars();old.removeJavascriptInterface("OrbitaDisplay");old.stopLoading();old.loadUrl("about:blank");if(old.getParent() instanceof android.view.ViewGroup)((android.view.ViewGroup)old.getParent()).removeView(old);old.destroy();record("Tela remota","Encerrada","A sessão foi encerrada neste aparelho.");setRequestedOrientation(previousOrientation);home();closingScreen=false;handler.removeCallbacks(poll);if(visible)handler.postDelayed(poll,10000);}
    @Override public void onBackPressed(){if(screen!=null){screen.evaluateJavascript("window.handleBack&&window.handleBack()",null);}else if(page!=0){page=0;home();}else super.onBackPressed();}
    private javax.crypto.SecretKey key()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(!ks.containsAlias("pc-remote")){KeyGenerator g=KeyGenerator.getInstance("AES","AndroidKeyStore");g.init(new KeyGenParameterSpec.Builder("pc-remote",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();}return (javax.crypto.SecretKey)ks.getKey("pc-remote",null);}
    private void saveToken(String value)throws Exception{Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());getPreferences(0).edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).putString("credential",Base64.encodeToString(c.doFinal(value.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP)).commit();}
    private String loadToken()throws Exception{String v=getPreferences(0).getString("credential","");if(v.isEmpty())return "";Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(getPreferences(0).getString("iv",""),Base64.NO_WRAP)));return new String(c.doFinal(Base64.decode(v,Base64.NO_WRAP)),StandardCharsets.UTF_8);}
}
