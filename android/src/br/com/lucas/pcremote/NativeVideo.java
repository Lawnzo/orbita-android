package br.com.lucas.pcremote;

import android.content.Context;
import android.app.Activity;
import android.view.Display;
import android.view.Window;
import android.view.WindowManager;
import android.view.SurfaceHolder;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;
import org.java_websocket.protocols.Protocol;
import java.net.URI;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** H.264 goes directly to Android's decoder and GPU surface, never through a JS canvas. */
final class NativeVideo extends FrameLayout implements SurfaceHolder.Callback {
    static { System.setProperty("slf4j.provider", "org.slf4j.nop.NOPServiceProvider"); }
    interface Events { void event(JSONObject value); }
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final FrameLayout viewport;
    private final SurfaceView texture;
    private final Events events;
    private volatile Surface outputSurface;
    private volatile int requestedFps=0;
    private volatile Session current;
    private Session lastSession;
    private int previousDisplayMode;
    private boolean previousMinimalProcessing,displayPreferenceActive;

    NativeVideo(Context context,Events events){
        super(context);this.events=events;setClipChildren(true);
        viewport=new FrameLayout(context);viewport.setClipChildren(true);addView(viewport,new LayoutParams(1,1));
        texture=new SurfaceView(context);texture.getHolder().addCallback(this);
        viewport.addView(texture,new LayoutParams(1,1));
    }
    void position(String json){
        try{
            JSONArray a=new JSONArray(json);if(a.length()!=8)return;int[] n=new int[8];
            for(int i=0;i<8;i++){double v=a.getDouble(i);if(Double.isNaN(v)||Double.isInfinite(v)||Math.abs(v)>30000)return;n[i]=(int)Math.round(v);}
            if(n[2]<1||n[3]<1||n[6]<1||n[7]<1)return;
            ui.post(()->{LayoutParams stage=new LayoutParams(n[2],n[3]);stage.leftMargin=n[0];stage.topMargin=n[1];viewport.setLayoutParams(stage);
                LayoutParams image=new LayoutParams(n[6],n[7]);image.leftMargin=n[4]-n[0];image.topMargin=n[5]-n[1];texture.setLayoutParams(image);});
        }catch(Exception ignored){}
    }
    void start(JSONObject ticket){
        Session previous=current!=null?current:lastSession;pause();
        try{
            String endpoint=ticket.getString("endpoint"),value=ticket.getString("ticket");
            if(!value.matches("[A-Za-z0-9_-]{16,128}"))throw new IllegalArgumentException();
            Session next=new Session(new URI(endpoint+"/video?ticket="+value+"&flow=1"),previous);
            current=next;next.worker.start();next.socket.connect();
        }catch(Exception ignored){emitError("Não foi possível abrir o vídeo nativo. Use WebView em Exibição.");}
    }
    void pause(){Session s=current;current=null;if(s!=null){lastSession=s;s.stop();}requestFrameRate(0);}
    private void requestFrameRate(int fps){
        requestedFps=fps;
        ui.post(()->{
            Surface surface=outputSurface;
            if(Build.VERSION.SDK_INT>=30&&surface!=null&&surface.isValid())try{
                surface.setFrameRate(requestedFps,Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
            }catch(IllegalArgumentException|IllegalStateException ignored){}
            preferResponsiveDisplay(requestedFps);
        });
    }
    private void preferResponsiveDisplay(int fps){
        if(!(getContext() instanceof Activity))return;
        Activity activity=(Activity)getContext();Window window=activity.getWindow();
        WindowManager.LayoutParams attributes=window.getAttributes();
        if(fps<=0){
            if(displayPreferenceActive){
                attributes.preferredDisplayModeId=previousDisplayMode;window.setAttributes(attributes);
                if(Build.VERSION.SDK_INT>=30)window.setPreferMinimalPostProcessing(previousMinimalProcessing);
                displayPreferenceActive=false;
            }
            return;
        }
        if(!displayPreferenceActive){
            previousDisplayMode=attributes.preferredDisplayModeId;
            if(Build.VERSION.SDK_INT>=30)previousMinimalProcessing=attributes.preferMinimalPostProcessing;
            displayPreferenceActive=true;
        }
        Display display=activity.getWindowManager().getDefaultDisplay();
        Display.Mode currentMode=display.getMode(),best=currentMode;
        // Prefer a higher panel rate only at the very same physical resolution and integer cadence.
        for(Display.Mode candidate:display.getSupportedModes()){
            if(candidate.getPhysicalWidth()!=currentMode.getPhysicalWidth()||candidate.getPhysicalHeight()!=currentMode.getPhysicalHeight())continue;
            float multiple=candidate.getRefreshRate()/fps;
            if(Math.abs(multiple-Math.round(multiple))<.04f&&candidate.getRefreshRate()>best.getRefreshRate())best=candidate;
        }
        if(best.getModeId()!=currentMode.getModeId()&&attributes.preferredDisplayModeId!=best.getModeId()){
            attributes.preferredDisplayModeId=best.getModeId();window.setAttributes(attributes);
        }
        if(Build.VERSION.SDK_INT>=30&&display.isMinimalPostProcessingSupported())window.setPreferMinimalPostProcessing(true);
    }
    void input(byte[] bytes){
        Session s=current;if(s==null||!s.socket.isOpen())return;
        boolean key=bytes.length==8&&bytes[0]==4&&(bytes[1]==0||bytes[1]==1)&&bytes[2]==0&&bytes[3]==0;
        boolean mouse=bytes.length==6&&bytes[0]==5&&(bytes[1]&255)<128;
        if(key||mouse)try{s.socket.send(bytes);}catch(Exception ignored){}
    }
    private void emitError(String text){try{JSONObject e=new JSONObject().put("type","error").put("message",text);ui.post(()->events.event(e));}catch(Exception ignored){}}
    @Override public void surfaceCreated(SurfaceHolder holder){outputSurface=holder.getSurface();requestFrameRate(requestedFps);}
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){outputSurface=holder.getSurface();}
    @Override public void surfaceDestroyed(SurfaceHolder holder){pause();outputSurface=null;}

