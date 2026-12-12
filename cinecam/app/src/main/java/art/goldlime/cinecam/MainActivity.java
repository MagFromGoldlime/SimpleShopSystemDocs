package art.goldlime.cinecam;
import android.Manifest;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.os.Environment;
import java.io.FileInputStream;
import java.io.OutputStream;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaRecorder;
import android.os.*;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

public class MainActivity extends Activity {
 TextureView view;TextView info;CameraDevice camera;CameraCaptureSession session;MediaRecorder recorder;HandlerThread worker;Handler handler;int mode=0;boolean recording=false,busy=false;String cameraId="0";File file;
 void msg(String s){runOnUiThread(()->info.setText(s));}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout l=new LinearLayout(this);l.setOrientation(1);
  view=new TextureView(this);l.addView(view,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout bar=new LinearLayout(this);
  Button a=new Button(this),c=new Button(this),flip=new Button(this),rec=new Button(this);
  a.setText("720p120");c.setText("1080p60 TEST");flip.setText("FLIP");rec.setText("REC/STOP");
  for(Button x:new Button[]{a,c,flip,rec})bar.addView(x);
  l.addView(bar);info=new TextView(this);l.addView(info);setContentView(l);
  a.setOnClickListener(v->{if(!busy&&!recording){mode=0;msg("720p120 selected");}});
  c.setOnClickListener(v->{if(!busy&&!recording){mode=1;msg("1080p60 experimental");}});
  flip.setOnClickListener(v->{if(!busy&&!recording){cameraId=cameraId.equals("0")?"1":"0";msg("Camera "+cameraId);}});
  rec.setOnClickListener(v->{if(recording)stop();else if(!busy)start();});
  worker=new HandlerThread("camera");worker.start();handler=new Handler(worker.getLooper());
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},1);
  msg("Choose mode and record");
 }
 void start(){
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},1);return;}
  if(!view.isAvailable()){msg("Preview not ready");return;}
  busy=true;
  try{
   CameraManager mgr=(CameraManager)getSystemService(CAMERA_SERVICE);
   CameraCharacteristics cc=mgr.getCameraCharacteristics(cameraId);
   StreamConfigurationMap map=cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
   Size size=mode==0?new Size(1280,720):new Size(1920,1080);
   Range<Integer> fps=mode==0?new Range<>(120,120):new Range<>(60,60);
   if(mode==0&&(map==null||!Arrays.asList(map.getHighSpeedVideoSizes()).contains(size)||!Arrays.asList(map.getHighSpeedVideoFpsRangesFor(size)).contains(fps)))throw new IllegalStateException("720p120 unavailable");
   file=new File(getExternalFilesDir(null),"goldlime_"+System.currentTimeMillis()+".mp4");
   recorder=new MediaRecorder();
   recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE);
   recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
   recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
   recorder.setVideoSize(size.getWidth(),size.getHeight());
   recorder.setVideoFrameRate(mode==0?120:60);
   recorder.setVideoEncodingBitRate(20000000);
   recorder.setOutputFile(file.getAbsolutePath());
   recorder.prepare();
   SurfaceTexture texture=view.getSurfaceTexture();
   texture.setDefaultBufferSize(size.getWidth(),size.getHeight());
   Surface preview=new Surface(texture),video=recorder.getSurface();
   mgr.openCamera(cameraId,new CameraDevice.StateCallback(){
    public void onOpened(CameraDevice d){
     camera=d;
     try{
      CameraCaptureSession.StateCallback callback=new CameraCaptureSession.StateCallback(){
       public void onConfigured(CameraCaptureSession s){
        session=s;
        try{
         CaptureRequest.Builder req=d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
         req.addTarget(preview);req.addTarget(video);
         req.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,fps);
         req.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF);
         if(mode==0){
          CameraConstrainedHighSpeedCaptureSession hs=(CameraConstrainedHighSpeedCaptureSession)s;
          hs.setRepeatingBurst(hs.createHighSpeedRequestList(req.build()),null,handler);
         } else s.setRepeatingRequest(req.build(),null,handler);
         recorder.start();recording=true;busy=false;msg("Recording: "+file.getName());
        }catch(Exception e){fail(e);}
       }
       public void onConfigureFailed(CameraCaptureSession s){fail(new Exception("Session rejected"));}
      };
      if(mode==0)d.createConstrainedHighSpeedCaptureSession(Arrays.asList(preview,video),callback,handler);
      else d.createCaptureSession(Arrays.asList(preview,video),callback,handler);
     }catch(Exception e){fail(e);}
    }
    public void onDisconnected(CameraDevice d){fail(new Exception("Disconnected"));}
    public void onError(CameraDevice d,int error){fail(new Exception("Camera error "+error));}
   },handler);
  }catch(Exception e){fail(e);}
 }
 void fail(Exception e){msg("FAILED: "+e.getMessage());close();busy=false;recording=false;}
 void stop(){
  recording=false;boolean ok=true;
  try{if(session!=null)session.stopRepeating();}catch(Exception ignored){}
  try{recorder.stop();}catch(Exception e){ok=false;if(file!=null)file.delete();}
  close();
  if(!ok){msg("Recording failed");return;}
  try{
    String dest=exportToMovies(file);
    msg("Saved in Gallery: "+dest+"\nCheck Movies > CineCam Goldlime.");
  }catch(Exception e){
    msg("Gallery export failed: "+e.getMessage()+"\nOriginal recording preserved: "+file.getAbsolutePath());
  }
 }
 String exportToMovies(File source) throws Exception {
  if(Build.VERSION.SDK_INT<29)throw new IllegalStateException("Android 10+ required for Gallery export");
  ContentValues values=new ContentValues();
  values.put(MediaStore.Video.Media.DISPLAY_NAME,source.getName());
  values.put(MediaStore.Video.Media.MIME_TYPE,"video/mp4");
  values.put(MediaStore.Video.Media.RELATIVE_PATH,Environment.DIRECTORY_MOVIES+"/CineCam Goldlime");
  values.put(MediaStore.Video.Media.IS_PENDING,1);
  Uri target=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values);
  if(target==null)throw new IllegalStateException("MediaStore refused insert");
  try {
    try(FileInputStream input=new FileInputStream(source);
        OutputStream out=getContentResolver().openOutputStream(target)){
      if(out==null)throw new IllegalStateException("Unable to open destination");
      byte[] buffer=new byte[65536];int n;
      while((n=input.read(buffer))!=-1)out.write(buffer,0,n);
      out.flush();
    }
    ContentValues ready=new ContentValues();
    ready.put(MediaStore.Video.Media.IS_PENDING,0);
    getContentResolver().update(target,ready,null,null);
    source.delete();
  }catch(Exception ex){getContentResolver().delete(target,null,null);throw ex;}
  return "Movies/CineCam Goldlime/"+source.getName();
 }
 void close(){
  try{if(session!=null)session.close();}catch(Exception ignored){}session=null;
  try{if(camera!=null)camera.close();}catch(Exception ignored){}camera=null;
  try{if(recorder!=null)recorder.release();}catch(Exception ignored){}recorder=null;
 }
 @Override public void onDestroy(){if(recording)stop();else close();if(worker!=null)worker.quitSafely();super.onDestroy();}
}
