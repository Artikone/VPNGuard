package com.vpnguard.app;

import android.Manifest;
import android.app.*;
import android.app.admin.DevicePolicyManager;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private LinearLayout root, statusCard, filters;
    private TextView status, statusDetail, vpnText, count, footer, empty, applyButton;
    private EditText search;
    private ListView list;
    private AppsAdapter adapter;
    private final List<String> vpnPackages = new ArrayList<>();
    private final Map<String,Integer> snapshot = new HashMap<>();
    private final List<AppItem> apps = new ArrayList<>(), visible = new ArrayList<>();
    private final Set<String> draft = new HashSet<>();
    private String chosenVpn="", query="";
    private int filter=0;
    private boolean dark;
    private int bg, surface, ink, muted, green, softGreen, edge, amber, softAmber;
    private static final class AppItem {
        final ApplicationInfo info; final String name; final boolean system;
        AppItem(ApplicationInfo i,String n) { info=i; name=n; system=(i.flags & (ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0; }
    }
    private boolean owner() { return dpm.isDeviceOwnerApp(getPackageName()) || dpm.isProfileOwnerApp(getPackageName()); }
    private int dp(float v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    private int color(String s) { return Color.parseColor(s); }
    private void palette() {
        dark=(getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        bg=color(dark?"#101713":"#F3F7F3"); surface=color(dark?"#1B2520":"#FFFFFF"); ink=color(dark?"#EDF5EF":"#17291D");
        muted=color(dark?"#A5B8AA":"#52665A"); green=color(dark?"#83E7A0":"#176D3A"); softGreen=color(dark?"#233D2B":"#DBF1E0");
        edge=color(dark?"#33483A":"#DCE7DE"); amber=color(dark?"#FFD18A":"#865000"); softAmber=color(dark?"#3B3021":"#FFF1D8");
    }
    private GradientDrawable shape(int fill,int radius,int stroke) { GradientDrawable d=new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); if(stroke!=0)d.setStroke(dp(1),stroke); return d; }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l=new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView text(String s,int size,int c,boolean bold) { TextView t=new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(c); if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t; }
    private void add(LinearLayout parent,View v,int top) { LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2); p.topMargin=dp(top); parent.addView(v,p); }
    private TextView action(String s,boolean primary,Runnable run) {
        TextView t=text(s,14,primary?Color.WHITE:green,true); t.setGravity(Gravity.CENTER); t.setMinHeight(dp(44)); t.setPadding(dp(12),dp(8),dp(12),dp(8));
        t.setBackground(shape(primary?color("#176D3A"):softGreen,14,0)); t.setClickable(true); t.setFocusable(true); t.setOnClickListener(v->run.run()); return t;
    }
    private Map<String,Integer> installed() { Map<String,Integer> m=new HashMap<>(); for(ApplicationInfo a:getPackageManager().getInstalledApplications(0))m.put(a.packageName,a.uid); return m; }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b); dpm=getSystemService(DevicePolicyManager.class); admin=new ComponentName(this,GuardAdmin.class);
        palette(); chosenVpn=getPreferences(0).getString("draft_vpn",getPreferences(0).getString("vpn",""));
        draft.addAll(getPreferences(0).getStringSet("draft_protected",getPreferences(0).getStringSet("protected",Collections.emptySet())));
        if(b!=null){query=b.getString("query",""); filter=b.getInt("filter",0);}
        loadApps(); render();
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("query",query); b.putInt("filter",filter); }
    @Override public void onResume() { super.onResume(); if(status!=null){refreshStatus(); refreshFooter();} }
    private void saveDraft() { getPreferences(0).edit().putString("draft_vpn",chosenVpn).putStringSet("draft_protected",new HashSet<>(draft)).apply(); }
    private void loadApps() {
        snapshot.clear(); snapshot.putAll(installed()); vpnPackages.clear(); apps.clear();
        PackageManager pm=getPackageManager(); Set<String> found=new TreeSet<>();
        for(ResolveInfo ri:pm.queryIntentServices(new Intent(VpnService.SERVICE_INTERFACE),0))if(ri.serviceInfo!=null)found.add(ri.serviceInfo.packageName);
        vpnPackages.addAll(found); vpnPackages.sort(Comparator.comparing(this::label,String.CASE_INSENSITIVE_ORDER));
        if(!vpnPackages.contains(chosenVpn))chosenVpn=vpnPackages.size()==1?vpnPackages.get(0):"";
        for(ApplicationInfo a:pm.getInstalledApplications(0)){
            if(a.uid%100000<10000 || a.packageName.equals(getPackageName()) || vpnPackages.contains(a.packageName) || pm.checkPermission(Manifest.permission.INTERNET,a.packageName)!=PackageManager.PERMISSION_GRANTED)continue;
            apps.add(new AppItem(a,label(a.packageName)));
        }
        apps.sort(Comparator.comparing(a->a.name,String.CASE_INSENSITIVE_ORDER));
    }
    private void render() {
        getWindow().setStatusBarColor(bg); getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        root=column(); root.setBackgroundColor(bg); root.setPadding(dp(16),dp(10),dp(16),dp(8)); root.setFocusableInTouchMode(true); setContentView(root);
        LinearLayout header=row(); ImageView logo=new ImageView(this); logo.setImageResource(R.drawable.vpnguard_icon); header.addView(logo,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout heading=column(); heading.setPadding(dp(10),0,0,0); heading.addView(text("VPN Guard",23,ink,true)); heading.addView(text("Контроль доступа к сети",12,muted,false)); header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(action("Помощь",false,this::help),new LinearLayout.LayoutParams(-2,-2)); add(root,header,0);
        statusCard=column(); statusCard.setPadding(dp(13),dp(10),dp(13),dp(10)); status=text("",16,ink,true); statusDetail=text("",12,muted,false); add(statusCard,status,0); add(statusCard,statusDetail,4); add(root,statusCard,12);
        LinearLayout vpnCard=row(); vpnCard.setPadding(dp(13),dp(9),dp(13),dp(9)); vpnCard.setBackground(shape(surface,14,edge));
        LinearLayout vp=column(); vp.addView(text("1  ·  VPN-клиент",12,muted,true)); vpnText=text("",16,ink,true); add(vp,vpnText,3); vpnCard.addView(vp,new LinearLayout.LayoutParams(0,-2,1)); vpnCard.addView(text("Изменить ›",13,green,true)); vpnCard.setClickable(true); vpnCard.setFocusable(true); vpnCard.setOnClickListener(v->chooseVpn()); add(root,vpnCard,8);
        LinearLayout section=row(); section.addView(text("2  ·  Приложения",17,ink,true),new LinearLayout.LayoutParams(0,-2,1)); TextView reload=action("Обновить",false,()->{loadApps(); saveDraft(); refreshVpn(); refreshList(); refreshStatus();}); section.addView(reload,new LinearLayout.LayoutParams(-2,-2)); add(root,section,6);
        search=new EditText(this); search.setSingleLine(true); search.setTextSize(15); search.setTextColor(ink); search.setHintTextColor(muted); search.setHint("Поиск по названию или пакету"); search.setPadding(dp(13),0,dp(8),0); search.setBackgroundColor(Color.TRANSPARENT); search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); search.setText(query);
        LinearLayout searchRow=row(); searchRow.setBackground(shape(surface,13,edge)); searchRow.addView(search,new LinearLayout.LayoutParams(0,dp(44),1));
        TextView clear=action("×",false,()->search.setText("")); clear.setContentDescription("Очистить поиск"); searchRow.addView(clear,new LinearLayout.LayoutParams(dp(44),dp(44))); add(root,searchRow,4);
        filters=row(); add(root,filters,8); count=text("",12,muted,false); add(root,count,5);
        LinearLayout listBox=column(); listBox.setBackground(shape(surface,16,edge)); listBox.setClipToOutline(true);
        list=new ListView(this); list.setDivider(null); list.setCacheColorHint(Color.TRANSPARENT); list.setVerticalScrollBarEnabled(true); adapter=new AppsAdapter(); list.setAdapter(adapter);
        empty=text("Ничего не найдено",14,muted,false); empty.setGravity(Gravity.CENTER); listBox.addView(list,new LinearLayout.LayoutParams(-1,-1)); listBox.addView(empty,new LinearLayout.LayoutParams(-1,-1)); list.setEmptyView(empty);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,0,1); lp.topMargin=dp(6); root.addView(listBox,lp);
        footer=text("",12,muted,false); add(root,footer,8);
        LinearLayout bottom=row(); applyButton=action("Применить защиту",true,this::prepareApply); bottom.addView(applyButton,new LinearLayout.LayoutParams(0,dp(48),1));
        TextView more=action("⋯",false,this::more); more.setContentDescription("Дополнительные действия"); LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(52),dp(48)); mp.leftMargin=dp(8); bottom.addView(more,mp); add(root,bottom,5);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){} public void onTextChanged(CharSequence s,int st,int before,int c){query=s.toString(); refreshList();} public void afterTextChanged(Editable e){}});
        refreshVpn(); refreshFilters(); refreshList(); refreshStatus(); root.requestFocus();
    }
    private void refreshVpn(){vpnText.setText(chosenVpn.isEmpty()?"Выбрать VPN":label(chosenVpn));}
    private void chooseVpn(){
        if(vpnPackages.isEmpty()){error("VPN-клиенты не найдены. Установите совместимый VPN в этом же профиле."); return;}
        String[] names=new String[vpnPackages.size()]; for(int i=0;i<names.length;i++)names[i]=label(vpnPackages.get(i));
        new AlertDialog.Builder(this).setTitle("Выберите VPN-клиент").setSingleChoiceItems(names,vpnPackages.indexOf(chosenVpn),(d,i)->{chosenVpn=vpnPackages.get(i);saveDraft();refreshVpn();refreshFooter();d.dismiss();}).setNegativeButton("Отмена",null).show();
    }
    private void refreshFilters(){
        filters.removeAllViews(); String[] labels={"Все","Выбранные","Обычные","Системные"};
        for(int i=0;i<labels.length;i++){final int id=i; TextView chip=text(labels[i],12,filter==i?green:muted,true); chip.setGravity(Gravity.CENTER); chip.setMinHeight(dp(36)); chip.setBackground(shape(filter==i?softGreen:surface,12,filter==i?green:edge)); chip.setOnClickListener(v->{filter=id;refreshFilters();refreshList();}); chip.setFocusable(true); LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(36),1); if(i>0)p.leftMargin=dp(5);filters.addView(chip,p);}
    }
    private void refreshList(){
        visible.clear(); String q=query.trim().toLowerCase(Locale.ROOT);
        for(AppItem a:apps){String pkg=a.info.packageName;if(filter==1&&!draft.contains(pkg)||filter==2&&a.system||filter==3&&!a.system)continue;
            if(!q.isEmpty()&&!a.name.toLowerCase(Locale.ROOT).contains(q)&&!pkg.toLowerCase(Locale.ROOT).contains(q))continue;visible.add(a);}
        adapter.notifyDataSetChanged(); count.setText("Показано "+visible.size()+" из "+apps.size()+"  ·  Выбрано "+draft.size()); refreshFooter();
    }
    private void refreshFooter(){
        if(applyButton==null)return; boolean can=owner()&&!chosenVpn.isEmpty()&&!draft.isEmpty();
        applyButton.setEnabled(can); applyButton.setAlpha(can?1f:0.48f);
        footer.setText(!owner()?"Выбор сохранится, но защита недоступна без прав владельца.":chosenVpn.isEmpty()?"Сначала выберите VPN-клиент.":draft.isEmpty()?"Отметьте приложения, которым нужен VPN.":"Выбрано "+draft.size()+"  ·  Интернет без VPN будет ограничен после применения.");
    }
    private final class AppsAdapter extends BaseAdapter {
        public int getCount(){return visible.size();} public Object getItem(int i){return visible.get(i);} public long getItemId(int i){return i;}
        public View getView(int pos,View recycled,android.view.ViewGroup parent){
            AppItem a=visible.get(pos); String pkg=a.info.packageName; LinearLayout item=row(); item.setPadding(dp(12),dp(7),dp(8),dp(7)); item.setMinimumHeight(dp(60));
            ImageView icon=new ImageView(MainActivity.this); try{icon.setImageDrawable(a.info.loadIcon(getPackageManager()));}catch(Exception ignored){} item.addView(icon,new LinearLayout.LayoutParams(dp(38),dp(38)));
            LinearLayout labels=column(); labels.setPadding(dp(10),0,dp(5),0); TextView name=text(a.name,15,ink,true); name.setMaxLines(1); name.setEllipsize(TextUtils.TruncateAt.END); labels.addView(name);
            TextView detail=text(a.system?"Системное · "+pkg:pkg,11,muted,false); detail.setMaxLines(1);detail.setEllipsize(TextUtils.TruncateAt.END);labels.addView(detail);item.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            CheckBox check=new CheckBox(MainActivity.this); check.setButtonTintList(ColorStateList.valueOf(green));check.setContentDescription("Ограничить интернет без VPN: "+a.name);check.setChecked(draft.contains(pkg));item.addView(check,new LinearLayout.LayoutParams(dp(44),dp(44)));
            if(draft.contains(pkg))item.setBackgroundColor(softGreen);
            check.setOnCheckedChangeListener((b,on)->{if(on)draft.add(pkg);else draft.remove(pkg);saveDraft();refreshList();});
            item.setOnClickListener(v->check.setChecked(!check.isChecked())); return item;
        }
    }
    private void help(){
        new AlertDialog.Builder(this).setTitle("Как работает VPN Guard").setMessage("1. Выберите установленный VPN.\n\n2. Отметьте приложения: им будет запрещён прямой доступ к интернету без VPN.\n\n3. Нажмите «Применить защиту» и подтвердите изменение системных правил.\n\nДля этого необходим Device Owner или Profile Owner. Обычная установка не даёт этих прав. Не назначайте владельца на основном телефоне; проверяйте на отдельном эмуляторе.\n\nЭто экспериментальная версия: трафик не проверяется, VPN-соединение не гарантируется. GPS и запросы через другие приложения не блокируются.").setPositiveButton("Понятно",null).show();
    }
    private void more(){
        String[] options=owner()?new String[]{"Обновить список","Очистить выбор","Отключить защиту","Как это работает"}:new String[]{"Обновить список","Очистить выбор","Как это работает"};
        new AlertDialog.Builder(this).setTitle("Действия").setItems(options,(d,i)->{String s=options[i];if(s.equals("Обновить список")){loadApps();saveDraft();refreshVpn();refreshList();refreshStatus();}else if(s.equals("Очистить выбор")){draft.clear();saveDraft();refreshList();}else if(s.equals("Отключить защиту"))confirmDisable();else help();}).show();
    }
    private String label(String pkg) { try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;} }
    private Set<String> selected(){return new HashSet<>(draft);}
    private void prepareApply() {
        if(!owner() || chosenVpn.isEmpty()) { error("Нет прав владельца или VPN-клиента."); return; }
        String vpn=chosenVpn; Set<String> chosen=selected();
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
    private void refreshStatus(){
        if(!owner()){showStatus("Защита не активна","Нет прав владельца. Вы можете настроить список приложений.",false);return;}
        try{
            String v=dpm.getAlwaysOnVpnPackage(admin);boolean lock=dpm.isAlwaysOnVpnLockdownEnabled(admin);
            Set<String> actual=dpm.getAlwaysOnVpnLockdownWhitelist(admin);
            String savedVpn=getPreferences(0).getString("vpn",""); Set<String> saved=getPreferences(0).getStringSet("protected",Collections.emptySet());
            boolean match=false;
            if(lock&&v!=null&&v.equals(savedVpn)&&!saved.isEmpty()){try{match=Policy.exceptions(installed(),saved,v).equals(actual);}catch(Exception ignored){}}
            showStatus(!lock?"Защита выключена":match?"Правила применены":"Правила не подтверждены",!lock?"Выберите VPN и приложения.":label(v==null?"":v)+" · Трафик не проверен",match);
        }catch(Exception e){showStatus("Статус неизвестен","Не удалось проверить системные правила.",false);}
    }
    private void showStatus(String title,String detail,boolean good){statusCard.setBackground(shape(good?softGreen:softAmber,16,0));status.setTextColor(good?green:amber);status.setText(title);statusDetail.setTextColor(good?green:amber);statusDetail.setText(detail);}
    private void confirmDisable() {
        if(!owner()) { error("Нет прав владельца."); return; }
        new AlertDialog.Builder(this).setTitle("Отключить Lockdown?").setMessage("Защищённые приложения смогут выйти в интернет напрямую. Системная конфигурация Always-on VPN будет удалена.")
            .setNegativeButton("Отмена",null).setPositiveButton("Отключить",(d,w)->{ try { dpm.setAlwaysOnVpnPackage(admin,null,false); refreshStatus(); } catch(Exception e) { error(e.toString()); } }).show();
    }
    private void error(String s) { new AlertDialog.Builder(this).setTitle("Внимание").setMessage(s).setPositiveButton("OK",null).show(); }
}