    private static final class Packet {
        final byte[] bytes;final long timestamp,received;final boolean key;boolean reset;
        Packet(byte[] bytes,long timestamp,boolean key,boolean reset){this.bytes=bytes;this.timestamp=timestamp;this.key=key;this.reset=reset;received=SystemClock.elapsedRealtimeNanos();}
    }
    static byte[][] parameters(byte[] data,boolean hevc){
        byte[] vps=null,sps=null,pps=null;
        for(int i=0;i<data.length-4;i++){
            int start=-1;if(data[i]==0&&data[i+1]==0&&data[i+2]==1)start=i+3;
            else if(i+4<data.length&&data[i]==0&&data[i+1]==0&&data[i+2]==0&&data[i+3]==1)start=i+4;
            if(start<0)continue;int end=start+1;
            while(end<data.length-3&&!(data[end]==0&&data[end+1]==0&&(data[end+2]==1||(data[end+2]==0&&data[end+3]==1))))end++;
            if(end>=data.length-3)end=data.length;
            int type=hevc?(data[start]>>1)&63:data[start]&31;
            if(hevc?(type>=32&&type<=34):(type==7||type==8)){
                byte[] nal=new byte[end-start+4];nal[3]=1;System.arraycopy(data,start,nal,4,end-start);
                if(hevc&&type==32)vps=nal;else if(type==(hevc?33:7))sps=nal;else pps=nal;
            }
            i=end-1;
        }
        if(sps==null||pps==null||hevc&&vps==null)return null;
        if(hevc)return new byte[][]{ByteBuffer.allocate(vps.length+sps.length+pps.length).put(vps).put(sps).put(pps).array()};
        return new byte[][]{sps,pps};
    }
    private static boolean hardware(MediaCodecInfo info){
        if(Build.VERSION.SDK_INT>=29)return info.isHardwareAccelerated();
        String n=info.getName().toLowerCase(java.util.Locale.ROOT);
        return !n.startsWith("omx.google.")&&!n.startsWith("c2.android.")&&!n.contains(".sw.");
    }
    private static boolean lowLatency(MediaCodecInfo info,String mime){
        return Build.VERSION.SDK_INT>=30 && info.getCapabilitiesForType(mime)
            .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency);
    }
    private static MediaCodecInfo choose(String mime,int width,int height,int fps){
        MediaCodecInfo supportedHardware=null,hardwareFallback=null,softwareFallback=null;
        for(MediaCodecInfo info:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            if(info.isEncoder())continue;
            try{
                MediaCodecInfo.VideoCapabilities caps=info.getCapabilitiesForType(mime).getVideoCapabilities();
                if(!caps.isSizeSupported(width,height))continue;
                if(hardware(info)){
                    if(caps.areSizeAndRateSupported(width,height,fps)){
                        if(lowLatency(info,mime))return info;
                        if(supportedHardware==null)supportedHardware=info;
                    }
                    if(hardwareFallback==null)hardwareFallback=info;
                }else if(softwareFallback==null)softwareFallback=info;
            }catch(IllegalArgumentException ignored){}
        }
        if(supportedHardware!=null)return supportedHardware;
        if(hardwareFallback!=null)return hardwareFallback;
        if(softwareFallback!=null)return softwareFallback;
        throw new IllegalStateException("No compatible video decoder");
    }
    static boolean supportsHevc(int width,int height,int fps){
        for(MediaCodecInfo info:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()){
            if(info.isEncoder()||!hardware(info))continue;
            try{if(info.getCapabilitiesForType("video/hevc").getVideoCapabilities().areSizeAndRateSupported(width,height,fps))return true;}
            catch(IllegalArgumentException ignored){}
        }
        return false;
    }
    private static float operatingRate(MediaCodecInfo info,String mime,int width,int height,int fps){
        if(!hardware(info))return fps;
        try{
            MediaCodecInfo.VideoCapabilities caps=info.getCapabilitiesForType(mime).getVideoCapabilities();
            // Request performance headroom only within the decoder's advertised limits.
            return (float)Math.max(fps,Math.min(fps*2.0,caps.getSupportedFrameRatesFor(width,height).getUpper()));
        }catch(IllegalArgumentException ignored){return fps;}
    }

    private final class Session {
        final ArrayBlockingQueue<Packet> queue=new ArrayBlockingQueue<>(4);
        final WebSocketClient socket;final Thread worker;final Session previous;
        volatile boolean stopped=false;volatile JSONObject metadata;volatile long outputs=0;
        private boolean waitingKey=true,ready=false,resetAtKey=false;
        private long lastStamp=-1;
        private volatile double ackMs=-1;
        private volatile long lastPacketAt=SystemClock.elapsedRealtime();
        private volatile long incoming=0,bytes=0,presentations=0;
        private long lastStat=SystemClock.elapsedRealtime();
        private long lastIncoming=0,lastOutputs=0,lastPresentations=0,lastBytes=0;
        private double decodeMs=0;private volatile double surfaceMs=-1;
        private final ConcurrentHashMap<Long,Long> scheduledFrames=new ConcurrentHashMap<>();
        private String decoderName="";private boolean accelerated=false,lowLatencyEnabled=false;private float decoderRate=0;
        Session(URI uri,Session previous){
            this.previous=previous;
            Map<String,String> headers=new HashMap<>();headers.put("Origin","https://appassets.androidplatform.net");
            socket=new WebSocketClient(uri,new Draft_6455(Collections.emptyList(),Collections.singletonList(new Protocol("binary")),2*1024*1024),headers,5000){
                @Override public void onOpen(ServerHandshake h){}
                @Override public void onMessage(String text){
                    if(stopped||text.length()>8192)return;
                    try{JSONObject m=new JSONObject(text);if("video".equals(m.optString("type"))){int w=m.getInt("width"),h=m.getInt("height"),fps=m.getInt("fps");if(w<16||h<16||w>4096||h>4096||fps<1||fps>120)throw new IllegalArgumentException();metadata=m;if(current==Session.this)requestFrameRate(fps);emit(m);}else if("network".equals(m.optString("type")))ackMs=m.optDouble("ackMs",-1);else if("error".equals(m.optString("type")))connectionLost();}catch(Exception ignored){fail("Metadados de vídeo inválidos.");}
                }
                @Override public void onMessage(ByteBuffer data){
                    if(stopped||data.remaining()<10||data.remaining()>2*1024*1024)return;
                    boolean key=data.get()!=0;long stamp=data.getLong();if(stamp<0)return;lastPacketAt=SystemClock.elapsedRealtime();byte[] payload=new byte[data.remaining()];data.get(payload);
                    JSONObject format=metadata;
                    if(format!=null&&format.optBoolean("flowControl")){
                        try{socket.send(ByteBuffer.allocate(9).put((byte)0xA1).putLong(stamp).array());}catch(Exception ignored){}
                    }
                    synchronized(queue){
                        incoming++;bytes+=payload.length;
                        if(format!=null&&lastStamp>=0&&stamp-lastStamp>1500000L/format.optInt("fps",60)){
                            queue.clear();waitingKey=true;resetAtKey=true;
                        }
                        lastStamp=stamp;
                        if(waitingKey&&!key)return;
                        if(queue.remainingCapacity()==0){queue.clear();waitingKey=true;resetAtKey=true;if(!key)return;}
                        boolean reset=key&&resetAtKey;
                        if(key){waitingKey=false;resetAtKey=false;}
                        queue.offer(new Packet(payload,stamp,key,reset));
                    }
                }
                @Override public void onClose(int code,String reason,boolean remote){connectionLost();}
                @Override public void onError(Exception error){connectionLost();}
            };
            socket.setTcpNoDelay(true);socket.setConnectionLostTimeout(20);
            worker=new Thread(this::decode,"Orbita-Decoder");
        }
        void emit(JSONObject event){ui.post(()->{if(current==this)events.event(event);});}
        synchronized void connectionLost(){
            if(stopped)return;
            stop();
            try{emit(new JSONObject().put("type","closed"));}catch(Exception ignored){}
        }
        void fail(String detail){try{emit(new JSONObject().put("type","error").put("message",detail));}catch(Exception ignored){}stop();}
        void stop(){stopped=true;queue.clear();worker.interrupt();try{socket.close();}catch(Exception ignored){}}
        void presented(long pts,long renderedAt){
            Long requested=scheduledFrames.remove(pts);
            if(requested!=null){
                double duration=(renderedAt-requested)/1e6;
                if(duration>=0&&duration<1000)surfaceMs=surfaceMs<0?duration:surfaceMs*.85+duration*.15;
            }
            presentations++;
            if(!ready){ready=true;try{emit(new JSONObject().put("type","ready").put("decoder",decoderName).put("hardware",accelerated));}catch(Exception ignored){}}
        }
        void stats(){
            long now=SystemClock.elapsedRealtime(),elapsed=now-lastStat;if(elapsed<2000)return;
            try{JSONObject e=new JSONObject().put("type","stats").put("receivedFps",Math.round((incoming-lastIncoming)*1000.0/elapsed))
                .put("decodedFps",Math.round((outputs-lastOutputs)*1000.0/elapsed)).put("presentedFps",Math.round((presentations-lastPresentations)*1000.0/elapsed))
                .put("decodeMs",Math.round(decodeMs*10)/10.0).put("mbps",Math.round((bytes-lastBytes)*8000.0/elapsed/1e6*10)/10.0)
                .put("decoder",decoderName).put("videoCodec",metadata.optString("videoCodec","avc")).put("hardware",accelerated).put("lowLatency",lowLatencyEnabled).put("operatingRate",decoderRate).put("queue",queue.size()).put("ackMs",ackMs).put("surfaceMs",surfaceMs<0?-1:Math.round(surfaceMs*10)/10.0).put("displayHz",getDisplay()==null?0:Math.round(getDisplay().getRefreshRate()));emit(e);}catch(Exception ignored){}
            lastStat=now;lastIncoming=incoming;lastOutputs=outputs;lastPresentations=presentations;lastBytes=bytes;
        }
        void decode(){
            MediaCodec codec=null;LinkedHashMap<Long,Long> arrivals=new LinkedHashMap<>();
            try{
                try{Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);}catch(SecurityException ignored){}
                if(previous!=null&&previous.worker.isAlive()){previous.worker.join(1500);if(previous.worker.isAlive())throw new IllegalStateException();}
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();Packet pending=null;
                while(!stopped){
                    long timeout=incoming==0?12000:8000;
                    if(SystemClock.elapsedRealtime()-lastPacketAt>timeout){connectionLost();return;}
                    if(metadata==null||outputSurface==null){Thread.sleep(5);continue;}
                    if(pending==null)pending=codec==null?queue.poll(2,TimeUnit.MILLISECONDS):queue.poll();
                    if(codec==null&&pending!=null){
                        if(!pending.key){pending=null;continue;}
                        boolean hevc="hevc".equals(metadata.optString("videoCodec"));String mime=hevc?"video/hevc":"video/avc";
                        byte[][] csd=parameters(pending.bytes,hevc);if(csd==null){pending=null;continue;}
                        int w=metadata.getInt("width"),h=metadata.getInt("height"),fps=metadata.getInt("fps");MediaCodecInfo selected=choose(mime,w,h,fps);decoderName=selected.getName();accelerated=hardware(selected);
                        MediaFormat format=MediaFormat.createVideoFormat(mime,w,h);format.setInteger(MediaFormat.KEY_FRAME_RATE,fps);format.setInteger(MediaFormat.KEY_PRIORITY,0);format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,2*1024*1024);
                        format.setByteBuffer("csd-0",ByteBuffer.wrap(csd[0]));if(csd.length>1)format.setByteBuffer("csd-1",ByteBuffer.wrap(csd[1]));
                        lowLatencyEnabled=lowLatency(selected,mime);decoderRate=operatingRate(selected,mime,w,h,fps);
                        format.setFloat(MediaFormat.KEY_OPERATING_RATE,decoderRate);
                        if(lowLatencyEnabled)format.setInteger(MediaFormat.KEY_LOW_LATENCY,1);
                        codec=MediaCodec.createByCodecName(decoderName);
                        try{codec.configure(format,outputSurface,null,0);}
                        catch(IllegalArgumentException|MediaCodec.CodecException rejected){
                            codec.release();codec=null;
                            if(decoderRate==fps)throw rejected;
                            decoderRate=fps;format.setFloat(MediaFormat.KEY_OPERATING_RATE,fps);
                            codec=MediaCodec.createByCodecName(decoderName);codec.configure(format,outputSurface,null,0);
                        }
                        codec.setOnFrameRenderedListener((c,pts,time)->{if(!stopped)presented(pts,time);},ui);codec.start();
                        if(lowLatencyEnabled){try{Bundle parameters=new Bundle();parameters.putInt(MediaCodec.PARAMETER_KEY_LOW_LATENCY,1);codec.setParameters(parameters);}catch(IllegalArgumentException|IllegalStateException ignored){}}
                        pending.reset=false;
                    }
                    if(codec==null)continue;
                    if(pending!=null&&pending.reset){codec.flush();arrivals.clear();scheduledFrames.clear();pending.reset=false;}
                    if(pending!=null){int index=codec.dequeueInputBuffer(0);if(index>=0){ByteBuffer input=codec.getInputBuffer(index);if(input==null||input.capacity()<pending.bytes.length)throw new IllegalStateException();input.clear();input.put(pending.bytes);arrivals.put(pending.timestamp,pending.received);while(arrivals.size()>128)arrivals.remove(arrivals.keySet().iterator().next());codec.queueInputBuffer(index,0,pending.bytes.length,pending.timestamp,pending.key?MediaCodec.BUFFER_FLAG_KEY_FRAME:0);pending=null;}}
                    int latest=-1;long latestPts=0;
                    for(int index=codec.dequeueOutputBuffer(info,1000);index>=0;index=codec.dequeueOutputBuffer(info,0)){
                        Long received=arrivals.remove(info.presentationTimeUs);if(received!=null){double duration=(SystemClock.elapsedRealtimeNanos()-received)/1e6;decodeMs=decodeMs==0?duration:decodeMs*.85+duration*.15;}
                        outputs++;
                        // If decoding caught up in a burst, display the newest decoded image.
                        if(latest>=0)codec.releaseOutputBuffer(latest,false);
                        latest=index;latestPts=info.presentationTimeUs;
                    }
                    if(latest>=0){
                        long renderNow=System.nanoTime();
                        if(scheduledFrames.size()>=128)scheduledFrames.clear();
                        scheduledFrames.put(latestPts,renderNow);
                        codec.releaseOutputBuffer(latest,renderNow);
                    }
                    stats();
                }
            }catch(InterruptedException ignored){}
            catch(Exception ignored){if(!stopped)fail("Não foi possível decodificar o vídeo nativo. Escolha WebView em Exibição.");}
            finally{if(codec!=null){try{codec.stop();}catch(Exception ignored){}try{codec.release();}catch(Exception ignored){}}try{socket.close();}catch(Exception ignored){}}
        }
    }
}
