package com.lumacontrol.android;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity {
    private static final int BG=0xff10151c,CARD=0xff1b2530,FG=0xfff1f5f6,MUTED=0xffaab9c5,ACCENT=0xffa9e7b5;
    private SharedPreferences prefs;
    private TextView panelStatus;
    private TextView status,reading,permission,preview;
    private Button toggle;
    private Fx.Glow glow;
    private SeekBar minBar,maxBar,biasBar,fixedBar;
    private LinearLayout root;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){update();handler.postDelayed(this,500);}};
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void add(LinearLayout parent,View v,int top){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(top);parent.addView(v,lp);}
    private LinearLayout panel(String title){LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(16),dp(18),dp(16));p.setBackground(shape(CARD,20));add(root,p,14);if(!title.isEmpty())add(p,text(title,17,FG,true),0);return p;}
    private Button button(String label){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(FG);b.setTextSize(15);return b;}
    @Override public void onCreate(Bundle b){super.onCreate(b);if(Welcome.fresh(this)){startActivity(new Intent(this,WelcomeActivity.class));finish();return;}prefs=getSharedPreferences(BrightnessService.PREF,MODE_PRIVATE);if(!prefs.getBoolean("v2",false))prefs.edit().putInt("min",0).putInt("max",100).putInt("nightFrom",18).putBoolean("night",true).putBoolean("v2",true).apply();
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(20),dp(20),dp(20),dp(30));scroll.addView(root);setContentView(scroll);
        add(root,text("LUMA CONTROL  /  01",12,ACCENT,true),0);add(root,text("Tu brillo, a tu ritmo.",30,FG,true),8);
        add(root,text("Control ambiental personalizado",15,MUTED,false),4);
        LinearLayout live=panel("");glow=new Fx.Glow(live,0xffffd166,20);live.setForeground(glow);status=text("Desactivado",14,ACCENT,true);add(live,status,0);reading=text("—",36,FG,true);add(live,reading,6);preview=text("",14,MUTED,false);add(live,preview,4);
        toggle=button("Activar control");toggle.setBackground(shape(ACCENT,14));toggle.setTextColor(BG);add(live,toggle,16);toggle.setOnClickListener(v->toggle());
        permission=text("",13,MUTED,false);add(live,permission,10);Button grant=button("Permitir modificar ajustes");add(live,grant,6);grant.setOnClickListener(v->grant());
        LinearLayout m=panel("Modo de funcionamiento");RadioGroup modes=new RadioGroup(this);modes.setOrientation(RadioGroup.VERTICAL);
        RadioButton auto=new RadioButton(this);auto.setId(View.generateViewId());auto.setText("Automático · sensor de luz");modes.addView(auto);RadioButton fixed=new RadioButton(this);fixed.setId(View.generateViewId());fixed.setText("Fijo · bloquear brillo del sistema");modes.addView(fixed);add(m,modes,5);modes.check(prefs.getInt("mode",0)==0?auto.getId():fixed.getId());modes.setOnCheckedChangeListener((g,id)->{prefs.edit().putInt("mode",id==auto.getId()?0:1).apply();});
        fixedBar=slider(m,"Brillo fijo","fixed",0,100,35,"%");
        LinearLayout limits=panel("Límites de brillo");add(limits,text("Define el intervalo que Luma puede usar.",13,MUTED,false),5);
        minBar=slider(limits,"Mínimo","min",0,95,0,"%");maxBar=slider(limits,"Máximo","max",5,100,100,"%");
        LinearLayout adapt=panel("Adaptación ambiental");biasBar=slider(adapt,"Más oscuro / más claro","bias",-40,40,0," puntos");
        add(adapt,text("Velocidad de transición",14,FG,true),14);RadioGroup speeds=new RadioGroup(this);speeds.setOrientation(RadioGroup.VERTICAL);String[] names={"Suave · 4 puntos/s","Normal · 9 puntos/s","Rápida · 20 puntos/s"};int[] ids=new int[3];for(int i=0;i<3;i++){RadioButton r=new RadioButton(this);ids[i]=View.generateViewId();r.setId(ids[i]);r.setText(names[i]);speeds.addView(r);}add(adapt,speeds,2);speeds.check(ids[Math.max(0,Math.min(2,prefs.getInt("speed",1)))]);speeds.setOnCheckedChangeListener((g,id)->{for(int i=0;i<ids.length;i++)if(ids[i]==id)prefs.edit().putInt("speed",i).apply();});
        LinearLayout profiles=panel("Perfiles rápidos");String[] labels={"Noche · 5–25%","Interior · 8–65%","Exterior · 15–100%","Restablecer · 0–100%"};int[][] vals={{5,25,-4},{8,65,0},{15,100,5},{0,100,0}};for(int i=0;i<labels.length;i++){final int[] a=vals[i];Button p=button(labels[i]);add(profiles,p,3);p.setOnClickListener(v->{int oldMin=prefs.getInt("min",0);if(a[1]<oldMin){minBar.setProgress(a[0]);maxBar.setProgress(a[1]-5);}else{maxBar.setProgress(a[1]-5);minBar.setProgress(a[0]);}biasBar.setProgress(a[2]+40);LumaWidget.update(this);});}
        LinearLayout auto2=panel("Automatización");
        add(auto2,check("Iniciar al encender el teléfono","autostart"),6);
        add(auto2,text("Si el control estaba activo, se reactiva tras reiniciar.",13,MUTED,false),2);
        add(auto2,check("Noche inteligente","night"),14);
        add(auto2,text("En estas horas, con la luz del cuarto encendida el brillo sigue la luz normal; al apagarla (penumbra) baja mucho más.",13,MUTED,false),2);
        slider(auto2,"Desde","nightFrom",0,23,18,":00");slider(auto2,"Hasta","nightTo",0,23,7,":00");slider(auto2,"Bajar en penumbra","nightDim",0,100,70,"%");
        add(auto2,text("También puedes añadir el mosaico «Luma Control» en Ajustes rápidos.",13,MUTED,false),12);
        LinearLayout pn=panel("Luma Panel (notificaciones)");
        add(pn,text("Tu propio panel al deslizar desde el borde superior: botones rápidos, brillo de Luma, música y notificaciones condensadas.",13,MUTED,false),5);
        panelStatus=text("",13,ACCENT,true);add(pn,panelStatus,10);
        Button acc=button("1. Activar Luma Panel (Accesibilidad)");add(pn,acc,6);acc.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        Button nls=button("2. Permitir acceso a notificaciones");add(pn,nls,6);nls.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        Button cust=button("🎨  Personalizar panel");cust.setBackground(shape(ACCENT,14));cust.setTextColor(BG);add(pn,cust,12);cust.setOnClickListener(v->startActivity(new Intent(this,PanelSettingsActivity.class)));
        add(pn,text("Botones rápidos (filas, orden, forma), colores, fondo, historial, apps ocultas, gestos y zona de apertura. También desde el ⚙ del panel. Puedes añadir el mosaico «Luma Panel» en Ajustes rápidos.",12,MUTED,false),4);
        add(pn,text("Si Android dice «ajuste restringido»: Ajustes › Apps › Luma Control › menú ⋮ › Permitir ajustes restringidos, y vuelve a intentarlo.",12,MUTED,false),8);
        LinearLayout notes=panel("Información");add(notes,text("Funciona sin internet ni root. El sensor se pausa con la pantalla apagada. Al detener Luma se intenta restaurar el ajuste anterior. Algunos videos, aplicaciones y funciones del fabricante pueden controlar el brillo por separado.",14,MUTED,false),8);
        Button help=button("Copia de seguridad, ayuda e invitar");add(notes,help,8);help.setOnClickListener(v->startActivity(new Intent(this,HelpActivity.class)));
        Button restore=button("Recuperar brillo automático de Android");add(notes,restore,8);restore.setOnClickListener(v->{if(!Settings.System.canWrite(this)){grant();return;}BrightnessService.setEnabled(this,false);handler.postDelayed(()->{if(Settings.System.canWrite(this))Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,1);},600);});
    }
    private SeekBar slider(LinearLayout p,String title,String key,int lo,int hi,int def,String unit){TextView label=text("",14,FG,true);add(p,label,15);SeekBar bar=new SeekBar(this);bar.setMax(hi-lo);int initial=prefs.getInt(key,def);bar.setProgress(initial-lo);label.setText(title+"  ·  "+initial+unit);add(p,bar,2);bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){} public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int progress,boolean user){int val=progress+lo;if(key.equals("min")&&val>prefs.getInt("max",100)){b.setProgress(prefs.getInt("max",100)-lo);return;}if(key.equals("max")&&val<prefs.getInt("min",0)){b.setProgress(prefs.getInt("min",0)-lo);return;}prefs.edit().putInt(key,val).apply();label.setText(title+"  ·  "+val+unit);update();}});return bar;}
    private CheckBox check(String label,String key){CheckBox c=new CheckBox(this);c.setText(label);c.setTextColor(FG);c.setTextSize(15);c.setChecked(prefs.getBoolean(key,false));c.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean(key,on).apply());return c;}
    private void grant(){startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())));}
    private void toggle(){if(BrightnessService.running){BrightnessService.setEnabled(this,false);return;}if(!Settings.System.canWrite(this)){grant();return;}if(prefs.getInt("mode",0)==0 && getSystemService(SensorManager.class).getDefaultSensor(Sensor.TYPE_LIGHT)==null){Toast.makeText(this,"No se encontró sensor de luz. Usa modo fijo.",Toast.LENGTH_LONG).show();return;}if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},1);return;}BrightnessService.setEnabled(this,true);}
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] results){super.onRequestPermissionsResult(req,permissions,results);if(req==1&&Settings.System.canWrite(this))BrightnessService.setEnabled(this,true);}
    private void update(){if(status==null)return;if(panelStatus!=null){boolean pa=PanelService.instance!=null,pl=NotifListener.instance!=null;panelStatus.setText((pa?"✓ Panel activo":"○ Panel inactivo")+"   ·   "+(pl?"✓ Notificaciones":"○ Sin acceso a notificaciones"));}boolean active=BrightnessService.running;status.setText(active?"●  CONTROL ACTIVO":"○  CONTROL DESACTIVADO");int brightness=Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128);reading.setText(Curve.toPercent(brightness)+"%  de brillo");glow.level(Curve.toPercent(brightness)/100f);float lux=BrightnessService.lux;preview.setText(Float.isNaN(lux)?"Luz ambiental: —":"Luz ambiental: "+Math.round(lux)+" lux");toggle.setText(active?"Detener control":"Activar control");permission.setText(Settings.System.canWrite(this)?"Permiso de ajustes concedido":"Se necesita permiso para controlar el brillo del sistema.");}
    @Override protected void onResume(){super.onResume();if(!BrightnessService.running&&prefs.getBoolean("enabled",false)&&Settings.System.canWrite(this))BrightnessService.setEnabled(this,true);/* it was on: the language change restarts the app */if(!isFinishing())Update.auto(this);handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
}
