package com.vpnguard.app;
import android.Manifest;
import android.app.*;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.content.pm.*;
import android.net.VpnService;
import android.os.Bundle;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private LinearLayout root;
    private TextView status;
    private Spinner vpnSpinner;
    private final List<String> vpnPackages = new ArrayList<>();
    private final Map<String,CheckBox> checks = new LinkedHashMap<>();
    private final Map<String,Integer> snapshot = new HashMap<>();
    private boolean owner() { return dpm.isDeviceOwnerApp(getPackageName()) || dpm.isProfileOwnerApp(getPackageName()); }
    private void line(String s) { TextView t = new TextView(this); t.setText(s); t.setPadding(0,10,0,10); root.addView(t); }
    private void button(String s, Runnable r) { Button b = new Button(this); b.setText(s); b.setOnClickListener(v -> r.run()); root.addView(b); }
    private Map<String,Integer> installed() {
        Map<String,Integer> m = new HashMap<>();
        for (ApplicationInfo a : getPackageManager().getInstalledApplications(0)) m.put(a.packageName,a.uid);
        return m;
    }
    @Override public void onCreate(Bundle b) { super.onCreate(b); dpm=getSystemService(DevicePolicyManager.class); admin=new ComponentName(this,GuardAdmin.class); render(); }
    @Override public void onResume() { super.onResume(); if(status!=null) refreshStatus(); }
    private void render() {
        checks.clear(); vpnPackages.clear(); snapshot.clear(); snapshot.putAll(installed());
        ScrollView scroll = new ScrollView(this); root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        int p = (int)(16*getResources().getDisplayMetrics().density); root.setPadding(p,p,p,p); scroll.addView(root); setContentView(scroll);
        TextView title = new TextView(this); title.setText("VPN Guard · 0.2"); title.setTextSize(25); root.addView(title);
        status = new TextView(this); status.setPadding(0,p,0,p); root.addView(status); refreshStatus();
        line("Экспериментальная версия. Правила изменяются только после подтверждения. Новые приложения могут быть заблокированы до обновления правил.");
        if(!owner()) { line("Требуются права Device Owner или Profile Owner. Обычная установка APK не предоставляет этих прав. Не назначайте владельца на основном телефоне; проверяйте на отдельном эмуляторе. См. README."); }
        line("1. VPN-клиент");
        PackageManager pm = getPackageManager();
        Set<String> found = new TreeSet<>();
        for(ResolveInfo ri: pm.queryIntentServices(new Intent(VpnService.SERVICE_INTERFACE),0)) if(ri.serviceInfo!=null) found.add(ri.serviceInfo.packageName);
        vpnPackages.addAll(found); List<String> names=new ArrayList<>();
        for(String pkg:vpnPackages) names.add(label(pkg)+" · "+pkg);
        vpnSpinner=new Spinner(this); ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names); adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); vpnSpinner.setAdapter(adapter); root.addView(vpnSpinner);
        String savedVpn=getPreferences(0).getString("vpn","");
        if(vpnPackages.contains(savedVpn)) vpnSpinner.setSelection(vpnPackages.indexOf(savedVpn));
        if(vpnPackages.isEmpty()) line("Совместимый VPN-сервис не найден. Установите VPN-клиент в этом же профиле.");
        line("2. Приложения, которым запрещён интернет без VPN");
        Set<String> saved=getPreferences(0).getStringSet("protected",Collections.emptySet());
        List<ApplicationInfo> apps=pm.getInstalledApplications(0); apps.sort(Comparator.comparing(a -> label(a.packageName),String.CASE_INSENSITIVE_ORDER));
        for(ApplicationInfo a:apps) {
            if(a.uid%100000<10000 || a.packageName.equals(getPackageName()) || vpnPackages.contains(a.packageName) || pm.checkPermission(Manifest.permission.INTERNET,a.packageName)!=PackageManager.PERMISSION_GRANTED) continue;
            CheckBox c=new CheckBox(this); c.setText(label(a.packageName)+"\n"+a.packageName); c.setChecked(saved.contains(a.packageName)); checks.put(a.packageName,c); root.addView(c);
        }
        button("Применить системную защиту",this::prepareApply);
        button("Обновить список приложений",this::render);
        button("Отключить защиту",this::confirmDisable);
        line("Защита не отменяет доступ к локальным датчикам и не контролирует сетевые действия других приложений от имени защищённого приложения.");
    }
    private String label(String pkg) { try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString(); } catch(Exception e) { return pkg; } }
    private Set<String> selected() { Set<String> s=new HashSet<>(); for(Map.Entry<String,CheckBox> e:checks.entrySet()) if(e.getValue().isChecked()) s.add(e.getKey()); return s; }
    private void prepareApply() {
        if(!owner() || vpnSpinner.getSelectedItemPosition()<0) { error("Нет прав владельца или VPN-клиента."); return; }
        String vpn=vpnPackages.get(vpnSpinner.getSelectedItemPosition()); Set<String> chosen=selected();
        try {
            Map<String,Integer> current=installed(); if(!current.equals(snapshot)) { error("Список приложений изменился. Обновите список и повторите."); return; }
            Set<String> allow=Policy.exceptions(current,chosen,vpn);
            new AlertDialog.Builder(this).setTitle("Применить Lockdown?").setMessage("Выбрано: "+chosen.size()+". Исключений: "+allow.size()+". Приложения с общим UID защищаются вместе. Действующая конфигурация Always-on VPN может быть заменена. Продолжить?")
                .setNegativeButton("Отмена",null).setPositiveButton("Применить",(d,w)->apply(vpn,chosen,allow,current)).show();
        } catch(Exception e) { error(e.toString()); }
    }
    private void apply(String vpn,Set<String> chosen,Set<String> allow,Map<String,Integer> expected) {
        try {
            if(!installed().equals(expected)) throw new IllegalStateException("Список приложений изменился; обновите его.");
            dpm.setAlwaysOnVpnPackage(admin,vpn,true,allow);
            boolean verified=vpn.equals(dpm.getAlwaysOnVpnPackage(admin)) && dpm.isAlwaysOnVpnLockdownEnabled(admin) && allow.equals(dpm.getAlwaysOnVpnLockdownWhitelist(admin));
            if(!verified) throw new IllegalStateException("Системная политика не совпадает. Не полагайтесь на защиту.");
            getPreferences(0).edit().putString("vpn",vpn).putStringSet("protected",new HashSet<>(chosen)).apply();
            refreshStatus(); Toast.makeText(this,"Политика подтверждена системой; проверьте реальный трафик.",Toast.LENGTH_LONG).show();
        } catch(Exception e) { refreshStatus(); error("Не удалось подтвердить применение. Проверьте текущую системную политику. "+e); }
    }
    private void refreshStatus() {
        if(!owner()) { status.setText("Защита не настроена: нет прав владельца"); return; }
        try {
            String v=dpm.getAlwaysOnVpnPackage(admin); boolean lock=dpm.isAlwaysOnVpnLockdownEnabled(admin);
            Set<String> actual=dpm.getAlwaysOnVpnLockdownWhitelist(admin);
            String savedVpn=getPreferences(0).getString("vpn",""); Set<String> saved=getPreferences(0).getStringSet("protected",Collections.emptySet());
            boolean match=false;
            if(lock && v!=null && v.equals(savedVpn) && !saved.isEmpty()) { try { match=Policy.exceptions(installed(),saved,v).equals(actual); } catch(Exception ignored) {} }
            status.setText(!lock ? "Lockdown выключен" : (match ? "Lockdown настроен по сохранённому списку" : "Lockdown включён, список не подтверждён")+"\nVPN: "+v+"\nСостояние туннеля не проверено");
        } catch(Exception e) { status.setText("Не удалось проверить системную политику"); }
    }
    private void confirmDisable() {
        if(!owner()) { error("Нет прав владельца."); return; }
        new AlertDialog.Builder(this).setTitle("Отключить Lockdown?").setMessage("Защищённые приложения смогут выйти в интернет напрямую. Системная конфигурация Always-on VPN будет удалена.")
            .setNegativeButton("Отмена",null).setPositiveButton("Отключить",(d,w)->{ try { dpm.setAlwaysOnVpnPackage(admin,null,false); refreshStatus(); } catch(Exception e) { error(e.toString()); } }).show();
    }
    private void error(String s) { new AlertDialog.Builder(this).setTitle("Внимание").setMessage(s).setPositiveButton("OK",null).show(); }
}
