package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.*;
import android.os.*;
import android.provider.Settings;

public class BrightnessService extends Service implements SensorEventListener {
    public static final String PREF = "luma", STOP = "com.lumacontrol.android.STOP", DARKER="com.lumacontrol.android.DARKER", BRIGHTER="com.lumacontrol.android.BRIGHTER", CHANNEL="brightness";
    public static volatile boolean running=false;
    public static volatile float lux=Float.NaN;
    /** Set by Luma Panel's slider: jump straight to this % instead of easing. */
    public static volatile double jump=Double.NaN;
    private SharedPreferences prefs;
    private SensorManager sensors;
    private Sensor light;
    private PowerManager power;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean listening=false, registered=false, session=false;
    private double filtered=Double.NaN, current=0;
    private long lastTick=0;
    private boolean nightNow=false;
    private String lastText="";
    private final BroadcastReceiver screen = new BroadcastReceiver(){
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) sleep();
            else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) wake();
        }
    };
    private final Runnable tick=new Runnable(){ public void run(){
        if (!running || !listening) return;
        if (!Settings.System.canWrite(BrightnessService.this)) { stopSelf(); return; }
        long now=SystemClock.elapsedRealtime();
        double dt=Math.min(2, Math.max(.1,(now-lastTick)/1000.0)); lastTick=now;
        int min=prefs.getInt("min", 0), max=prefs.getInt("max", 100);
        if (max<min) max=min;
        nightNow=prefs.getBoolean("night",false) && Curve.inWindow(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), prefs.getInt("nightFrom",18), prefs.getInt("nightTo",7));
        int mode=prefs.getInt("mode",0);
        if(!Double.isNaN(jump)){ current=jump; jump=Double.NaN; }
        if (mode==0 && !Double.isNaN(filtered) || mode==1) {
            double target=mode==1 ? Math.max(min,Math.min(max,prefs.getInt("fixed",35))) : Curve.target(filtered,min,max,bias(prefs,filtered));
            // Night: lit room keeps the normal curve; in darkness/penumbra brightness drops further.
            if(mode==0 && nightNow) target=Curve.nightDim(target,filtered,min,prefs.getInt("nightDim",70));
            // Rate limited, gradual changes; no abrupt jumps between sensor readings.
            int speed=prefs.getInt("speed",1);
            double rate=speed==0?4:speed==2?20:9;
            double delta=target-current;
            if(current<min || current>max) current=Math.max(min,Math.min(max,current));
            else if (Math.abs(delta)>=1.2) current+=Math.signum(delta)*Math.min(Math.abs(delta),rate*dt);
            try {
                if(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,0)!=0)
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,0);
                int value=Curve.toSystem(current);
                int actual=Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128);
                if (Math.abs(value-actual)>=2) Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS,value);
            } catch(SecurityException e){ stopSelf(); return; }
        }
        refreshNotification();
        handler.postDelayed(this,400);
    }};
    @Override public void onCreate(){
        super.onCreate(); prefs=getSharedPreferences(PREF,MODE_PRIVATE);
        sensors=getSystemService(SensorManager.class); light=sensors.getDefaultSensor(Sensor.TYPE_LIGHT);
        power=getSystemService(PowerManager.class);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Control de brillo",NotificationManager.IMPORTANCE_LOW));
        IntentFilter f=new IntentFilter(); f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_SCREEN_ON);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(screen,f,Context.RECEIVER_NOT_EXPORTED); else registerReceiver(screen,f);
        registered=true;
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null && STOP.equals(intent.getAction())) { prefs.edit().putBoolean("enabled",false).apply(); stopSelf(); return START_NOT_STICKY; }
        if(intent!=null && (DARKER.equals(intent.getAction()) || BRIGHTER.equals(intent.getAction()))) {
            nudge(this, DARKER.equals(intent.getAction())?-5:5);
            if(!running) { stopSelf(); return START_NOT_STICKY; }
            lastText=""; refreshNotification(); return START_NOT_STICKY;
        }
        if(!session && Settings.System.canWrite(this)){
            prefs.edit().putInt("previousMode",Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,0)).putInt("previousBrightness",Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128)).commit();
            session=true;
        }
        Notification n=buildNotification();
        if(Build.VERSION.SDK_INT>=34) startForeground(10,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(10,n);
        // startForeground must run before any stopSelf() after startForegroundService(), or Android crashes the app.
        if(!Settings.System.canWrite(this)) { stopSelf(); return START_NOT_STICKY; }
        running=true;
        LumaWidget.update(this);
        if(power.isInteractive()) wake();
        return START_NOT_STICKY;
    }
    private void wake(){
        if(listening || !running) return;
        listening=true; filtered=Double.NaN; lux=Float.NaN;
        current=Curve.toPercent(Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128));
        if(light!=null) sensors.registerListener(this,light,SensorManager.SENSOR_DELAY_NORMAL);
        lastTick=SystemClock.elapsedRealtime(); handler.post(tick);
    }
    private void sleep(){ listening=false; sensors.unregisterListener(this); handler.removeCallbacks(tick); lux=Float.NaN; }
    private PendingIntent action(int code,String act){ return PendingIntent.getService(this,code,new Intent(this,BrightnessService.class).setAction(act),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT); }
    private String statusText(){
        boolean fixed=prefs.getInt("mode",0)==1;
        StringBuilder b=new StringBuilder(fixed?"Fijo":"Auto").append(" · ").append(Math.round(current)).append('%');
        if(!fixed && !Float.isNaN(lux)) b.append(" · ").append(Math.round(lux)).append(" lux");
        if(!fixed){ int bias=bias(prefs,lux); if(bias!=0) b.append(" · ").append(bias>0?"+":"").append(bias); }
        if(nightNow) b.append(" · 🌙");
        return b.toString();
    }
    private Notification buildNotification(){
        lastText=statusText();
        PendingIntent show=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        // One compact row, like a media player: status + darker / brighter / stop.
        android.widget.RemoteViews row=new android.widget.RemoteViews(getPackageName(),R.layout.notif_compact);
        row.setTextViewText(R.id.n_text,lastText);
        row.setOnClickPendingIntent(R.id.n_down,action(4,DARKER));
        row.setOnClickPendingIntent(R.id.n_up,action(5,BRIGHTER));
        row.setOnClickPendingIntent(R.id.n_stop,action(2,STOP));
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_sun)
            .setContentTitle("Luma Control").setContentText(lastText).setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setStyle(new Notification.DecoratedCustomViewStyle()).setCustomContentView(row).setCustomBigContentView(row).build();
    }
    private void refreshNotification(){
        if(!running || statusText().equals(lastText)) return;
        getSystemService(NotificationManager.class).notify(10,buildNotification());
        LumaWidget.update(this);
    }
    /** Darker/brighter step: moves the fixed % in fixed mode, or the bias in auto mode. */
    public static void nudge(Context c,int step){
        SharedPreferences p=c.getSharedPreferences(PREF,MODE_PRIVATE);
        if(p.getInt("mode",0)==1) p.edit().putInt("fixed",Math.max(0,Math.min(100,p.getInt("fixed",35)+step))).apply();
        else { int b=Math.max(-40,Math.min(40,bias(p,lux)+step)); p.edit().putInt(biasKey(lux),b).apply(); }
    }
    /** Smart correction: what you set with the bar is remembered for this kind of light only
     *  (dark room, indoor, bright indoor/shade, sun), so each situation learns its own level. */
    static String biasKey(double lx){ if(Double.isNaN(lx)) return "bias"; return lx<15?"biasDark":lx<250?"biasIn":lx<3000?"biasBright":"biasSun"; }
    static int bias(SharedPreferences p,double lx){ return p.getInt(biasKey(lx),p.getInt("bias",0)); }
    /** Starts or stops the service and remembers the choice for boot autostart. */
    public static void setEnabled(Context c, boolean on){
        c.getSharedPreferences(PREF,MODE_PRIVATE).edit().putBoolean("enabled",on).apply();
        Intent i=new Intent(c,BrightnessService.class);
        if(on) c.startForegroundService(i); else c.stopService(i);
    }
    @Override public void onSensorChanged(SensorEvent e){
        if(!listening || e.values.length==0 || !Float.isFinite(e.values[0])) return;
        lux=Math.max(0,e.values[0]);
        filtered=Double.isNaN(filtered)?lux:filtered*.72+lux*.28;
    }
    @Override public void onAccuracyChanged(Sensor s,int a){}
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onDestroy(){
        running=false; sleep(); LumaWidget.update(this); if(registered) unregisterReceiver(screen);
        if(session && Settings.System.canWrite(this)) {
            try { Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,prefs.getInt("previousBrightness",128)); Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,prefs.getInt("previousMode",0)); } catch(SecurityException ignored){}
        }
        stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy();
    }
}
