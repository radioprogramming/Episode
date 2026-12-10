package org.episode

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import android.media.MediaPlayer
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity: Activity() {
    private var screen="episodes"
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var empty: TextView
    private lateinit var make: Button
    private lateinit var record: Button
    private val handler=Handler(Looper.getMainLooper())
    private var version=-1L
    private val rows=mutableMapOf<String,View>()
    private var dragging: String?=null
    private var dragY=0f
    private var touchHeld=false
    private var player: MediaPlayer?=null
    private var playing: String?=null
    private var preparing: String?=null
    private var playToken=0
    private val playbackWorker=Executors.newSingleThreadExecutor()
    private var tempWave: File?=null
    private var resumed=false
    private val tick=object: Runnable {override fun run(){if(resumed){refresh();handler.postDelayed(this,120)}}}
    private val autoScroll=object: Runnable {
        override fun run() {
            if(dragging==null)return
            val edge=dp(64);val delta=when {dragY<edge -> -dp(12);dragY>scroll.height-edge -> dp(12);else->0}
            if(delta!=0){scroll.scrollBy(0,delta);moveDragged()}
            handler.postDelayed(this,20)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try{Store.init(this)}catch(e:Exception){AlertDialog.Builder(this).setTitle("Cannot open library").setMessage("Stored state could not be read. No files were overwritten. ${e.message}").setPositiveButton("Close"){_,_->finish()}.setCancelable(false).show();return}
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        screen=savedInstanceState?.getString("screen")?:"episodes"
        if(screen=="settings")screen="episodes"
        show(screen)
        if(synchronized(Store){Store.jobs.any{it.state=="queued"}})service("WORK")
    }
    override fun onSaveInstanceState(outState: Bundle) {outState.putString("screen",screen);super.onSaveInstanceState(outState)}
    override fun onResume(){super.onResume();resumed=true;if(::list.isInitialized){handler.removeCallbacks(tick);handler.post(tick)}}
    override fun onPause(){resumed=false;handler.removeCallbacks(tick);stopHold();stopPlayer();super.onPause()}
    override fun onDestroy(){handler.removeCallbacksAndMessages(null);stopPlayer();playbackWorker.shutdown();super.onDestroy()}
    override fun onBackPressed(){if(screen!="episodes")show("episodes")else super.onBackPressed()}
    private fun dp(n: Int)=(n*resources.displayMetrics.density).roundToInt()
    private fun service(action: String){
        try{startForegroundService(Intent(this,WorkService::class.java).setAction(action))}catch(e:Exception){toast("Cannot start audio service: ${e.message}")}
    }
    private fun stopHold(){if(touchHeld){touchHeld=false;startService(Intent(this,WorkService::class.java).setAction("STOP"));if(::record.isInitialized)record.isPressed=false}}
    @Suppress("DEPRECATION")
    private fun safeInsets(i: WindowInsets): android.graphics.Insets = if(Build.VERSION.SDK_INT>=30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()) else android.graphics.Insets.of(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom)
    private fun applyInsets(view: View) {
        view.setOnApplyWindowInsetsListener{v,i->
            val b=safeInsets(i)
            v.setPadding(b.left,b.top,b.right,b.bottom);i
        };view.requestApplyInsets()
    }
    private fun show(next: String) {
        if(next=="project") {
            stopPlayer()
            startActivity(Intent(this, ProjectActivity::class.java))
            return
        }
        stopPlayer();screen=next;version=-1;rows.clear()
        if(next=="settings"){settings();return}
        if(next=="about") {
            val outer=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(Color.WHITE)}
            val back=Button(this).apply{text="← EPISODES";setOnClickListener{show("episodes")}}
            val text=TextView(this).apply{text="EPISODE 1.0\n\nFIELD GUIDE\n\n1. HOLD red. Speak. RELEASE.\n2. TAP ▶ to check. HOLD a row to reorder.\n3. MAKE joins all episodes in list order.\n4. Open RECORDINGS from the menu.\n5. TAP ↗ to share an Ogg/Opus file.\n\nSETTINGS apply to the next MAKE.\nLong-press a failed job to retry.\n\nOffline. No accounts. No network permission.\nTemporary audio stays private.\n\nExport important recordings before uninstalling or clearing app data.";textSize=17f;setPadding(dp(24),dp(24),dp(24),dp(24))}
            outer.addView(back);outer.addView(ScrollView(this).apply{addView(text)})
            setContentView(outer);applyInsets(outer);return
        }
        setContentView(R.layout.main)
        applyInsets(findViewById(R.id.root))
        list=findViewById(R.id.list);scroll=findViewById(R.id.scroll);empty=findViewById(R.id.empty)
        make=findViewById(R.id.make);record=findViewById(R.id.record)
        val isDraft=screen=="episodes"
        findViewById<TextView>(R.id.title).text=if(isDraft)"EPISODES" else "RECORDINGS"
        findViewById<View>(R.id.footer).visibility=if(isDraft)View.VISIBLE else View.GONE
        make.visibility=if(isDraft)View.VISIBLE else View.GONE
        findViewById<Button>(R.id.menu).apply{
            text=if(isDraft)"☰" else "←";contentDescription=if(isDraft)"Menu" else "Back to episodes"
            setOnClickListener {if(!isDraft)show("episodes")else PopupMenu(this@MainActivity,this).apply{
                menu.add("RECORDINGS");menu.add("PROJECT");menu.add("SETTINGS");menu.add("ABOUT")
                setOnMenuItemClickListener{show(it.title.toString().lowercase());true};show()
            }}
        }
        make.setOnClickListener {
            stopPlayer()
            try {if(Store.make()!=null){service("WORK");show("recordings")}}catch(e:Exception){toast("Cannot create job: ${e.message}")}
        }
        findViewById<Button>(R.id.clear).setOnClickListener {
            if(touchHeld || dragging!=null || synchronized(Store){Store.recording!=null}) return@setOnClickListener
            AlertDialog.Builder(this).setTitle("Clear all episodes?")
                .setMessage("All draft episodes will be permanently deleted. Recordings and processing jobs are not affected.")
                .setPositiveButton("CLEAR") { _, _ ->
                    if(!touchHeld && dragging==null) try {
                        stopPlayer(); Store.clearDrafts(); version=-1; refresh()
                    } catch(e:Exception) { toast("Cannot clear episodes: ${e.message}") }
                }.setNegativeButton("cancel", null).show()
        }
        record.setOnTouchListener {v,event->
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN->{
                    if(dragging==null && synchronized(Store){Store.recording==null}) {
                        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),7)
                        else {stopPlayer();touchHeld=true;v.isPressed=true;v.parent.requestDisallowInterceptTouchEvent(true);service("RECORD")}
                    };true
                }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{stopHold();v.parent.requestDisallowInterceptTouchEvent(false);true}
                else->true
            }
        }
        record.setOnClickListener{toast("Hold to record; release to keep")}
        scroll.setOnDragListener{_,event->
            when(event.action) {
                DragEvent.ACTION_DRAG_STARTED->dragging!=null
                DragEvent.ACTION_DRAG_LOCATION->{dragY=event.y;moveDragged();true}
                DragEvent.ACTION_DROP->true
                DragEvent.ACTION_DRAG_ENDED->{
                    dragging?.let{rows[it]?.visibility=View.VISIBLE};dragging=null
                    handler.removeCallbacks(autoScroll)
                    synchronized(Store){Store.save()};version=-1;refresh();true
                }
                else->true
            }
        }
        refresh()
        handler.removeCallbacks(tick);if(resumed)handler.post(tick)
    }
    private fun settings() {
        setContentView(R.layout.settings)
        val content=findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        // Keep layout's own padding while adding safe system-bar space.
        content.setOnApplyWindowInsetsListener{v,i->val b=safeInsets(i);v.setPadding(dp(20)+b.left,dp(20)+b.top,dp(20)+b.right,dp(20)+b.bottom);i};content.requestApplyInsets()
        val o=synchronized(Store){Store.options}
        val bit=findViewById<SeekBar>(R.id.bit);val norm=findViewById<SeekBar>(R.id.norm);val overlap=findViewById<SeekBar>(R.id.overlap)
        bit.progress=o.bitrate-10;norm.progress=o.normalization;overlap.progress=o.overlap
        fun labels(){
            findViewById<TextView>(R.id.bitLabel).text="OPUS bitrate: ${bit.progress+10} kbps  (10–150)"
            findViewById<TextView>(R.id.normLabel).text="Normalization: ${norm.progress}  (0 = off, 10 = fast)"
            findViewById<TextView>(R.id.overlapLabel).text="Overlap / fade: ${overlap.progress} ms  (0–500)"
        }
        val listener=object: SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s:SeekBar?,p:Int,fromUser:Boolean){labels()}
            override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){}
        }
        bit.setOnSeekBarChangeListener(listener);norm.setOnSeekBarChangeListener(listener);overlap.setOnSeekBarChangeListener(listener);labels()
        findViewById<Button>(R.id.cancel).setOnClickListener{show("episodes")}
        findViewById<Button>(R.id.save).setOnClickListener{
            try{synchronized(Store){Store.options=Options(bit.progress+10,norm.progress,overlap.progress);Store.save()};show("episodes")}catch(e:Exception){toast("Save failed: ${e.message}")}
        }
    }
    private fun refresh() {
        if(screen!="episodes" && screen!="recordings")return
        synchronized(Store) {
            if(Store.message.isNotEmpty()){toast(Store.message);Store.message=""}
            make.isEnabled=Store.clips.isNotEmpty() && Store.recording==null && !touchHeld && dragging==null
            record.isEnabled=dragging==null
            findViewById<Button>(R.id.clear).isEnabled=Store.clips.isNotEmpty() && Store.recording==null && !touchHeld && dragging==null
            if(version!=Store.revision && dragging==null){rebuild();version=Store.revision}
            if(screen=="episodes") {
                Store.clips.forEach{clip->
                    val row=rows[clip.id]?:return@forEach
                    val live=Store.recording?.id==clip.id
                    updateRow(row,clip.id,clip.samples,clip.peaks,live)
                }
            }else Store.jobs.forEach{job->
                val row=rows[job.id]?:return@forEach
                if(job.state=="done")updateRow(row,job.id,job.samples,job.peaks,false)
                else {
                    row.findViewById<ProgressBar>(R.id.progress).progress=job.progress
                    row.findViewById<TextView>(R.id.time).text=if(job.state=="error")"Failed · hold to retry" else "${job.progress}% · ${job.state}"
                }
            }
        }
    }
    private fun rebuild() {
        val wasBottom=scroll.getChildAt(0).height-scroll.scrollY-scroll.height<dp(120)
        list.removeAllViews();rows.clear()
        val draft=screen=="episodes"
        val count=if(draft)Store.clips.size else Store.jobs.size
        empty.visibility=if(count==0)View.VISIBLE else View.GONE
        empty.text=if(draft)"Hold the red button to record.\nRelease to keep the episode." else "No recordings yet.\nRecord episodes, then tap MAKE."
        if(draft)Store.clips.forEachIndexed{index,clip->
            val row=addRow(clip.id)
            row.findViewById<TextView>(R.id.label).text="EPISODE ${index+1} · hold to reorder"
            row.findViewById<Button>(R.id.play).setOnClickListener{play(clip.id,false)}
            row.findViewById<Button>(R.id.delete).setOnClickListener{confirm("Delete episode?"){
                stopPlayer();synchronized(Store){Store.clips.remove(clip);Store.save();Store.pcm(clip.id).delete()};version=-1;refresh()
            }}
            row.setOnLongClickListener{
                if(Store.recording!=null || touchHeld) false else {
                    stopPlayer();dragging=clip.id
                    val ok=row.startDragAndDrop(ClipData.newPlainText("episode",clip.id),View.DragShadowBuilder(row),clip.id,0)
                    if(ok){row.visibility=View.INVISIBLE;handler.post(autoScroll)}else dragging=null
                    ok
                }
            }
            row.accessibilityDelegate=object: View.AccessibilityDelegate(){
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo){super.onInitializeAccessibilityNodeInfo(host,info);info.addAction(AccessibilityNodeInfo.AccessibilityAction(1001,"Move up"));info.addAction(AccessibilityNodeInfo.AccessibilityAction(1002,"Move down"))}
                override fun performAccessibilityAction(host:View,action:Int,args:Bundle?):Boolean {
                    if(action==1001 || action==1002){synchronized(Store){val old=Store.clips.indexOf(clip);val dest=(old+if(action==1001)-1 else 1).coerceIn(0,Store.clips.lastIndex);if(Store.recording==null){Store.clips.removeAt(old);Store.clips.add(dest,clip);Store.save()}};refresh();return true};return super.performAccessibilityAction(host,action,args)
                }
            }
        }else Store.jobs.forEachIndexed{index,job->
            val row=addRow(job.id);val done=job.state=="done"
            row.findViewById<TextView>(R.id.label).text="RECORDING ${index+1} · ${job.options.bitrate} kbps"
            row.findViewById<View>(R.id.wave).visibility=if(done)View.VISIBLE else View.GONE
            row.findViewById<View>(R.id.progress).visibility=if(done)View.GONE else View.VISIBLE
            row.findViewById<Button>(R.id.play).apply{isEnabled=done;setOnClickListener{play(job.id,true)}}
            row.findViewById<Button>(R.id.share).apply{visibility=if(done)View.VISIBLE else View.GONE;setOnClickListener{share(job)}}
            row.findViewById<Button>(R.id.delete).apply{
                isEnabled=done || job.state=="error"
                setOnClickListener{confirm("Delete recording?",if(job.state=="error")"This also deletes the source episodes of this failed job." else null){
                    stopPlayer();synchronized(Store){Store.jobs.remove(job);Store.save();Store.ogg(job.id).delete();job.clips.forEach{Store.pcm(it.id).delete()}};refresh()
                }}
            }
            row.setOnLongClickListener{
                if(job.state=="error"){
                    AlertDialog.Builder(this).setTitle("Processing failed").setMessage(job.error+"\nSource episodes are retained.")
                        .setPositiveButton("Retry"){_,_->synchronized(Store){job.state="queued";job.error="";Store.save()};service("WORK");refresh()}.setNegativeButton("Cancel",null).show();true
                }else false
            }
        }
        if(draft && wasBottom)scroll.post{scroll.fullScroll(View.FOCUS_DOWN)}
    }
    private fun addRow(id: String): View {
        val row=layoutInflater.inflate(R.layout.row,list,false)
        (row.layoutParams as LinearLayout.LayoutParams).bottomMargin=dp(5)
        // Vector trash icon avoids relying on a device's emoji font.
        row.findViewById<Button>(R.id.delete).apply{text="";setCompoundDrawablesWithIntrinsicBounds(0,R.drawable.ic_trash,0,0);compoundDrawablePadding=0;gravity=Gravity.CENTER;setPadding(dp(10),dp(14),dp(10),0)}
        list.addView(row);rows[id]=row;return row
    }
    private fun updateRow(row:View,id:String,samples:Long,bars:IntArray,live:Boolean) {
        row.findViewById<Button>(R.id.play).apply{text=when{live->"●";preparing==id->"…";playing==id && player?.isPlaying==true->"Ⅱ";else->"▶"};isEnabled=!live}
        row.findViewById<View>(R.id.delete).isEnabled=!live
        val seconds=samples.toDouble()/RATE
        var pos=0f
        if(playing==id)try{pos=(player?.currentPosition?:0)/1000f/seconds.toFloat()}catch(_:Exception){}
        row.findViewById<TextView>(R.id.time).text=if(live)"REC · ${duration(seconds)}" else duration(seconds)
        row.findViewById<WaveView>(R.id.wave).apply{
            if(live || peaks!==bars || position!=pos || this.live!=live){peaks=if(live && bars.isEmpty())intArrayOf(Store.level) else bars;position=pos;this.live=live;invalidate()}
        }
    }
    private fun moveDragged() {
        val id=dragging?:return
        val y=dragY+scroll.scrollY
        synchronized(Store) {
            val from=Store.clips.indexOfFirst{it.id==id};if(from<0)return
            var to=from
            for(i in 0 until list.childCount){val child=list.getChildAt(i);if(y>child.top+child.height/2)to=i else {to=if(i<=from)i else i-1;break}}
            to=to.coerceIn(0,Store.clips.lastIndex)
            if(from!=to) {
                val oldTops=(0 until list.childCount).associate{list.getChildAt(it) to list.getChildAt(it).top}
                val c=Store.clips.removeAt(from);Store.clips.add(to,c)
                val row=list.getChildAt(from);list.removeViewAt(from);list.addView(row,to)
                list.post{oldTops.forEach{(v,top)->if(v.visibility==View.VISIBLE){v.translationY=(top-v.top).toFloat();v.animate().translationY(0f).setDuration(130).start()}}}
            }
        }
    }
    private fun play(id:String,final:Boolean) {
        if(touchHeld || synchronized(Store){Store.recording!=null})return
        if(playing==id && player!=null) {
            try{if(player!!.isPlaying)player!!.pause()else player!!.start()}catch(e:Exception){stopPlayer();toast("Playback failed")};return
        }
        stopPlayer();val token=playToken;preparing=id
        val input=if(final)Store.ogg(id)else Store.pcm(id)
        playbackWorker.execute {
            var temp:File?=null
            try {
                val source=if(final)input else File.createTempFile("preview-",".wav",cacheDir).also{temp=it;Audio.wav(input,it)}
                handler.post {
                    if(token!=playToken || isFinishing){temp?.delete();return@post}
                    tempWave=temp
                    try {
                        val p=MediaPlayer();player=p;playing=id
                        p.setDataSource(source.path)
                        p.setOnPreparedListener{if(token==playToken){preparing=null;it.start()}}
                        p.setOnCompletionListener{stopPlayer()}
                        p.setOnErrorListener{_,_,_->stopPlayer();toast("Cannot play this file");true}
                        p.prepareAsync()
                    }catch(e:Exception){stopPlayer();toast("Playback failed: ${e.message}")}
                }
            }catch(e:Exception){temp?.delete();handler.post{if(token==playToken){preparing=null;toast("Playback failed: ${e.message}")}}}
        }
    }
    private fun stopPlayer(){playToken++;try{player?.release()}catch(_:Exception){};player=null;playing=null;preparing=null;tempWave?.delete();tempWave=null}
    private fun share(job:Job) {
        val uri=Uri.parse("content://$packageName.share/${job.id}.ogg")
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "audio/ogg"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Recording", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try{startActivity(Intent.createChooser(i,"Share recording"))}catch(_:ActivityNotFoundException){toast("No sharing application installed")}
    }
    private fun confirm(title:String,message:String?=null,action:()->Unit){AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("Delete"){_,_->try{action()}catch(e:Exception){toast("Delete failed: ${e.message}")}}.setNegativeButton("Cancel",null).show()}
    private fun duration(s:Double):String {val n=s.toInt();return if(s<1)String.format(java.util.Locale.US,"%.2f s",s)else "%02d:%02d".format(n/60,n%60)}
    private fun toast(s:String){Toast.makeText(this,s,Toast.LENGTH_LONG).show()}
}
