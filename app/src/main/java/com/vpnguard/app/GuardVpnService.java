package com.vpnguard.app;

import android.app.*;
import android.content.*;
import android.content.pm.ApplicationInfo;
import android.os.*;
import android.net.VpnService;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.amnezia.awg.GoBackend;
import org.amnezia.awg.config.Config;
import org.amnezia.awg.config.InetNetwork;
import org.amnezia.awg.config.InetEndpoint;

public final class GuardVpnService extends VpnService {
    static final String START="com.vpnguard.START", STOP="com.vpnguard.STOP", RETRY="com.vpnguard.RETRY";
    static final String CHANGE="com.vpnguard.STATUS", APPS="apps";
    private static final String CHANNEL="guard_vpn";
    static volatile String state="OFF";
    static volatile int protectedCount=0;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private ParcelFileDescriptor tun;
    private int handle=-1;
    private boolean libraryLoaded=false;
    private volatile boolean destroyed=false;
    private Config config;
    private Set<String> selected=Collections.emptySet();
    private long started=0;
    @Override public void onCreate(){
        super.onCreate();
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"VPN Guard",NotificationManager.IMPORTANCE_LOW));
        worker.scheduleWithFixedDelay(this::checkHandshake,3,3,TimeUnit.SECONDS);
    }
    private Notification notification(String s){
        Intent i=new Intent(this,MainActivity.class);
        PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("VPN Guard").setContentText(s).setContentIntent(pi).setOngoing(true).setOnlyAlertOnce(true).build();
    }
    private void update(String s){
        state=s;sendBroadcast(new Intent(CHANGE).setPackage(getPackageName()));
        if(!destroyed)getSystemService(NotificationManager.class).notify(42,notification(label(s)));
    }
    static String label(String s){
        switch(s){case "STARTING":return "Подключение";case "WAIT":return "Туннель создан, ожидается связь";
        case "ONLINE":return "Недавний обмен ключами";case "BLOCKED":return "Туннель удерживается, связь недоступна";
        case "FAILED":return "Защита не включена";case "STOPPING":return "Отключение";default:return "VPN выключен";}
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        String a=intent.getAction();
        if(STOP.equals(a)){update("STOPPING");worker.execute(()->{cleanup();update("OFF");stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});return START_NOT_STICKY;}
        startForeground(42,notification("Подключение"));
        if(RETRY.equals(a)){worker.execute(()->{if(tun!=null&&handle<0&&config!=null)startEngine();});return START_NOT_STICKY;}
        ArrayList<String> names=intent.getStringArrayListExtra(APPS);
        if(START.equals(a)&&names!=null){state="STARTING";worker.execute(()->startTunnel(new HashSet<>(names)));}
        else stopSelf();
        return START_NOT_STICKY;
    }
    private void startTunnel(Set<String> names){
        if(tun!=null||destroyed)return;
        byte[] raw=null;
        try{
            if(names.isEmpty()||names.contains(getPackageName()))throw new IllegalArgumentException();
            int ownUid=getApplicationInfo().uid;
            for(String p:names){ApplicationInfo ai=getPackageManager().getApplicationInfo(p,0);if(ai.uid==ownUid||ai.uid%100000<10000)throw new IllegalArgumentException();}
            raw=ConfigStore.load(this);config=TunnelConfig.parse(raw);
            selected=names;
            Builder b=new Builder().setSession("VPN Guard").setBlocking(true).setMtu(config.getInterface().getMtu().orElse(1280)).setMetered(false);
            for(String p:names)b.addAllowedApplication(p);
            boolean ipv6=false;
            for(InetNetwork n:config.getInterface().getAddresses()){b.addAddress(n.getAddress(),n.getMask());if(n.getAddress() instanceof Inet6Address)ipv6=true;}
            if(!ipv6)b.addAddress("fd00:5647:1::1",128);
            b.addRoute("0.0.0.0",0);b.addRoute("::",0);
            for(InetAddress dns:config.getInterface().getDnsServers())b.addDnsServer(dns);
            tun=b.establish();
            if(tun==null)throw new IllegalStateException();
            protectedCount=names.size();update("BLOCKED");
            startEngine();
        }catch(Exception|LinkageError e){if(tun!=null)update("BLOCKED");else{protectedCount=0;update("FAILED");stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}}
        finally{if(raw!=null)Arrays.fill(raw,(byte)0);}
    }
    private void startEngine(){
        if(destroyed||tun==null||config==null||handle>=0)return;
        try{
            if(!libraryLoaded){System.loadLibrary("am-go");libraryLoaded=true;}
            InetEndpoint.setResolver(new InetEndpoint.SystemResolver());
            if(config.getPeers().get(0).getEndpoint().get().getResolved(true,this).isEmpty())throw new IllegalStateException();
            String settings=config.toAwgQuickStringResolved(false,false,true,this);
            int fd=ParcelFileDescriptor.dup(tun.getFileDescriptor()).detachFd();
            handle=GoBackend.awgTurnOn("VPNGuard",fd,settings,getFilesDir().getAbsolutePath());
            if(handle<0)throw new IllegalStateException();
            int v4=GoBackend.awgGetSocketV4(handle),v6=GoBackend.awgGetSocketV6(handle);
            if((v4<0&&v6<0)||(v4>=0&&!protect(v4))||(v6>=0&&!protect(v6)))throw new IllegalStateException();
            started=System.currentTimeMillis();update("WAIT");
        }catch(Exception|LinkageError e){stopEngine();update("BLOCKED");}
    }
    private void checkHandshake(){
        if(destroyed||tun==null||handle<0)return;
        try{
            String info=GoBackend.awgGetConfig(handle);
            long last=0;
            if(info!=null)for(String line:info.split("\\n"))if(line.startsWith("last_handshake_time_sec="))last=Math.max(last,Long.parseLong(line.substring("last_handshake_time_sec=".length())));
            long now=System.currentTimeMillis()/1000;
            String s=last>0&&now>=last&&now-last<180?"ONLINE":System.currentTimeMillis()-started<30000?"WAIT":"BLOCKED";
            if(!s.equals(state))update(s);
        }catch(Exception|LinkageError e){if(!"BLOCKED".equals(state))update("BLOCKED");}
    }
    private void stopEngine(){if(handle>=0){int h=handle;handle=-1;try{GoBackend.awgTurnOff(h);}catch(Exception|LinkageError ignored){}}}
    private void cleanup(){stopEngine();if(tun!=null){try{tun.close();}catch(Exception ignored){}tun=null;}config=null;selected=Collections.emptySet();protectedCount=0;}
    @Override public void onRevoke(){state="OFF";protectedCount=0;sendBroadcast(new Intent(CHANGE).setPackage(getPackageName()));stopSelf();super.onRevoke();}
    @Override public void onDestroy(){
        destroyed=true;state="OFF";protectedCount=0;sendBroadcast(new Intent(CHANGE).setPackage(getPackageName()));
        worker.execute(this::cleanup);worker.shutdown();super.onDestroy();
    }
}
