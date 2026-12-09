package org.episode

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import java.io.BufferedOutputStream
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

class WorkService: Service() {
    private val executor=Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    @Volatile private var capturing=false
    @Volatile private var dead=false
    private var recordThread: Thread?=null
    private var processing=false
    private lateinit var wake: PowerManager.WakeLock
    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate();Store.init(this)
        val nm=getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("work","Recording and processing",NotificationManager.IMPORTANCE_LOW))
        wake=(getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Episode:audio")
        wake.setReferenceCounted(false);wake.acquire(6*60*60*1000L)
    }
    private fun foreground(mic: Boolean) {
        val pi=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop=PendingIntent.getService(this,1,Intent(this,WorkService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE)
        val n=Notification.Builder(this,"work").setSmallIcon(org.episode.R.drawable.ic_app).setContentTitle("Episode")
            .setContentText(if(mic) "Recording microphone · tap Stop to keep episode" else "Processing recordings")
            .setContentIntent(pi).setOngoing(true)
        if(mic)n.addAction(Notification.Action.Builder(null,"Stop",stop).build())
        val workType=if(Build.VERSION.SDK_INT>=35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        val type=if(mic) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or (if(processing) workType else 0) else workType
        startForeground(1,n.build(),type)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            when(intent?.action) {
                "RECORD" -> { foreground(true);startCapture() }
                "STOP" -> {capturing=false;if(recordThread==null) kick()}
                else -> {foreground(recordThread!=null);kick()}
            }
        } catch(e:Exception){synchronized(Store){Store.message="Audio error: ${e.message}"};capturing=false;idle()}
        return START_NOT_STICKY
    }
    @Suppress("MissingPermission")
    private fun startCapture() {
        if(recordThread!=null)return
        val min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)
        require(min>0){"48 kHz microphone input unavailable"}
        val recorder=AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(max(min*2,19200)).build()
        check(recorder.state==AudioRecord.STATE_INITIALIZED){"Microphone unavailable"}
        val clip=Clip(newId());Store.pcm(clip.id).createNewFile()
        synchronized(Store) {Store.clips.add(clip);Store.recording=clip;Store.save()}
        capturing=true
        recordThread=Thread({
            val bins=ArrayList<Int>();var count=0;var peak=0
            try {
                recorder.startRecording()
                check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING){"Cannot start microphone"}
                BufferedOutputStream(Store.pcm(clip.id).outputStream()).use{out->
                    val samples=ShortArray(960);val bytes=ByteArray(1920)
                    while(capturing && !dead) {
                        val n=recorder.read(samples,0,samples.size,AudioRecord.READ_BLOCKING)
                        check(n>=0){"Microphone read failed ($n)"}
                        var local=0
                        for(i in 0 until n) {
                            val v=samples[i].toInt();local=max(local,abs(v));peak=max(peak,abs(v))
                            bytes[2*i]=(v and 255).toByte();bytes[2*i+1]=(v shr 8).toByte()
                            count++;if(count==4800){bins.add(peak);count=0;peak=0}
                        }
                        out.write(bytes,0,n*2)
                        synchronized(Store){clip.samples+=n;Store.level=local;clip.peaks=bins.takeLast(100).toIntArray()}
                    }
                }
            }catch(e:Exception){synchronized(Store){Store.message="Recording stopped: ${e.message}"}}
            finally {
                try{recorder.stop()}catch(_:Exception){};recorder.release()
                try {
                    val file=Store.pcm(clip.id);clip.samples=file.length()/2
                    clip.peaks=if(clip.samples>0) Audio.peaks(file) else intArrayOf()
                    synchronized(Store){
                        if(clip.samples==0L){Store.clips.remove(clip);file.delete()}
                        Store.recording=null;Store.level=0;Store.save()
                    }
                }catch(e:Exception){synchronized(Store){Store.recording=null;Store.message="Save failed: ${e.message}"}}
                handler.post{recordThread=null;capturing=false;kick()}
            }
        },"Microphone").also{it.start()}
    }
    private fun kick() {
        if(processing)return
        val job=synchronized(Store){Store.jobs.firstOrNull{it.state=="queued"}}
        if(job==null){idle();return}
        processing=true
        foreground(recordThread!=null)
        synchronized(Store){job.state="working";job.progress=0;Store.save()}
        executor.execute {
            try {
                val result=Audio.render(job,{dead}){p->synchronized(Store){job.progress=p}}
                synchronized(Store){job.samples=result.first;job.peaks=result.second;job.state="done";job.progress=100;Store.save()}
                job.clips.forEach{Store.pcm(it.id).delete()}
            }catch(e:Exception){synchronized(Store){job.state="error";job.error=e.message?:"Processing failed";Store.message=job.error;Store.save()}}
            finally{handler.post{processing=false;if(!dead)kick()}}
        }
    }
    private fun idle() {
        if(recordThread==null && !processing) {stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
        else if(recordThread==null)foreground(false)
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        synchronized(Store){Store.message="Background time limit reached. Open Episode to retry."}
        dead=true;capturing=false;stopSelf()
    }
    override fun onDestroy() {
        dead=true;capturing=false;executor.shutdown()
        if(wake.isHeld)wake.release()
        super.onDestroy()
    }
}
