package com.heureca.camera;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.ExifInterface;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Size;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private TextureView view;
    private TextView status;
    private Button shot, flip, wide;
    private CameraManager manager;
    private HandlerThread thread;
    private Handler handler;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Surface previewSurface;
    private CameraCharacteristics chars;
    private Size photoSize, previewSize;
    private Profile profile;
    private volatile boolean active, busy;
    private volatile int generation, shotNumber;
    private String facing="back";
    private int lastIso=100;
    private final CaptureRequestCallback previewCallback=new CaptureRequestCallback();
    private final class CaptureRequestCallback extends CameraCaptureSession.CaptureCallback {
        @Override public void onCaptureCompleted(CameraCaptureSession s,CaptureRequest r,TotalCaptureResult result){
            Integer iso=result.get(CaptureResult.SENSOR_SENSITIVITY); if(iso!=null) lastIso=iso;
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        manager=(CameraManager)getSystemService(CAMERA_SERVICE);
        thread=new HandlerThread("HeurecaCamera");thread.start();handler=new Handler(thread.getLooper());
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.BLACK);
        TextView brand=new TextView(this);brand.setText("HEURECA  /  CAMERA PRO");brand.setTextColor(Color.WHITE);brand.setTextSize(18);brand.setGravity(Gravity.CENTER);root.addView(brand,new LinearLayout.LayoutParams(-1,dp(54)));
        view=new TextureView(this);root.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setGravity(Gravity.CENTER);status.setText("FOTO • resolução original");root.addView(status,new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);root.addView(controls,new LinearLayout.LayoutParams(-1,dp(82)));
        wide=button("0,6× / 1×",controls);shot=button("FOTO",controls);flip=button("GIRAR",controls);shot.setEnabled(false);
        setContentView(root);
        shot.setOnClickListener(v->{if(!busy&&active){busy=true;shotNumber++;shot.setEnabled(false);flip.setEnabled(false);wide.setEnabled(false);status.setText("Capturando…");int g=generation;handler.post(()->capture(g));}});
        flip.setOnClickListener(v->{if(!busy){facing="front".equals(facing)?"back":"front";restart();}});
        wide.setOnClickListener(v->{if(!busy){facing="wide".equals(facing)?"back":"wide";restart();}});
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener(){
            public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){restart();}
            public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){transform();}
            public boolean onSurfaceTextureDestroyed(SurfaceTexture t){generation++;handler.post(()->closeCamera());return true;}
            public void onSurfaceTextureUpdated(SurfaceTexture t){}
        });
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},1);
    }
    private Button button(String title,LinearLayout parent){Button b=new Button(this);b.setText(title);b.setAllCaps(false);parent.addView(b,new LinearLayout.LayoutParams(0,dp(64),1));return b;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override protected void onResume(){super.onResume();active=true;restart();}
    @Override protected void onPause(){active=false;generation++;if(!processing)busy=false;handler.post(()->closeCamera());shot.setEnabled(false);super.onPause();}
    @Override protected void onDestroy(){active=false;generation++;handler.post(()->{closeCamera();thread.quitSafely();});worker.shutdown();super.onDestroy();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==1&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)restart();else status.setText("Permita acesso à câmera.");}
    private void restart(){
        if(!active||busy||!view.isAvailable()||checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)return;
        int g=++generation;String f=facing;SurfaceTexture t=view.getSurfaceTexture();shot.setEnabled(false);flip.setEnabled(false);wide.setEnabled(false);status.setText("Abrindo câmera…");
        handler.post(()->{closeCamera();if(active&&g==generation&&t!=null)open(g,f,t);});
    }
    private String select(String f)throws CameraAccessException{
        String wanted="front".equals(f)?"1":"wide".equals(f)?"21":"0";
        String[] ids=manager.getCameraIdList();if(Arrays.asList(ids).contains(wanted))return wanted;
        if("wide".equals(f))throw new IllegalStateException("Ultrawide não liberada pelo sistema");
        int lens="front".equals(f)?CameraCharacteristics.LENS_FACING_FRONT:CameraCharacteristics.LENS_FACING_BACK;
        for(String id:ids){Integer l=manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING);if(l!=null&&l==lens)return id;}
        throw new IllegalStateException("Câmera indisponível");
    }
    private Size choosePhoto(Size[] sizes,Profile p){
        for(Size s:sizes)if(s.getWidth()==p.width&&s.getHeight()==p.height)return s;
        Size best=null;for(Size s:sizes)if((long)s.getWidth()*s.getHeight()<=14_000_000L&&(best==null||area(s)>area(best)))best=s;
        if(best==null)for(Size s:sizes)if(best==null||area(s)<area(best))best=s;
        if(best==null)throw new IllegalStateException("JPEG indisponível");return best;
    }
    private long area(Size s){return (long)s.getWidth()*s.getHeight();}
    private Size choosePreview(Size[] sizes,Size photo){
        Size best=null;double score=Double.MAX_VALUE;
        for(Size s:sizes){if(s.getWidth()>1920||s.getHeight()>1080)continue;double v=Math.abs((double)s.getWidth()/s.getHeight()-(double)photo.getWidth()/photo.getHeight())*10+Math.abs(area(s)-921600)/921600.0;if(v<score){score=v;best=s;}}
        return best!=null?best:sizes[0];
    }
    @android.annotation.SuppressLint("MissingPermission") private void open(int g,String f,SurfaceTexture t){
        try{
            profile=Profile.load(this,f);String id=select(f);chars=manager.getCameraCharacteristics(id);
            StreamConfigurationMap map=chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);if(map==null)throw new IllegalStateException("Sem configuração de streams");
            photoSize=choosePhoto(map.getOutputSizes(android.graphics.ImageFormat.JPEG),profile);
            previewSize=choosePreview(map.getOutputSizes(SurfaceTexture.class),photoSize);
            final Size ps=previewSize; t.setDefaultBufferSize(ps.getWidth(),ps.getHeight());previewSurface=new Surface(t);
            reader=ImageReader.newInstance(photoSize.getWidth(),photoSize.getHeight(),android.graphics.ImageFormat.JPEG,2);
            final Profile chosen=profile;reader.setOnImageAvailableListener(r->receive(g,r,chosen),handler);
            runOnUiThread(()->{if(g==generation)transform();});
            manager.openCamera(id,new CameraDevice.StateCallback(){
                public void onOpened(CameraDevice c){if(!active||g!=generation){c.close();return;}camera=c;configure(g,c);}
                public void onDisconnected(CameraDevice c){c.close();if(g==generation)fail(g,"Câmera desconectada");}
                public void onError(CameraDevice c,int error){c.close();if(g==generation)fail(g,"Erro de câmera: "+error);}
            },handler);
        }catch(Exception e){fail(g,e.getMessage());}
    }
    private void configure(int g,CameraDevice c){
        try{c.createCaptureSession(Arrays.asList(previewSurface,reader.getSurface()),new CameraCaptureSession.StateCallback(){
            public void onConfigured(CameraCaptureSession s){if(!active||g!=generation){s.close();return;}session=s;try{
                CaptureRequest.Builder b=c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);b.addTarget(previewSurface);auto(b);s.setRepeatingRequest(b.build(),previewCallback,handler);
                final Size p=photoSize;runOnUiThread(()->{if(g==generation){status.setText(p.getWidth()+" × "+p.getHeight()+" • FOTO");shot.setEnabled(!busy);flip.setEnabled(!busy);wide.setEnabled(!busy);}});
            }catch(Exception e){fail(g,e.getMessage());}}
            public void onConfigureFailed(CameraCaptureSession s){s.close();fail(g,"Falha ao configurar câmera");}
        },handler);}catch(Exception e){fail(g,e.getMessage());}
    }
    private void auto(CaptureRequest.Builder b){
        b.set(CaptureRequest.CONTROL_MODE,CaptureRequest.CONTROL_MODE_AUTO);b.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON);b.set(CaptureRequest.CONTROL_AWB_MODE,CaptureRequest.CONTROL_AWB_MODE_AUTO);
        int[] modes=chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);boolean continuous=false;if(modes!=null)for(int m:modes)if(m==CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)continuous=true;
        b.set(CaptureRequest.CONTROL_AF_MODE,continuous?CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE:CaptureRequest.CONTROL_AF_MODE_OFF);
    }
    private void transform(){
        if(previewSize==null||view.getWidth()==0||view.getHeight()==0)return;
        float w=view.getWidth(),h=view.getHeight();float desired=(float)previewSize.getHeight()/previewSize.getWidth();float actual=w/h;
        Matrix m=new Matrix();if(actual>desired)m.setScale(desired/actual,1,w/2,h/2);else m.setScale(1,actual/desired,w/2,h/2);view.setTransform(m);
    }
    private void capture(int g){
        if(g!=generation||session==null||camera==null){finishShot("Câmera indisponível");return;}
        try{
            CaptureRequest.Builder b=camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);b.addTarget(reader.getSurface());auto(b);
            b.set(CaptureRequest.JPEG_QUALITY,(byte)100);Integer orient=chars.get(CameraCharacteristics.SENSOR_ORIENTATION);b.set(CaptureRequest.JPEG_ORIENTATION,orient==null?0:orient);
            int[] nr=chars.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);if(nr!=null)for(int m:nr)if(m==CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)b.set(CaptureRequest.NOISE_REDUCTION_MODE,m);
            int[] edge=chars.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES);if(edge!=null)for(int m:edge)if(m==CaptureRequest.EDGE_MODE_FAST)b.set(CaptureRequest.EDGE_MODE,m);
            final int n=shotNumber; session.capture(b.build(),new CameraCaptureSession.CaptureCallback(){@Override public void onCaptureFailed(CameraCaptureSession s,CaptureRequest r,CaptureFailure f){if(g==generation&&n==shotNumber&&!processing)finishShot("Falha na captura");}},handler);
            handler.postDelayed(()->{if(g==generation&&n==shotNumber&&busy&&!processing)finishShot("Captura sem retorno; tente novamente");},8000);
        }catch(Exception e){finishShot("Falha: "+e.getMessage());}
    }
    private volatile boolean processing;
    private void receive(int g,ImageReader r,Profile p){
        byte[] data;try(Image im=r.acquireNextImage()){if(im==null||g!=generation||!busy||processing)return;ByteBuffer buf=im.getPlanes()[0].getBuffer();data=new byte[buf.remaining()];buf.get(data);}catch(Exception e){finishShot("Falha ao receber foto");return;}
        processing=true;int iso=lastIso;
        try{worker.execute(()->{String msg;try{boolean enhanced=save(data,p,iso);msg=enhanced?"Foto salva • Heureca":"Foto original salva • processamento indisponível";}catch(Exception e){msg="Falha ao salvar: "+e.getMessage();}finally{processing=false;}finishShot(msg);});}catch(RejectedExecutionException e){processing=false;finishShot("Processamento cancelado");}
    }
    private boolean save(byte[] data,Profile p,int iso)throws Exception{
        File tmp=File.createTempFile("heureca-",".jpg",getCacheDir());boolean enhanced=false;
        try{
            try{
                try(OutputStream out=new FileOutputStream(tmp)){enhanced=PhotoEngine.render(data,p,iso,out);}
                if(enhanced){ExifInterface src=new ExifInterface(new ByteArrayInputStream(data));ExifInterface dst=new ExifInterface(tmp.getAbsolutePath());for(String tag:new String[]{ExifInterface.TAG_ORIENTATION,ExifInterface.TAG_DATETIME,ExifInterface.TAG_DATETIME_ORIGINAL,ExifInterface.TAG_EXPOSURE_TIME,ExifInterface.TAG_F_NUMBER,ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,ExifInterface.TAG_FOCAL_LENGTH}){String v=src.getAttribute(tag);if(v!=null)dst.setAttribute(tag,v);}dst.saveAttributes();}
            }catch(Exception|OutOfMemoryError e){enhanced=false;}
            ContentValues cv=new ContentValues();cv.put(MediaStore.Images.Media.DISPLAY_NAME,"HC_"+System.currentTimeMillis()+".jpg");cv.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");cv.put(MediaStore.Images.Media.RELATIVE_PATH,"DCIM/Heureca");cv.put(MediaStore.Images.Media.IS_PENDING,1);
            Uri u=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,cv);if(u==null)throw new IOException("MediaStore indisponível");
            try{
                try(OutputStream out=getContentResolver().openOutputStream(u)){if(out==null)throw new IOException("Sem saída");if(enhanced){try(InputStream in=new FileInputStream(tmp)){byte[] b=new byte[65536];for(int n;(n=in.read(b))!=-1;)out.write(b,0,n);}}else out.write(data);}
                cv.clear();cv.put(MediaStore.Images.Media.IS_PENDING,0);getContentResolver().update(u,cv,null,null);
            }catch(Exception e){getContentResolver().delete(u,null,null);throw e;}
            return enhanced;
        }finally{tmp.delete();}
    }
    private void finishShot(String msg){busy=false;runOnUiThread(()->{if(!active||isDestroyed())return;status.setText(msg);if(session!=null){shot.setEnabled(true);flip.setEnabled(true);wide.setEnabled(true);}else restart();});}
    private void fail(int g,String msg){if(g!=generation)return;closeCamera();busy=false;runOnUiThread(()->{if(g!=generation)return;status.setText(msg==null?"Câmera indisponível":msg);shot.setEnabled(false);flip.setEnabled(true);wide.setEnabled(true);});}
    private void closeCamera(){if(session!=null){session.close();session=null;}if(camera!=null){camera.close();camera=null;}if(reader!=null){reader.close();reader=null;}if(previewSurface!=null){previewSurface.release();previewSurface=null;}}
}
