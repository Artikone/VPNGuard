package com.vpnguard.app;

import android.Manifest;
import android.app.*;
import android.os.Build;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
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
    private static final int IMPORT=71, CONSENT=72;
    private boolean receiverRegistered=false, importing=false;
    private final BroadcastReceiver changes=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){refreshStatus();refreshFooter();}};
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
    private boolean active(){return !Arrays.asList("OFF","FAILED").contains(GuardVpnService.state);}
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
        super.onCreate(b);
        palette(); chosenVpn=getPreferences(0).getString("draft_vpn",getPreferences(0).getString("vpn",""));
        draft.addAll(getPreferences(0).getStringSet("draft_protected",getPreferences(0).getStringSet("protected",Collections.emptySet())));
        if(b!=null){query=b.getString("query",""); filter=b.getInt("filter",0);}
        loadApps(); render();
        if(b==null)receiveShare(getIntent());
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("query",query); b.putInt("filter",filter); }
    @Override public void onStart(){super.onStart();if(!receiverRegistered){if(Build.VERSION.SDK_INT>=33)registerReceiver(changes,new IntentFilter(GuardVpnService.CHANGE),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changes,new IntentFilter(GuardVpnService.CHANGE));receiverRegistered=true;}}
    @Override public void onStop(){if(receiverRegistered){unregisterReceiver(changes);receiverRegistered=false;}super.onStop();}
    @Override public void onResume(){super.onResume();if(status!=null){refreshStatus();refreshFooter();}}
    private void saveDraft() { getPreferences(0).edit().putString("draft_vpn",chosenVpn).putStringSet("draft_protected",new HashSet<>(draft)).apply(); }
    private void loadApps() {
        snapshot.clear(); snapshot.putAll(installed()); vpnPackages.clear(); apps.clear();
        PackageManager pm=getPackageManager(); Set<String> found=new TreeSet<>();
        for(ResolveInfo ri:pm.queryIntentServices(new Intent(VpnService.SERVICE_INTERFACE),0))if(ri.serviceInfo!=null)found.add(ri.serviceInfo.packageName);
        vpnPackages.addAll(found); vpnPackages.sort(Comparator.comparing(this::label,String.CASE_INSENSITIVE_ORDER));
        vpnPackages.remove(getPackageName());
        if(!vpnPackages.contains(chosenVpn))chosenVpn="";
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
        LinearLayout vp=column(); vp.addView(text("1  ·  Выбор VPN",12,muted,true)); vpnText=text("",16,ink,true); add(vp,vpnText,3); vpnCard.addView(vp,new LinearLayout.LayoutParams(0,-2,1)); vpnCard.addView(text("Настроить ›",13,green,true)); vpnCard.setClickable(true); vpnCard.setFocusable(true); vpnCard.setOnClickListener(v->chooseVpn()); add(root,vpnCard,8);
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
    private void refreshVpn(){vpnText.setText(chosenVpn.isEmpty()?(ConfigStore.exists(this)?"Встроенный VPN · настроен":"Встроенный AmneziaWG"):label(chosenVpn)+" · внешний VPN");}
    private void chooseVpn(){
        if(active()||importing){error("Сначала отключите встроенный VPN или завершите импорт.");return;}
        loadApps();
        List<String> options=new ArrayList<>(); options.add("Встроенный AmneziaWG");
        for(String pkg:vpnPackages)options.add(label(pkg));
        new AlertDialog.Builder(this).setTitle("Выберите VPN").setSingleChoiceItems(options.toArray(new String[0]),chosenVpn.isEmpty()?0:vpnPackages.indexOf(chosenVpn)+1,(d,i)->{chosenVpn=i==0?"":vpnPackages.get(i-1);saveDraft();refreshVpn();refreshList();refreshStatus();d.dismiss();if(i==0)configureBuiltIn();}).setNegativeButton("Отмена",null).show();
    }
    private void configureBuiltIn(){
        if(active()||importing){error("Настройки нельзя менять во время подключения или импорта.");return;}
        new AlertDialog.Builder(this).setTitle("Настройка один раз")
            .setMessage("Android не позволяет читать ключи из другого приложения. Передайте настройки один раз: через меню «Поделиться», вставкой текста или выбором архива. Повторно вводить их не нужно.")
            .setPositiveButton("Вставить текст",(d,w)->pasteConfig())
            .setNeutralButton("Выбрать файл",(d,w)->openConfigFile())
            .setNegativeButton("Отмена",null).show();
    }
    private void openConfigFile(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,IMPORT);
    }
    private void pasteConfig(){
        EditText field=new EditText(this);
        field.setHint("[Interface] …");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128*1024)});
        field.setMinLines(5);field.setMaxLines(9);
        if(Build.VERSION.SDK_INT>=26)field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Вставьте конфигурацию")
            .setMessage("Вставьте текст, полученный у вашего VPN-провайдера. Ключи будут храниться только в приложении.")
            .setView(field).setPositiveButton("Сохранить",(d,w)->{byte[] raw=field.getText().toString().getBytes(StandardCharsets.UTF_8);field.setText("");importBytes(raw);})
            .setNegativeButton("Отмена",(d,w)->field.setText("")).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->field.setText(""));
        dialog.show();
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);receiveShare(i);}
    private void receiveShare(Intent i){
        if(i==null||!Intent.ACTION_SEND.equals(i.getAction()))return;
        android.net.Uri uri=null;
        try{uri=i.getParcelableExtra(Intent.EXTRA_STREAM);}catch(Exception ignored){}
        final android.net.Uri source=uri;
        final CharSequence shared=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        setIntent(new Intent(this,MainActivity.class));
        if(active()||importing){error("Отключите VPN Guard перед изменением настроек. При отключении прямой интернет возможен.");return;}
        if(source==null&&shared==null)return;
        new AlertDialog.Builder(this).setTitle("Получены настройки VPN")
            .setMessage("Проверить и сохранить переданные настройки? Существующая конфигурация будет заменена только после успешной проверки.")
            .setNegativeButton("Отмена",null).setPositiveButton("Проверить",(d,w)->{
                if(source!=null)importUri(source);else if(shared.length()<=128*1024)importBytes(shared.toString().getBytes(StandardCharsets.UTF_8));else error("Слишком большой текст.");
            }).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK)return;
        if(request==CONSENT){launchTunnel();return;}
        if(request==IMPORT&&data!=null&&data.getData()!=null)importUri(data.getData());
    }
    private void importUri(android.net.Uri uri){
        if(active()||importing)return;
        if(!"content".equals(uri.getScheme())){error("Этот источник не поддерживается.");return;}
        beginImport(()->{
            try(InputStream source=getContentResolver().openInputStream(uri)){
                if(source==null)throw new IOException();
                try(BufferedInputStream in=new BufferedInputStream(source)){
                    in.mark(4);int first=in.read(),second=in.read();in.reset();
                    if(first==80&&second==75){
                        try(ZipInputStream zip=new ZipInputStream(new BoundedInput(in,2*1024*1024))){
                            byte[] config=null;int entries=0,total=0;
                            ZipEntry entry;
                            try{
                                while((entry=zip.getNextEntry())!=null){
                                    if(++entries>32)throw new IOException("Too many entries");
                                    byte[] raw=ConfigStore.readLimited(zip);total+=raw.length;
                                    if(total>512*1024){Arrays.fill(raw,(byte)0);throw new IOException("Archive too large");}
                                    if(!entry.isDirectory()&&entry.getName().toLowerCase(Locale.ROOT).endsWith(".conf")){
                                        if(config!=null){Arrays.fill(raw,(byte)0);throw new IOException("Multiple configs");}
                                        config=raw;
                                    }else Arrays.fill(raw,(byte)0);
                                    zip.closeEntry();
                                }
                                if(config==null)throw new IOException("No config");
                                byte[] result=config;config=null;return result;
                            }finally{if(config!=null)Arrays.fill(config,(byte)0);}
                        }
                    }
                    return ConfigStore.readLimited(in);
                }
            }
        });
    }
    private static final class BoundedInput extends FilterInputStream{
        private int remaining;
        BoundedInput(InputStream in,int max){super(in);remaining=max;}
        @Override public int read()throws IOException{if(remaining<=0)throw new IOException("Archive too large");int r=super.read();if(r>=0)remaining--;return r;}
        @Override public int read(byte[] b,int off,int len)throws IOException{if(len==0)return 0;if(remaining<=0)throw new IOException("Archive too large");int r=super.read(b,off,Math.min(len,remaining));if(r>0)remaining-=r;return r;}
    }
    private interface ConfigSource{byte[] read()throws Exception;}
    private void importBytes(byte[] raw){
        if(active()||importing||raw.length>128*1024){Arrays.fill(raw,(byte)0);error("Не удалось принять настройки.");return;}
        beginImport(()->raw);
    }
    private void beginImport(ConfigSource source){
        importing=true;refreshFooter();
        new Thread(()->{
            byte[] raw=null;boolean ok=false;String reason="";
            try{raw=source.read();TunnelConfig.parse(raw);ConfigStore.save(this,raw);ok=true;}
            catch(Exception|LinkageError e){reason="Multiple configs".equals(e.getMessage())?"В архиве несколько туннелей.":e instanceof IllegalArgumentException && Arrays.asList("Нужен один Peer","Нет адреса VPN-сервера","Нужны IPv4 Address и AllowedIPs = 0.0.0.0/0","Для IPv6 нужен адрес интерфейса IPv6","В конфигурации нужен DNS","IPv6 DNS без IPv6 маршрута","Скрипты не поддерживаются").contains(e.getMessage())?e.getMessage():raw!=null&&new String(raw,StandardCharsets.UTF_8).trim().startsWith("vpn://")?"Ключ Amnezia Premium vpn:// требует отдельного движка импорта.": "Формат или параметры не поддерживаются текущим движком ("+e.getClass().getSimpleName()+").";}
            finally{if(raw!=null)Arrays.fill(raw,(byte)0);}
            final boolean success=ok; final String detail=reason;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;importing=false;refreshVpn();refreshFooter();
                if(success){Toast.makeText(this,"Настройки сохранены. Повторный импорт не нужен.",Toast.LENGTH_LONG).show();}
                else error(detail+" Предыдущие настройки не изменены.");
            });
        },"config-import").start();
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
        if(applyButton==null)return;
        if(!chosenVpn.isEmpty()&&!active()){applyButton.setText("Открыть "+label(chosenVpn));applyButton.setEnabled(!importing);applyButton.setAlpha(importing?0.48f:1f);footer.setText("Внешний VPN: блокировка выбранных приложений не обеспечивается.");return;}
        boolean on=active(), has=ConfigStore.exists(this); String st=GuardVpnService.state;
        boolean can=!importing&&(on?!"STARTING".equals(st)&&!"STOPPING".equals(st):has&&!draft.isEmpty());
        applyButton.setText(on?"BLOCKED".equals(st)?"Проверить / отключить":"Отключить VPN":"Подключить и защитить");
        applyButton.setEnabled(can);applyButton.setAlpha(can?1f:0.48f);
        footer.setText(importing?"Проверка конфигурации…":on?"Активный список: "+GuardVpnService.protectedCount+" · изменения после переподключения.":!has?"Передайте настройки VPN один раз.":draft.isEmpty()?"Выберите приложения, которым нужен VPN.":"Выбрано "+draft.size()+" · остальные идут напрямую.");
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
        new AlertDialog.Builder(this).setTitle("Как подключить VPN Guard").setMessage("1. Передайте настройки через «Поделиться» (если доступно у провайдера), вставьте текст или выберите конфигурацию/ZIP с одним туннелем. Не отправляйте ключи другим людям.\n\n2. Отметьте нужные приложения.\n\n3. Нажмите «Подключить и защитить» и подтвердите запрос Android на VPN. Это заменит другой активный VPN.\n\nПока наш VPN-интерфейс работает, выбранные приложения идут через туннель. При потере связи с сервером пакеты не должны уходить напрямую. При остановке VPN Guard, смене VPN или перезагрузке прямой интернет возможен. Защита от таких событий без системного Lockdown невозможна.\n\nGPS, локальные датчики и запросы через другие приложения не блокируются.").setPositiveButton("Понятно",null).show();
    }
    private void more(){
        if(importing){error("Сначала завершите импорт.");return;}
        String[] options=active()?new String[]{"Обновить список","Очистить выбор","Повторить подключение","Отключить VPN","Как это работает"}:new String[]{"Обновить список","Очистить выбор","Удалить конфигурацию","Как это работает"};
        new AlertDialog.Builder(this).setTitle("Действия").setItems(options,(d,i)->{String s=options[i];if(s.equals("Обновить список")){loadApps();saveDraft();refreshVpn();refreshList();refreshStatus();}else if(s.equals("Очистить выбор")){draft.clear();saveDraft();refreshList();}else if(s.equals("Повторить подключение"))retry();else if(s.equals("Отключить VPN"))confirmDisable();else if(s.equals("Удалить конфигурацию")){new AlertDialog.Builder(this).setTitle("Удалить локальную конфигурацию?").setNegativeButton("Отмена",null).setPositiveButton("Удалить",(x,y)->{ConfigStore.delete(this);refreshVpn();refreshFooter();}).show();}else help();}).show();
    }
    private String label(String pkg) { try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;} }
    private Set<String> selected(){return new HashSet<>(draft);}
    private void prepareApply(){
        if(!chosenVpn.isEmpty()&&!active()){Intent launch=getPackageManager().getLaunchIntentForPackage(chosenVpn);if(launch==null){error("Откройте VPN вручную.");return;}try{startActivity(launch);}catch(Exception e){error("Не удалось открыть VPN.");}return;}
        if(active()){if("BLOCKED".equals(GuardVpnService.state)){new AlertDialog.Builder(this).setTitle("Связь с VPN не подтверждена").setMessage("VPN-интерфейс удерживается. Повторить запуск движка или отключить VPN?").setPositiveButton("Повторить",(d,w)->retry()).setNegativeButton("Отключить",(d,w)->confirmDisable()).setNeutralButton("Отмена",null).show();}else confirmDisable();return;}
        if(draft.isEmpty()||!ConfigStore.exists(this)||importing)return;
        try{
            if(!installed().equals(snapshot)){error("Список приложений изменился. Обновите список.");return;}
            for(String p:draft)if(!snapshot.containsKey(p)){error("Одно из выбранных приложений отсутствует. Очистите выбор и отметьте снова.");return;}
            new AlertDialog.Builder(this).setTitle("Подключить VPN Guard?").setMessage("Выбрано "+draft.size()+". VPN Guard заменит текущий VPN в этом профиле. До подключения и после остановки сервиса прямой интернет возможен.").setNegativeButton("Отмена",null).setPositiveButton("Подключить",(d,w)->{try{Intent i=VpnService.prepare(this);if(i!=null)startActivityForResult(i,CONSENT);else launchTunnel();}catch(Exception ex){error("Android не разрешил запуск VPN.");}}).show();
        }catch(Exception e){error("Не удалось проверить список приложений.");}
    }
    private void launchTunnel(){
        try{Intent i=new Intent(this,GuardVpnService.class).setAction(GuardVpnService.START).putStringArrayListExtra(GuardVpnService.APPS,new ArrayList<>(draft));startForegroundService(i);GuardVpnService.state="STARTING";refreshStatus();refreshFooter();}catch(Exception e){error("Не удалось запустить VPN. Проверьте разрешение Android.");}
    }
    private void retry(){try{startForegroundService(new Intent(this,GuardVpnService.class).setAction(GuardVpnService.RETRY));}catch(Exception e){error("Не удалось повторить подключение.");}}
    private void refreshStatus(){
        if(!chosenVpn.isEmpty()&&!active()){showStatus("Защита VPN Guard не включена","Выбран внешний VPN. Его подключение и блокировка трафика не подтверждены.",false);return;}
        String s=GuardVpnService.state;
        showStatus(GuardVpnService.label(s),"ONLINE".equals(s)?"Обмен ключами подтверждён; проверка утечек не выполнена.":"BLOCKED".equals(s)?"Связь не подтверждена. VPN-интерфейс удерживается.":"STARTING".equals(s)?"Дождитесь подключения.":"WAIT".equals(s)?"Ожидается ответ сервера.":"FAILED".equals(s)?"VPN не запущен. Прямой интернет возможен.":"Подключите VPN для выбранных приложений.", "ONLINE".equals(s));
    }
    private void showStatus(String title,String detail,boolean good){statusCard.setBackground(shape(good?softGreen:softAmber,16,0));status.setTextColor(good?green:amber);status.setText(title);statusDetail.setTextColor(good?green:amber);statusDetail.setText(detail);}
    private void confirmDisable(){
        new AlertDialog.Builder(this).setTitle("Отключить VPN?").setMessage("После отключения выбранные приложения смогут выходить в интернет напрямую.").setNegativeButton("Отмена",null).setPositiveButton("Отключить",(d,w)->{startService(new Intent(this,GuardVpnService.class).setAction(GuardVpnService.STOP));refreshStatus();refreshFooter();}).show();
    }
    private void error(String s) { new AlertDialog.Builder(this).setTitle("Внимание").setMessage(s).setPositiveButton("OK",null).show(); }
}
