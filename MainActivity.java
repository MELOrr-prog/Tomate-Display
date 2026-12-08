package br.com.tomatedisplay;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.usb.*;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    static final String PERMISSION="br.com.tomatedisplay.USB_PERMISSION";
    static volatile String status="Pronto. Conecte o monitor por USB OTG.";
    static final AtomicBoolean busy=new AtomicBoolean(false);
    UsbManager usb; TextView log; int pending; SeekBar quality, rate;
    Handler ui=new Handler(Looper.getMainLooper());
    Runnable refresh=new Runnable(){public void run(){log.setText(status);ui.postDelayed(this,500);}};
    BroadcastReceiver receiver=new BroadcastReceiver(){public void onReceive(Context c,Intent i){
        if(PERMISSION.equals(i.getAction())) {
            int action=pending;pending=0;
            UsbDevice d=ArtDisplay.find(usb);
            if(d!=null&&usb.hasPermission(d)) { if(action!=0) runAction(action); }
            else status="Permissão USB negada ou monitor desconectado.";
        }
    }};
    @Override public void onCreate(Bundle state){super.onCreate(state);
        usb=(UsbManager)getSystemService(USB_SERVICE);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,new IntentFilter(PERMISSION),Context.RECEIVER_NOT_EXPORTED); else registerReceiver(receiver,new IntentFilter(PERMISSION));
        ScrollView sc=new ScrollView(this);LinearLayout root=new LinearLayout(this); root.setOrientation(1);root.setPadding(24,28,24,36);sc.addView(root);setContentView(sc);
        TextView title=new TextView(this);title.setText("Tomate Display Lab");title.setTextSize(26);root.addView(title);
        TextView info=new TextView(this);info.setText("v0.1 • experimental • ArtInChip 33C3:0E02\nApenas vídeo USB. Sem root, sem rede e sem caneta.\nPrimeiro diagnostique, depois teste uma imagem.");root.addView(info);
        button(root,"1. Listar USB",v->scan());
        button(root,"2. Ler parâmetros do monitor",v->begin(1));
        button(root,"3. Enviar imagem de teste",v->begin(2));
        quality=slider(root,"Qualidade JPEG",30,80,60);
        rate=slider(root,"Limite de FPS",1,30,12);
        button(root,"4. Espelhar tela",v->begin(3));
        button(root,"Parar espelhamento",v->{stopService(new Intent(this,MirrorService.class));});
        button(root,"Copiar diagnóstico",v->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Diagnóstico",status));Toast.makeText(this,"Copiado",Toast.LENGTH_SHORT).show();});
        log=new TextView(this);log.setTextIsSelectable(true);log.setTextSize(14);log.setPadding(0,20,0,0);root.addView(log);ui.post(refresh);
    }
    SeekBar slider(LinearLayout root,String label,int min,int max,int initial){TextView t=new TextView(this);root.addView(t);SeekBar s=new SeekBar(this);s.setMax(max-min);s.setProgress(initial-min);t.setText(label+": "+initial);s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean u){t.setText(label+": "+(p+min));}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});root.addView(s);return s;}
    void button(LinearLayout root,String text,View.OnClickListener l){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(l);root.addView(b);}
    void scan(){StringBuilder s=new StringBuilder("USB Host: "+getPackageManager().hasSystemFeature("android.hardware.usb.host")+"\n");for(UsbDevice d:usb.getDeviceList().values()){
        s.append(String.format(Locale.US,"%04X:%04X  %s  permissão=%s\n",d.getVendorId(),d.getProductId(),d.getProductName(),usb.hasPermission(d)));
        for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);s.append("  Interface ").append(f.getId()).append(" classe ").append(f.getInterfaceClass()).append("\n");for(int j=0;j<f.getEndpointCount();j++){UsbEndpoint e=f.getEndpoint(j);s.append(String.format(Locale.US,"    EP %02X tipo %d pacote %d\n",e.getAddress(),e.getType(),e.getMaxPacketSize()));}}
    }if(usb.getDeviceList().isEmpty())s.append("Nenhum dispositivo USB enumerado. Confira OTG, cabo e alimentação externa.");else if(ArtDisplay.find(usb)==null)s.append("Controlador 33C3:0E02 ausente.");status=s.toString();}
    void begin(int action){if(busy.get()||pending!=0){Toast.makeText(this,"Uma operação está em andamento.",Toast.LENGTH_SHORT).show();return;}UsbDevice d=ArtDisplay.find(usb);if(d==null){scan();return;}if(!usb.hasPermission(d)){pending=action;Intent i=new Intent(PERMISSION).setPackage(getPackageName());usb.requestPermission(d,PendingIntent.getBroadcast(this,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE));return;}runAction(action);}
    void runAction(int action){if(action==3){MediaProjectionManager p=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);startActivityForResult(p.createScreenCaptureIntent(),50);return;}if(!busy.compareAndSet(false,true))return;
        int q=quality.getProgress()+30;new Thread(()->{try(ArtDisplay d=new ArtDisplay(usb,ArtDisplay.find(usb))){status="Parâmetros: "+d.mode();if(action==2){d.authenticate();status="Autenticação concluída. Enviando teste…";Bitmap b=Bitmap.createBitmap(d.width,d.height,Bitmap.Config.ARGB_8888);try{Canvas c=new Canvas(b);c.drawColor(Color.BLACK);Paint p=new Paint();int[] colors={Color.RED,Color.GREEN,Color.BLUE,Color.WHITE};for(int x=0;x<4;x++){p.setColor(colors[x]);c.drawRect(x*d.width/4f,0,(x+1)*d.width/4f,d.height*.65f,p);}p.setColor(Color.WHITE);p.setTextSize(Math.max(12,d.height/18f));c.drawText("TOMATE USB TEST",20,d.height*.83f,p);d.frame(b,q);}finally{b.recycle();}status="Imagem enviada (sem confirmação visual). Confira o monitor.\n"+d.mode();}}catch(Exception e){status="Erro: "+e;}finally{busy.set(false);}}).start();}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request!=50)return;if(result!=RESULT_OK||data==null){status="Captura cancelada.";return;}DisplayMetrics dm=new DisplayMetrics();getWindowManager().getDefaultDisplay().getRealMetrics(dm);Intent i=new Intent(this,MirrorService.class).putExtra("result",result).putExtra("data",data).putExtra("width",dm.widthPixels).putExtra("height",dm.heightPixels).putExtra("dpi",dm.densityDpi).putExtra("quality",quality.getProgress()+30).putExtra("fps",rate.getProgress()+1);startForegroundService(i);}
    @Override protected void onDestroy(){ui.removeCallbacks(refresh);unregisterReceiver(receiver);super.onDestroy();}
}
