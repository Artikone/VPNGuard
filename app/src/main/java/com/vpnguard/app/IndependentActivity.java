package com.vpnguard.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.net.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import rikka.shizuku.Shizuku;

public final class IndependentActivity extends Activity {
    private SharedPreferences prefs;
    private final Set<String> selected=new HashSet<>();
    private final List<ApplicationInfo> apps=new ArrayList<>(), filtered=new ArrayList<>();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private TextView status, access, count, toggle;
    private EditText search;
    private ListView list;
    private BaseAdapter adapter;
    private boolean dark, pending=false, onlySelected=false;
    private int ink, muted, green, surface, bg;
    private final Runnable tick=new Runnable(){public void run(){refresh();ui.postDelayed(this,800);}};
    private final Shizuku.OnRequestPermissionResultListener permission=(code,result)->{
        if(code==71){boolean start=pending;pending=false;if(result==PackageManager.PERMISSION_GRANTED&&start)confirmStart();else refresh();}
    };
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView txt(String s,int size,int color){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);return v;}
    private TextView action(String s,Runnable r){TextView v=txt(s,15,Color.WHITE);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));v.setPadding(dp(10),dp(8),dp(10),dp(8));android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(0xff176d3a);d.setCornerRadius(dp(12));v.setBackground(d);v.setOnClickListener(w->r.run());return v;}
    private void add(LinearLayout l,View v,int gap){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);l.addView(v,p);}
    private String label(ApplicationInfo a){return getPackageManager().getApplicationLabel(a).toString();}
    private boolean locked(){return prefs.getBoolean("enabled",false)||prefs.getBoolean("journal",false);}
    private boolean permitted(){try{return Shizuku.pingBinder()&&Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED;}catch(Exception e){return false;}}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);prefs=getSharedPreferences(IndependentGuard.PREF,0);selected.addAll(prefs.getStringSet("selected",Collections.emptySet()));
        if(!prefs.contains("selected")){
            Set<String> old=getSharedPreferences("MainActivity",0).getStringSet("draft_protected",Collections.emptySet());selected.addAll(old);
        }
        dark=(getResources().getConfiguration().uiMode&android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        bg=dark?0xff101713:0xfff3f7f3;surface=dark?0xff1b2520:Color.WHITE;ink=dark?0xffedf5ef:0xff17291d;muted=dark?0xffa5b8aa:0xff52665a;green=dark?0xff83e7a0:0xff176d3a;
        Shizuku.addRequestPermissionResultListener(permission);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setPadding(dp(16),dp(12),dp(16),dp(8));root.setBackgroundColor(bg);root.setFocusableInTouchMode(true);setContentView(root);
        TextView title=txt("VPN Guard",24,ink);title.setTypeface(null,1);add(root,title,0);
        add(root,txt("Любой VPN · без конфигураций",13,muted),2);
        status=txt("",17,ink);status.setPadding(dp(12),dp(12),dp(12),dp(12));status.setBackgroundColor(surface);add(root,status,10);
        access=txt("",13,green);access.setPadding(0,dp(8),0,dp(8));access.setOnClickListener(v->authorize(false));add(root,access,1);
        search=new EditText(this);search.setSingleLine(true);search.setHint("Поиск приложений");search.setTextColor(ink);search.setHintTextColor(muted);add(root,search,3);
        CheckBox filter=new CheckBox(this);filter.setText("Только выбранные");filter.setTextColor(ink);filter.setOnCheckedChangeListener((b2,on)->{onlySelected=on;filter();});add(root,filter,0);
        count=txt("",12,muted);add(root,count,0);
        list=new ListView(this);list.setBackgroundColor(surface);list.setDividerHeight(1);
        adapter=new BaseAdapter(){
            public int getCount(){return filtered.size();} public Object getItem(int i){return filtered.get(i);} public long getItemId(int i){return i;}
            public View getView(int i,View unused,android.view.ViewGroup parent){
                ApplicationInfo a=filtered.get(i);LinearLayout row=new LinearLayout(IndependentActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(8),dp(6),dp(8),dp(6));
                ImageView icon=new ImageView(IndependentActivity.this);try{icon.setImageDrawable(a.loadIcon(getPackageManager()));}catch(Exception ignored){}row.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
                TextView name=txt(label(a),15,ink);name.setPadding(dp(10),0,0,0);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                CheckBox cb=new CheckBox(IndependentActivity.this);cb.setChecked(selected.contains(a.packageName));cb.setEnabled(!locked());row.addView(cb);
                cb.setOnCheckedChangeListener((v,on)->{if(locked())return;if(on)selected.add(a.packageName);else selected.remove(a.packageName);save();if(onlySelected)filter();else count();});
                row.setOnClickListener(v->{if(!locked())cb.setChecked(!cb.isChecked());});return row;
            }
        };
        list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        toggle=action("Включить мониторинг",()->{if(locked())stop();else authorize(true);});add(root,toggle,8);
        TextView help=txt("Ограничения и восстановление",13,green);help.setGravity(Gravity.CENTER);help.setPadding(0,dp(12),0,dp(6));help.setOnClickListener(v->help());add(root,help,0);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b2,int c){filter();}public void afterTextChanged(Editable e){}});
        root.requestFocus();
        new Thread(()->{
            ArrayList<ApplicationInfo> found=new ArrayList<>();for(ApplicationInfo a:getPackageManager().getInstalledApplications(0))if(IndependentGuard.eligible(this,a))found.add(a);
            found.sort(Comparator.comparing(this::label,String.CASE_INSENSITIVE_ORDER));
            runOnUiThread(()->{if(isDestroyed())return;apps.addAll(found);if(!locked()){Set<String> valid=new HashSet<>();for(ApplicationInfo a:apps)valid.add(a.packageName);selected.retainAll(valid);save();}filter();});
        },"load-apps").start();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},72);
    }
    private void save(){prefs.edit().putStringSet("selected",new HashSet<>(selected)).apply();}
    private void count(){count.setText("Выбрано "+selected.size()+" · показано "+filtered.size());}
    private void filter(){String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);filtered.clear();for(ApplicationInfo a:apps)if((!onlySelected||selected.contains(a.packageName))&&(label(a).toLowerCase(Locale.ROOT).contains(q)||a.packageName.toLowerCase(Locale.ROOT).contains(q)))filtered.add(a);adapter.notifyDataSetChanged();count();}
    private boolean lastLocked=false;
    private void refresh(){
        boolean l=locked();if(l!=lastLocked){lastLocked=l;adapter.notifyDataSetChanged();}
        status.setText(l?IndependentGuard.status:"Мониторинг выключен");
        access.setText(permitted()?"Shizuku: разрешение получено":"Shizuku: нажмите для настройки");
        toggle.setText(l?"Выключить и снять блокировку":"Включить мониторинг");
    }
    private void authorize(boolean start){
        if(start&&selected.isEmpty()){message("Выберите хотя бы одно приложение.");return;}
        if(!Shizuku.pingBinder()){new AlertDialog.Builder(this).setTitle("Запустите Shizuku").setMessage("Установите Shizuku и запустите службу через беспроводную отладку. Затем вернитесь сюда.").setPositiveButton("Открыть Shizuku",(d,w)->{
            Intent i=getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");if(i!=null)startActivity(i);else message("Установите Shizuku из официального источника.");
        }).setNegativeButton("Отмена",null).show();return;}
        if(permitted()){if(start)confirmStart();else {if(prefs.getBoolean("enabled",false))try{startForegroundService(new Intent(this,IndependentGuard.class));}catch(Exception ignored){}refresh();}return;}
        try{pending=start;Shizuku.requestPermission(71);}catch(Exception e){pending=false;message("Не удалось запросить разрешение Shizuku.");}
    }
    private void confirmStart(){
        new AlertDialog.Builder(this).setTitle("Включить выборочную блокировку?").setMessage("VPN Guard использует системную цепочку firewall 3. Не запускайте одновременно другие приложения, управляющие этой цепочкой. В вашем VPN отключите обход для выбранных приложений. При смене сети возможна краткая утечка; гарантия отсутствия утечек не предоставляется.").setNegativeButton("Отмена",null).setPositiveButton("Включить",(d,w)->{
            save();prefs.edit().putBoolean("enabled",true).commit();IndependentGuard.status="Проверка системных правил";
            try{startForegroundService(new Intent(this,IndependentGuard.class));}catch(Exception e){prefs.edit().putBoolean("enabled",false).commit();message("Android не разрешил запуск мониторинга.");}refresh();
        }).show();
    }
    private void stop(){try{startForegroundService(new Intent(this,IndependentGuard.class).setAction(IndependentGuard.STOP));}catch(Exception e){message("Не удалось снять блокировку. Запустите Shizuku и повторите.");}}
    private void message(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show();}
    private void help(){message("Приложение не создаёт VPN. При отсутствии подтверждённого Android VPN оно применяет правила системного firewall для выбранных приложений. Доступность команд зависит от прошивки. При остановке Shizuku или сервиса защита не подтверждена; правила могут сохраняться. Для снятия запустите Shizuku и нажмите «Выключить и снять блокировку». При перезагрузке требуется повторный запуск Shizuku и мониторинга. Это экспериментальная защита: не гарантирует отсутствие окна утечки или маршрутизацию приложений через VPN.");}
    @Override public void onStart(){super.onStart();ui.post(tick);}
    @Override public void onStop(){ui.removeCallbacks(tick);super.onStop();}
    @Override public void onDestroy(){Shizuku.removeRequestPermissionResultListener(permission);super.onDestroy();}
}
