package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.hardware.*;
import android.os.*;
import android.provider.Settings;

public class BrightnessService extends Service implements SensorEventListener {
    public static final String PREF = "luma", STOP = "com.lumacontrol.android.STOP", CHANNEL="brightness";
    public static volatile boolean running=false;
    public static volatile float lux=Float.NaN;
    private SharedPreferences prefs;
    private SensorManager sensors;
    private Sensor light;
    private PowerManager power;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean listening=false, registered=false, session=false;
    private double filtered=Double.NaN, current=0;
    private long lastTick=0;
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
        int min=prefs.getInt("min", 8), max=prefs.getInt("max", 78);
        if (max<min) max=min;
        if (prefs.getBoolean("night",false) && Curve.inWindow(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), prefs.getInt("nightFrom",22), prefs.getInt("nightTo",7))) {
            max=Math.min(max, prefs.getInt("nightMax",30)); min=Math.min(min,max);
        }
        int mode=prefs.getInt("mode",0);
        if (mode==0 && !Double.isNaN(filtered) || mode==1) {
            double target=mode==1 ? Math.max(min,Math.min(max,prefs.getInt("fixed",35))) : Curve.target(filtered,min,max,prefs.getInt("bias",0));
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
        if(!session && Settings.System.canWrite(this)){
            prefs.edit().putInt("previousMode",Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,0)).putInt("previousBrightness",Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,128)).commit();
            session=true;
        }
        Intent open=new Intent(this,MainActivity.class);
        PendingIntent show=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,BrightnessService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(com.lumacontrol.android.R.drawable.ic_sun).setContentTitle("Luma Control activo").setContentText("Gestionando el brillo de la pantalla").setContentIntent(show).setOngoing(true).addAction(new Notification.Action.Builder(null,"Detener",stop).build()).build();
        if(Build.VERSION.SDK_INT>=34) startForeground(10,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(10,n);
        // startForeground must run before any stopSelf() after startForegroundService(), or Android crashes the app.
        if(!Settings.System.canWrite(this)) { stopSelf(); return START_NOT_STICKY; }
        running=true;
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
        running=false; sleep(); if(registered) unregisterReceiver(screen);
        if(session && Settings.System.canWrite(this)) {
            try { Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,prefs.getInt("previousBrightness",128)); Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS_MODE,prefs.getInt("previousMode",0)); } catch(SecurityException ignored){}
        }
        stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy();
    }
}
