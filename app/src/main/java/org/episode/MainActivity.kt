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
    private val seekRequests=SeekRequests()
    private var activeScrub: String?=null
    private var playbackEnded=false
    private var playWhenReady=false
    private val cursors=mutableMapOf<String,Float>()
    private var lastRawY=0f
    private var floating:ImageView?=null
    private var dragBitmap:android.graphics.Bitmap?=null
    private var dragOffset=0f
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
        savedInstanceState?.getBundle("cursors")?.let { b -> for(key in b.keySet())cursors[key]=b.getFloat(key) }
        screen=savedInstanceState?.getString("screen")?:"episodes"
        if(screen=="settings")screen="episodes"
        show(screen)
        if(synchronized(Store){Store.jobs.any{it.state=="queued"}})service("WORK")
    }
    override fun onSaveInstanceState(outState: Bundle) {rememberCursor();outState.putString("screen",screen)
        outState.putBundle("cursors",Bundle().apply{cursors.forEach{(id,pos)->putFloat(id,pos)}})
        super.onSaveInstanceState(outState)}
    override fun onResume(){super.onResume();resumed=true;if(::list.isInitialized){handler.removeCallbacks(tick);handler.post(tick)}}
    override fun onPause(){finishReorder();resumed=false;handler.removeCallbacks(tick);stopHold();stopPlayer();super.onPause()}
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
            if(synchronized(Store){Store.options.autoProject}) startActivityForResult(Intent(this,ProjectActivity::class.java), 42) else makeRecording()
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
        refresh()
        handler.removeCallbacks(tick);if(resumed)handler.post(tick)
    }
    @Deprecated("Platform activity results avoid AndroidX")
    override fun onActivityResult(requestCode:Int, resultCode:Int, data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==42 && resultCode==RESULT_OK)makeRecording()
    }
    private fun makeRecording() {
        try { if(Store.make()!=null) {service("WORK");show("recordings");scroll.post{scroll.fullScroll(View.FOCUS_DOWN)}} }
        catch(e:Exception){toast("Cannot create job: ${e.message}")}
    }
    private fun settings() {
        setContentView(R.layout.settings)
        val content=findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        // Keep layout's own padding while adding safe system-bar space.
        content.setOnApplyWindowInsetsListener{v,i->val b=safeInsets(i);v.setPadding(dp(20)+b.left,dp(20)+b.top,dp(20)+b.right,dp(20)+b.bottom);i};content.requestApplyInsets()
        val o=synchronized(Store){Store.options}
        val bit=findViewById<SeekBar>(R.id.bit);val norm=findViewById<SeekBar>(R.id.norm);val overlap=findViewById<SeekBar>(R.id.overlap)
        bit.progress=o.bitrate-10;norm.progress=o.normalization;overlap.progress=o.overlap
        val autoProject=findViewById<CheckBox>(R.id.autoProject);autoProject.isChecked=o.autoProject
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
            try{synchronized(Store){Store.options=Options(bit.progress+10,norm.progress,overlap.progress,autoProject.isChecked);Store.save()};show("episodes")}catch(e:Exception){toast("Save failed: ${e.message}")}
        }
    }
    private fun refresh() {
        if(screen!="episodes" && screen!="recordings")return
        synchronized(Store) {
            if(Store.message.isNotEmpty()){toast(Store.message);Store.message=""}
            make.isEnabled=Store.clips.isNotEmpty() && Store.recording==null && !touchHeld && dragging==null
            record.isEnabled=dragging==null
            findViewById<Button>(R.id.clear).isEnabled=Store.clips.isNotEmpty() && Store.recording==null && !touchHeld && dragging==null
            if(version!=Store.revision && dragging==null && activeScrub==null){rebuild();version=Store.revision}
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
            bindWave(row,clip.id,false)
            row.findViewById<TextView>(R.id.label).text="EPISODE ${index+1} · hold to reorder"
            row.findViewById<Button>(R.id.play).setOnClickListener{play(clip.id,false)}
            row.findViewById<Button>(R.id.delete).setOnClickListener{confirm("Delete episode?"){
                stopPlayer();synchronized(Store){Store.clips.remove(clip);Store.save();Store.pcm(clip.id).delete()};version=-1;refresh()
            }}
            row.accessibilityDelegate=object: View.AccessibilityDelegate(){
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo){super.onInitializeAccessibilityNodeInfo(host,info);info.addAction(AccessibilityNodeInfo.AccessibilityAction(1001,"Move up"));info.addAction(AccessibilityNodeInfo.AccessibilityAction(1002,"Move down"))}
                override fun performAccessibilityAction(host:View,action:Int,args:Bundle?):Boolean {
                    if(action==1001 || action==1002){synchronized(Store){val old=Store.clips.indexOf(clip);val dest=(old+if(action==1001)-1 else 1).coerceIn(0,Store.clips.lastIndex);if(Store.recording==null){Store.clips.removeAt(old);Store.clips.add(dest,clip);Store.save()}};refresh();return true};return super.performAccessibilityAction(host,action,args)
                }
            }
        }else Store.jobs.forEach{job->
            val row=addRow(job.id);val done=job.state=="done"
            if(done)bindWave(row,job.id,true)
            row.findViewById<TextView>(R.id.label).text="${job.project.title.ifBlank { "Untitled" }} (${job.project.author.ifBlank { "Unknown" }})"
            row.findViewById<View>(R.id.wave).visibility=if(done)View.VISIBLE else View.GONE
            row.findViewById<View>(R.id.progress).visibility=if(done)View.GONE else View.VISIBLE
            row.findViewById<Button>(R.id.play).apply{isEnabled=done;setOnClickListener{play(job.id,true)}}
            row.findViewById<Button>(R.id.share).apply{visibility=if(done)View.VISIBLE else View.GONE;setOnClickListener{share(job)}}
            row.findViewById<Button>(R.id.delete).apply{
                isEnabled=done || job.state=="error"
                setOnClickListener{confirm("Delete recording?",if(job.state=="error")"This also deletes the source episodes of this failed job." else null){
                    stopPlayer();synchronized(Store){val output=Store.ogg(job.id);Store.jobs.remove(job);Store.save();output.delete();job.clips.forEach{Store.pcm(it.id).delete()}};refresh()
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
    private fun bindWave(row:View,id:String,final:Boolean) {
        row.findViewById<WaveView>(R.id.wave).apply {
            canSeek = { dragging==null && !touchHeld && synchronized(Store){Store.recording==null} }
            onScrubState = { active ->
                if(active) activeScrub=id else if(activeScrub==id) activeScrub=null
            }
            onSeek = { fraction -> seekPlayback(id,final,fraction) }
            if(!final)onReorder={beginReorder(id,row)}
        }
        // Non-button row background shares waveform arbitration; buttons retain their own actions.
        row.setOnTouchListener { _, event ->
            val wave=row.findViewById<WaveView>(R.id.wave)
            val location=IntArray(2);wave.getLocationOnScreen(location)
            val copy=MotionEvent.obtain(event)
            copy.setLocation(event.rawX-location[0],event.rawY-location[1])
            try{wave.onTouchEvent(copy)}finally{copy.recycle()}
        }
    }
    private fun updateRow(row:View,id:String,samples:Long,bars:IntArray,live:Boolean) {
        val ready=playing==id && preparing==null && player!=null
        val running=if(ready)try{player!!.isPlaying}catch(_:Exception){false}else false
        row.findViewById<Button>(R.id.play).apply{text=when{live->"●";preparing==id->"…";running->"Ⅱ";else->"▶"};isEnabled=!live}
        row.findViewById<View>(R.id.delete).isEnabled=!live
        val seconds=samples.toDouble()/RATE
        var pos=if(playing==id || preparing==id)seekRequests.indicator?:cursors[id]?:0f else cursors[id]?:0f
        if(ready && seekRequests.indicator==null)try {
            val duration=player!!.duration
            pos=if(playbackEnded)1f else if(duration>0)player!!.currentPosition.toFloat()/duration else 0f
        }catch(_:Exception){}
        if(!live)cursors[id]=SeekRequests.normalized(pos)
        row.findViewById<TextView>(R.id.time).text=if(live)"REC · ${duration(seconds)}" else duration(seconds)
        row.findViewById<WaveView>(R.id.wave).apply {
            val shown=if(isScrubbing)position else SeekRequests.normalized(pos)
            if(live || peaks!==bars || position!=shown || this.live!=live){peaks=if(live && bars.isEmpty())intArrayOf(Store.level) else bars;position=shown;this.live=live;invalidate()}
        }
    }
    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
        lastRawY=event.rawY
        if(dragging!=null) {
            when(event.actionMasked) {
                MotionEvent.ACTION_MOVE -> updateReorder(event.rawY)
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                    // Clear the original touch target even if its row was moved in the layout.
                    val cancel=MotionEvent.obtain(event);cancel.action=MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel);cancel.recycle()
                    finishReorder()
                }
            }
            return true
        }
        return super.dispatchTouchEvent(event)
    }
    private fun beginReorder(id:String,row:View):Boolean {
        if(!resumed || dragging!=null || touchHeld || synchronized(Store){Store.recording!=null})return false
        val body=findViewById<FrameLayout>(R.id.body)
        val rowAt=IntArray(2);val bodyAt=IntArray(2)
        row.getLocationOnScreen(rowAt);body.getLocationOnScreen(bodyAt)
        val bitmap=android.graphics.Bitmap.createBitmap(row.width.coerceAtLeast(1),row.height.coerceAtLeast(1),android.graphics.Bitmap.Config.ARGB_8888)
        row.draw(android.graphics.Canvas(bitmap))
        stopPlayer();dragging=id
        dragOffset=(lastRawY-rowAt[1]).coerceIn(0f,row.height.toFloat())
        dragBitmap=bitmap
        floating=ImageView(this).apply {
            setImageBitmap(bitmap);alpha=0.93f;elevation=dp(10).toFloat()
            body.addView(this,FrameLayout.LayoutParams(row.width,row.height))
            x=(rowAt[0]-bodyAt[0]).toFloat()
            y=(rowAt[1]-bodyAt[1]).toFloat()
        }
        row.visibility=View.INVISIBLE
        row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        scroll.requestDisallowInterceptTouchEvent(true)
        updateReorder(lastRawY);handler.post(autoScroll)
        return true
    }
    private fun updateReorder(rawY:Float) {
        val scrollAt=IntArray(2);scroll.getLocationOnScreen(scrollAt)
        dragY=rawY-scrollAt[1]
        val body=findViewById<FrameLayout>(R.id.body)
        val bodyAt=IntArray(2);body.getLocationOnScreen(bodyAt)
        floating?.let{it.y=(rawY-bodyAt[1]-dragOffset).coerceIn(0f,(body.height-it.layoutParams.height).coerceAtLeast(0).toFloat())}
        moveDragged()
    }
    private fun finishReorder() {
        val id=dragging?:return
        handler.removeCallbacks(autoScroll)
        floating?.let{(it.parent as? android.view.ViewGroup)?.removeView(it)}
        floating=null;dragBitmap?.recycle();dragBitmap=null
        rows[id]?.visibility=View.VISIBLE
        dragging=null;activeScrub=null
        if(::scroll.isInitialized)scroll.requestDisallowInterceptTouchEvent(false)
        try{synchronized(Store){Store.save()}}catch(e:Exception){toast("Cannot save episode order: ${e.message}")}
        version=-1
        if(resumed)refresh()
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
    private fun playbackAllowed() = !touchHeld && dragging==null && synchronized(Store){Store.recording==null}
    private fun play(id:String,final:Boolean) {
        if(!playbackAllowed())return
        if(preparing==id){playWhenReady=!playWhenReady;return}
        if(playing==id && player!=null) {
            try {
                playWhenReady=!playWhenReady
                if(!playWhenReady){player!!.pause();rememberCursor()}
                else if(playbackEnded){cursors[id]=0f;seekRequests.request(0f);dispatchSeek()}
                else if(seekRequests.indicator==null)player!!.start()
            }catch(e:Exception){stopPlayer();toast("Playback failed")}
            return
        }
        startPlayback(id,final,cursors[id],true)
    }
    private fun seekPlayback(id:String,final:Boolean,fraction:Float) {
        if(!playbackAllowed())return
        cursors[id]=SeekRequests.normalized(fraction)
        if(preparing==id || playing==id) {
            seekRequests.request(fraction)
            if(preparing==null)dispatchSeek()
        }else if(playWhenReady)startPlayback(id,final,fraction,true)
        // No active playback: keep only the cursor. Touch never starts an idle player.
    }
    /** Coalesce drag events while a native seek is in flight; newest position always wins. */
    private fun dispatchSeek() {
        if(preparing!=null)return
        val p=player?:return
        val fraction=seekRequests.take()?:return
        try {
            playbackEnded=false
            p.seekTo(SeekRequests.milliseconds(fraction,p.duration),MediaPlayer.SEEK_CLOSEST)
            // Do not change transport state: an idle/paused player must remain silent.
        }catch(e:Exception){stopPlayer();toast("Seek failed: ${e.message}")}
    }
    private fun startPlayback(id:String,final:Boolean,initialSeek:Float?,autoPlay:Boolean) {
        stopPlayer()
        playWhenReady=autoPlay
        if(initialSeek!=null)seekRequests.request(initialSeek)
        val token=playToken;preparing=id
        val input=if(final)Store.ogg(id)else Store.pcm(id)
        playbackWorker.execute {
            var temp:File?=null
            try {
                val source=if(final)input else File.createTempFile("preview-",".wav",cacheDir).also{temp=it;Audio.wav(input,it)}
                handler.post {
                    if(token!=playToken || isFinishing || isDestroyed){temp?.delete();return@post}
                    tempWave=temp
                    try {
                        val p=MediaPlayer();player=p;playing=id
                        p.setDataSource(source.path)
                        p.setOnPreparedListener {
                            if(token==playToken) {
                                preparing=null
                                if(seekRequests.indicator!=null)dispatchSeek() else if(playWhenReady)it.start()
                            }
                        }
                        p.setOnSeekCompleteListener {
                            if(token==playToken)try {
                                seekRequests.complete()
                                playbackEnded=false
                                if(playWhenReady)it.start()
                                dispatchSeek()
                            }catch(e:Exception){stopPlayer();toast("Seek failed: ${e.message}")}
                        }
                        p.setOnCompletionListener {
                            if(token==playToken) {
                                playbackEnded=true
                                if(seekRequests.indicator!=null)dispatchSeek()
                                else {playWhenReady=false;cursors[id]=1f}
                            }
                        }
                        p.setOnErrorListener{_,_,_->if(token==playToken){stopPlayer();toast("Cannot play this file")};true}
                        p.prepareAsync()
                    }catch(e:Exception){stopPlayer();toast("Playback failed: ${e.message}")}
                }
            }catch(e:Exception){temp?.delete();handler.post{if(token==playToken){stopPlayer();toast("Playback failed: ${e.message}")}}}
        }
    }
    private fun rememberCursor() {
        val id=preparing?:playing?:return
        val target=seekRequests.indicator
        if(target!=null){cursors[id]=target;return}
        if(preparing==null)try {
            val p=player?:return
            if(p.duration>0)cursors[id]=if(playbackEnded)1f else SeekRequests.normalized(p.currentPosition.toFloat()/p.duration)
        }catch(_:Exception){}
    }
    private fun stopPlayer(){
        rememberCursor();playWhenReady=false
        playToken++;seekRequests.clear();playbackEnded=false
        try{player?.release()}catch(_:Exception){}
        player=null;playing=null;preparing=null;tempWave?.delete();tempWave=null
    }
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
