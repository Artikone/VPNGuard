package com.vpnguard.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.*;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;

public final class IndependentGuard extends Service {
    static final String PREF="independent_guard", STOP="stop";
    static volatile String status="Мониторинг выключен";
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile IBinder shell;
    private volatile boolean closed=false, stopping=false;
    private volatile boolean bound=false;
    private boolean ready=false;
    private Set<String> selected=Collections.emptySet(), owned=new HashSet<>();
    private boolean journal=false, chainWasOn=false;
    private ConnectivityManager cm;
    private SharedPreferences prefs;
    private long checked=0;
    private Boolean lastBlock=null;
    private Shizuku.UserServiceArgs args;
    private final Runnable reconnect=()->bindShell();
    private final Shizuku.OnBinderReceivedListener received=()->main.post(reconnect);
    private final Shizuku.OnBinderDeadListener dead=()->{shell=null;bound=false;publish("Shizuku остановлен · защита не подтверждена");};
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){shell=b;submit(()->{ready=false;reconcile(true);});}
        public void onServiceDisconnected(ComponentName n){shell=null;publish("Нет связи с Shizuku · защита не подтверждена");}
    };
    private final ConnectivityManager.NetworkCallback network=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network n){submit(()->reconcile(false));}
        @Override public void onLost(Network n){submit(()->reconcile(false));}
        @Override public void onCapabilitiesChanged(Network n,NetworkCapabilities c){submit(()->reconcile(false));}
    };
    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();prefs=getSharedPreferences(PREF,0);cm=getSystemService(ConnectivityManager.class);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("independent","VPN Guard",NotificationManager.IMPORTANCE_LOW));
        args=new Shizuku.UserServiceArgs(new ComponentName(this,FirewallShell.class)).processNameSuffix("firewall").daemon(false).version(7);
        Shizuku.addBinderReceivedListenerSticky(received);Shizuku.addBinderDeadListener(dead);
        try{cm.registerDefaultNetworkCallback(network);}catch(RuntimeException e){publish("Мониторинг сети недоступен");}
        worker.scheduleWithFixedDelay(()->reconcile(false),2,2,TimeUnit.SECONDS);
    }
    private void submit(Runnable r){if(!closed)try{worker.execute(r);}catch(RejectedExecutionException ignored){}}
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,IndependentActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,"independent").setSmallIcon(android.R.drawable.ic_lock_lock).setContentTitle("VPN Guard").setContentText(s).setStyle(new Notification.BigTextStyle().bigText(s)).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build();
    }
    private void publish(String s){if(s.equals(status))return;status=s;if(!closed)getSystemService(NotificationManager.class).notify(43,notification(s));}
    @Override public int onStartCommand(Intent i,int flags,int id){
        startForeground(43,notification("Проверка разрешений и правил"));
        if(i!=null&&STOP.equals(i.getAction())){stopping=true;prefs.edit().putBoolean("enabled",false).commit();submit(this::restore);}
        else if(prefs.getBoolean("enabled",false)){submit(()->reconcile(true));}
        else {stopping=true;submit(this::restore);}
        bindShell();return START_STICKY;
    }
    private void bindShell(){
        if(closed||bound||!Shizuku.pingBinder())return;
        try{if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED){publish("Выдайте разрешение Shizuku");return;}
            Shizuku.bindUserService(args,connection);bound=true;
        }catch(Exception e){publish("Не удалось подключить Shizuku");}
    }
    private String cmd(String op,String pkg)throws Exception{
        IBinder b=shell;if(b==null||!b.pingBinder())throw new IllegalStateException("Нет связи с Shizuku");
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{in.writeInterfaceToken(FirewallShell.DESCRIPTOR);in.writeString(op);in.writeString(pkg);
            if(!b.transact(IBinder.FIRST_CALL_TRANSACTION,in,out,0))throw new IllegalStateException("Сервис не отвечает");
            out.readException();return out.readString();
        }finally{in.recycle();out.recycle();}
    }
    private boolean chain()throws Exception{
        String x=cmd("chain",null);if("chain:enabled".equals(x))return true;if("chain:disabled".equals(x))return false;
        throw new IllegalStateException("Эта прошивка не поддерживает чтение firewall");
    }
    private boolean denied(String p)throws Exception{
        String x=cmd("get",p);if((p+":deny").equals(x))return true;if((p+":allow").equals(x))return false;
        throw new IllegalStateException("Не удалось проверить правило");
    }
    private void saveJournal()throws Exception{
        if(!prefs.edit().putBoolean("journal",journal).putBoolean("chain_was_on",chainWasOn).putStringSet("owned",new HashSet<>(owned)).commit())throw new IllegalStateException("Не удалось сохранить состояние");
    }
    private void readJournal(){
        journal=prefs.getBoolean("journal",false);chainWasOn=prefs.getBoolean("chain_was_on",false);owned=new HashSet<>(prefs.getStringSet("owned",Collections.emptySet()));
    }
    static boolean eligible(Context c,ApplicationInfo a){
        if(a.uid<10000||a.uid>=100000||a.packageName.equals(c.getPackageName())||a.packageName.equals("moe.shizuku.privileged.api")||a.packageName.startsWith("com.android.")||a.packageName.startsWith("com.samsung.android."))return false;
        PackageManager pm=c.getPackageManager();
        if((a.flags&ApplicationInfo.FLAG_SYSTEM)!=0||pm.checkPermission(android.Manifest.permission.INTERNET,a.packageName)!=PackageManager.PERMISSION_GRANTED)return false;
        String[] same=pm.getPackagesForUid(a.uid);if(same==null||same.length!=1)return false;
        return pm.queryIntentServices(new Intent(VpnService.SERVICE_INTERFACE).setPackage(a.packageName),0).isEmpty();
    }
    private void init()throws Exception{
        readJournal();selected=new HashSet<>(prefs.getStringSet("selected",Collections.emptySet()));
        if(selected.isEmpty())throw new IllegalStateException("Не выбраны приложения");
        for(String p:selected)if(!eligible(this,getPackageManager().getApplicationInfo(p,0)))throw new IllegalStateException("Выбор приложений изменился");
        boolean current=chain();
        if(!journal){
            // Do not change rules owned by another firewall. Only currently allowed apps are ours.
            for(String p:selected)if(denied(p))throw new IllegalStateException("У приложения уже есть стороннее правило firewall");
            chainWasOn=current;owned=new HashSet<>(selected);journal=true;saveJournal();
        }else if(!owned.equals(selected))throw new IllegalStateException("Сначала восстановите прежние правила");
        for(String p:owned)if(!denied(p))cmd("block",p);
        if(!current)cmd("chain-on",null);
        verify(true);lastBlock=true;checked=SystemClock.elapsedRealtime();ready=true;
    }
    private void verify(boolean block)throws Exception{
        if(!chain())throw new IllegalStateException("Системный firewall выключен");
        for(String p:owned)if(denied(p)!=block)throw new IllegalStateException("Правило не подтверждено");
    }
    private boolean vpnReady(){
        try{
            Network n=cm.getActiveNetwork();NetworkCapabilities c=n==null?null:cm.getNetworkCapabilities(n);
            return c!=null&&c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)&&c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)&&c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        }catch(Exception e){return false;}
    }
    private void reconcile(boolean force){
        if(closed)return;if(stopping){restore();return;}
        if(!prefs.getBoolean("enabled",false))return;
        if(shell==null){publish("Запустите Shizuku · защита не подтверждена");main.post(reconnect);return;}
        try{
            if(!ready)init();
            boolean block=!vpnReady();
            if(force||lastBlock==null||block!=lastBlock||SystemClock.elapsedRealtime()-checked>=30000){
                if(!chain())cmd("chain-on",null);
                for(String p:owned){
                    // Recheck before each allow, never open the remaining apps after a detected loss.
                    if(!block&&!vpnReady()){block=true;break;}
                    if(denied(p)!=block)cmd(block?"block":"allow",p);
                }
                if(block||!vpnReady()){block=true;for(String p:owned)if(!denied(p))cmd("block",p);}
                verify(block);lastBlock=block;checked=SystemClock.elapsedRealtime();
            }
            publish(block?"VPN отсутствует / не подтверждён · правила блокировки проверены":"VPN обнаружен · правила открыты (маршрут приложений не проверен)");
        }catch(Exception e){ready=false;lastBlock=null;publish("Ошибка firewall · защита не подтверждена");}
    }
    private void restore(){
        if(closed)return;readJournal();
        try{
            if(journal){
                if(shell==null){publish("Для снятия блокировки запустите Shizuku");main.post(reconnect);return;}
                for(String p:owned){
                    try{getPackageManager().getApplicationInfo(p,0);}catch(PackageManager.NameNotFoundException e){continue;}
                    if(denied(p))cmd("allow",p);if(denied(p))throw new IllegalStateException("Правило осталось");
                }
                if(!chainWasOn&&chain()){cmd("chain-off",null);if(chain())throw new IllegalStateException("Firewall не выключен");}
                owned.clear();journal=false;saveJournal();
            }
            status="Мониторинг выключен";closed=true;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
        }catch(Exception e){publish("Не удалось снять правила · повторите после запуска Shizuku");}
    }
    @Override public void onDestroy(){
        closed=true;Shizuku.removeBinderReceivedListener(received);Shizuku.removeBinderDeadListener(dead);
        try{cm.unregisterNetworkCallback(network);}catch(Exception ignored){}
        if(bound)try{Shizuku.unbindUserService(args,connection,true);}catch(Exception ignored){}
        worker.shutdownNow();super.onDestroy();
        if(prefs.getBoolean("enabled",false))status="Сервис остановлен · защита не подтверждена";
    }
}
