package org.episode

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

const val RATE = 48000
fun newId(): String = UUID.randomUUID().toString()
data class Options(val bitrate: Int = 35, val normalization: Int = 0, val overlap: Int = 100, val autoProject: Boolean = true) {
    fun json() = JSONObject().put("bitrate", bitrate).put("normalization", normalization).put("overlap", overlap).put("autoProject", autoProject)
    companion object {
        fun read(j: JSONObject) = Options(j.optInt("bitrate",35).coerceIn(10,150), j.optInt("normalization",0).coerceIn(0,10), j.optInt("overlap",100).coerceIn(0,500), j.optBoolean("autoProject",true))
    }
}
data class Clip(val id: String, var samples: Long = 0, var peaks: IntArray = intArrayOf()) {
    fun json() = JSONObject().put("id",id).put("samples",samples).put("peaks",JSONArray(peaks.toList()))
    companion object { fun read(j: JSONObject): Clip { val a=j.getJSONArray("peaks"); return Clip(j.getString("id"),j.getLong("samples"),IntArray(a.length()){a.getInt(it)}) } }
}
data class Job(val id: String, val clips: List<Clip>, val options: Options, var state: String = "queued", var progress: Int = 0, var samples: Long = 0, var peaks: IntArray = intArrayOf(), var error: String = "", val project: Project = Project(), val filename: String = "") {
    fun json() = JSONObject().put("id",id).put("clips",JSONArray(clips.map{it.json()})).put("options",options.json()).put("state",state).put("samples",samples).put("peaks",JSONArray(peaks.toList())).put("error",error).put("project",project.json()).put("filename",filename)
    companion object {
        fun read(j: JSONObject): Job {
            val a=j.getJSONArray("clips"); val p=j.getJSONArray("peaks")
            return Job(j.getString("id"),List(a.length()){Clip.read(a.getJSONObject(it))},Options.read(j.getJSONObject("options")),j.getString("state").let{if(it=="working") "queued" else it},0,j.optLong("samples"),IntArray(p.length()){p.getInt(it)},j.optString("error"),Project.read(j.optJSONObject("project")),j.optString("filename"))
        }
    }
}

/** All model access is guarded by this object's monitor. PCM files are append-only while recording. */
object Store {
    lateinit var root: File
    val clips = mutableListOf<Clip>()
    val jobs = mutableListOf<Job>()
    var options = Options()
    var project = Project()
    var recording: Clip? = null
    var level = 0
    var message = ""
    var revision = 0L
    private var initialized = false
    fun pcm(id: String) = File(root,"clips/$id.pcm")
    @Synchronized fun ogg(id: String): File {
        val name=jobs.firstOrNull{it.id==id}?.filename.orEmpty()
        return File(root,"recordings/" + if(name.isNotEmpty() && File(name).name==name) name else "$id.ogg")
    }
    @Synchronized fun init(context: Context) {
        if(initialized) return
        root=context.filesDir
        File(root,"covers").mkdirs(); File(root,"clips").mkdirs(); File(root,"recordings").mkdirs()
        val f=AtomicFile(File(root,"state.json"))
        if(f.baseFile.exists()) {
            // Never silently overwrite a damaged manifest.
            val j=JSONObject(f.openRead().bufferedReader().use{it.readText()})
            options=Options.read(j.getJSONObject("options"))
            project=Project.read(j.optJSONObject("project"))
            val c=j.getJSONArray("clips"); repeat(c.length()){ clips.add(Clip.read(c.getJSONObject(it))) }
            val q=j.getJSONArray("jobs"); repeat(q.length()){ jobs.add(Job.read(q.getJSONObject(it))) }
            clips.removeAll{ !pcm(it.id).exists() || pcm(it.id).length()<2 }
            // A process may have died while appending an episode. Recover its complete samples.
            clips.forEach { val n=pcm(it.id).length()/2; if(n!=it.samples) {it.samples=n; it.peaks=Audio.peaks(pcm(it.id))} }
            jobs.filter{it.state=="done" && !ogg(it.id).exists()}.forEach{it.state="error";it.error="Output file is missing"}
        }
        // Delete only unreferenced PCM, not job inputs. State is committed before cleanup.
        val used=(clips.map{it.id}+jobs.filter{it.state!="done"}.flatMap{it.clips.map{c->c.id}}).toSet()
        File(root,"clips").listFiles()?.filter{it.nameWithoutExtension !in used}?.forEach{it.delete()}
        File(root,"recordings").listFiles()?.filter{it.extension=="part"}?.forEach{it.delete()}
        root.listFiles()?.filter{it.isDirectory && it.name.startsWith("work-")}?.forEach{it.deleteRecursively()}
        initialized=true; save()
    }
    @Synchronized fun save() {
        val j=JSONObject().put("options",options.json()).put("project",project.json()).put("clips",JSONArray(clips.map{it.json()})).put("jobs",JSONArray(jobs.map{it.json()}))
        val a=AtomicFile(File(root,"state.json")); val out=a.startWrite()
        try { out.write(j.toString().toByteArray()); a.finishWrite(out); revision++ } catch(e:Exception){a.failWrite(out);throw e}
    }
    @Synchronized fun clearDrafts() {
        check(recording == null) { "Stop recording first" }
        val old = clips.toList()
        clips.clear()
        try { save() } catch(e: Exception) { clips.addAll(old); throw e }
        old.forEach { pcm(it.id).delete() }
    }
    @Synchronized fun cleanCovers() {
        val used = jobs.map { it.project.cover }.toSet() + project.cover
        File(root, "covers").listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }
    @Synchronized fun make(): Job? {
        if(recording!=null || clips.isEmpty()) return null
        val old=clips.toList()
        val base=RecordingName.base(project,System.currentTimeMillis())
        var name="$base.ogg"; var suffix=2
        while(jobs.any{it.filename==name} || File(root,"recordings/$name").exists()) {name="$base-${suffix++}.ogg"}
        val job=Job(newId(),old,options,project=project,filename=name)
        jobs.add(job); clips.clear()
        try {save()} catch(e:Exception){jobs.remove(job);clips.addAll(old);throw e}
        return job
    }
}
