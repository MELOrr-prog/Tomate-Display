package br.com.tomatedisplay;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.*;
import android.hardware.usb.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import java.nio.ByteBuffer;

public class MirrorService extends Service {
    HandlerThread thread;Handler worker;ArtDisplay display;MediaProjection projection;VirtualDisplay virtual;ImageReader reader;Bitmap output;Bitmap source;Canvas canvas;Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);long last;int fps,quality,dpi;boolean ownsBusy;volatile boolean stopping;
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){if(i==null){stopSelf();return START_NOT_STICKY;}if(thread!=null)return START_NOT_STICKY;
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);nm.createNotificationChannel(new NotificationChannel("mirror","Espelhamento USB",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,"mirror").setSmallIcon(android.R.drawable.ic_menu_camera).setContentTitle("Tomate Display Lab").setContentText("Captura de tela ativa • abra o app para parar").setContentIntent(open).setOngoing(true).build());
        if(!MainActivity.busy.compareAndSet(false,true)){stopSelf();return START_NOT_STICKY;}ownsBusy=true;
        thread=new HandlerThread("Tomate USB");thread.start();worker=new Handler(thread.getLooper());worker.post(()->startMirror(i));return START_NOT_STICKY;}
    void startMirror(Intent i){try{quality=i.getIntExtra("quality",60);fps=i.getIntExtra("fps",12);dpi=i.getIntExtra("dpi",160);UsbManager usb=(UsbManager)getSystemService(USB_SERVICE);display=new ArtDisplay(usb,ArtDisplay.find(usb));MainActivity.status="Autenticando: "+display.mode();display.authenticate();if(stopping)return;
        Intent data=i.getParcelableExtra("data");projection=((MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE)).getMediaProjection(i.getIntExtra("result",0),data);if(projection==null)throw new IllegalStateException("Captura não autorizada");
        projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){stopSelf();}@Override public void onCapturedContentResize(int w,int h){if(!stopping&&virtual!=null&&w>0&&h>0)try{resize(w,h);}catch(Exception e){fail(e);}}},worker);
        output=Bitmap.createBitmap(display.width,display.height,Bitmap.Config.ARGB_8888);canvas=new Canvas(output);
        int w=i.getIntExtra("width",1080),h=i.getIntExtra("height",1920);makeReader(w,h);virtual=projection.createVirtualDisplay("Tomate Mirror",reader.getWidth(),reader.getHeight(),dpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,worker);
        if(virtual==null)throw new IllegalStateException("Display virtual não criado");MainActivity.status="Espelhamento em execução.\n"+display.mode()+"\nLimite: "+fps+" FPS";
    }catch(Exception e){fail(e);}}
    void makeReader(int w,int h){double scale=Math.min(1,1920.0/Math.max(w,h));reader=ImageReader.newInstance(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),PixelFormat.RGBA_8888,2);reader.setOnImageAvailableListener(this::frame,worker);}
    void resize(int w,int h){ImageReader previous=reader;makeReader(w,h);virtual.resize(reader.getWidth(),reader.getHeight(),dpi);virtual.setSurface(reader.getSurface());previous.close();}
    void frame(ImageReader r){if(r!=reader||stopping)return;try(Image im=r.acquireLatestImage()){if(im==null)return;long now=SystemClock.elapsedRealtime();if(now-last<1000/Math.max(1,fps))return;last=now;
        Image.Plane p=im.getPlanes()[0];int w=im.getWidth(),h=im.getHeight(),stride=p.getRowStride()/4;ByteBuffer buf=p.getBuffer();if(p.getPixelStride()!=4||stride<w)throw new IllegalStateException("Layout de captura não suportado");
        if(source==null||source.getWidth()!=stride||source.getHeight()!=h){if(source!=null)source.recycle();source=Bitmap.createBitmap(stride,h,Bitmap.Config.ARGB_8888);}buf.rewind();if(buf.remaining()<stride*h*4){ByteBuffer padded=ByteBuffer.allocate(stride*h*4);padded.put(buf);padded.rewind();source.copyPixelsFromBuffer(padded);}else source.copyPixelsFromBuffer(buf);
        float scale=Math.min((float)output.getWidth()/w,(float)output.getHeight()/h);float dw=w*scale,dh=h*scale;float x=(output.getWidth()-dw)/2,y=(output.getHeight()-dh)/2;canvas.drawColor(Color.BLACK);canvas.drawBitmap(source,new Rect(0,0,w,h),new RectF(x,y,x+dw,y+dh),paint);display.frame(output,quality);
    }catch(Exception e){fail(e);}}
    void fail(Exception e){MainActivity.status="Erro de espelhamento: "+e;stopping=true;stopSelf();}
    @Override public void onDestroy(){stopping=true;if(worker!=null){worker.post(()->{if(virtual!=null)virtual.release();if(reader!=null)reader.close();if(projection!=null)projection.stop();if(display!=null)display.close();if(output!=null)output.recycle();if(source!=null)source.recycle();if(ownsBusy)MainActivity.busy.set(false);if(!MainActivity.status.startsWith("Erro"))MainActivity.status="Espelhamento encerrado.";thread.quitSafely();});}stopForeground(true);super.onDestroy();}
}
