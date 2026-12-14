package org.episode

import android.app.*
import android.content.*
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.widget.*
import java.io.File
import java.util.concurrent.Executors

open class ImageActivity: Activity() {
    protected val worker=Executors.newSingleThreadExecutor()
    protected val ui=Handler(Looper.getMainLooper())
    protected fun safe(view:View) {
        view.setOnApplyWindowInsetsListener{v,i->
            @Suppress("DEPRECATION")
            val b=if(Build.VERSION.SDK_INT>=30)i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()) else android.graphics.Insets.of(i.systemWindowInsetLeft,i.systemWindowInsetTop,i.systemWindowInsetRight,i.systemWindowInsetBottom)
            v.setPadding(b.left,b.top,b.right,b.bottom);i
        };view.requestApplyInsets()
    }
    protected fun error(e:Throwable) {if(!isFinishing && !isDestroyed)AlertDialog.Builder(this).setTitle("Image error").setMessage(e.message?:"Cannot process this image").setPositiveButton("OK",null).show()}
    override fun onDestroy(){worker.shutdown();super.onDestroy()}
}

class ProjectActivity:ImageActivity() {
    private lateinit var session:File
    private var selected=""
    private var busy=false
    private lateinit var titleField:EditText
    private lateinit var authorField:EditText
    override fun onCreate(state:Bundle?) {
        super.onCreate(state);Store.init(this)
        session=File(cacheDir,state?.getString("session")?:"project-${newId()}").apply{mkdirs()}
        selected=state?.getString("selected")?:synchronized(Store){Store.project.cover}
        setContentView(R.layout.project);safe(findViewById(R.id.projectRoot))
        titleField=findViewById(R.id.projectTitle);authorField=findViewById(R.id.projectAuthor)
        val p=synchronized(Store){Store.project}
        titleField.setText(state?.getString("title")?:p.title);authorField.setText(state?.getString("author")?:p.author)
        findViewById<Button>(R.id.projectBack).setOnClickListener{cancel()}
        findViewById<Button>(R.id.projectCancel).setOnClickListener{cancel()}
        findViewById<Button>(R.id.projectSave).setOnClickListener{save()}
        findViewById<View>(R.id.imageChooser).setOnClickListener{if(!busy)choose()}
        findViewById<Button>(R.id.removeImage).setOnClickListener{selected="";preview()}
        findViewById<Button>(R.id.imageBW).setOnClickListener{blackAndWhite()}
        preview()
    }
    override fun onSaveInstanceState(out:Bundle) {
        out.putString("session",session.name);out.putString("selected",selected)
        out.putString("title",titleField.text.toString());out.putString("author",authorField.text.toString());super.onSaveInstanceState(out)
    }
    private fun selectedFile():File? = when {
        selected.isEmpty()->null
        selected=="draft.jpg"->File(session,selected)
        Regex("[a-f0-9-]{36}\\.jpg").matches(selected)->File(filesDir,"covers/$selected")
        else->null
    }
    private fun preview() {
        val bitmap=selectedFile()?.takeIf{it.isFile}?.let{BitmapFactory.decodeFile(it.path)}
        findViewById<ImageView>(R.id.projectImage).setImageBitmap(bitmap)
        findViewById<View>(R.id.imageHint).visibility=if(bitmap==null)View.VISIBLE else View.GONE
        findViewById<View>(R.id.removeImage).visibility=if(bitmap==null)View.GONE else View.VISIBLE
        findViewById<View>(R.id.imageBW).visibility=if(bitmap==null)View.GONE else View.VISIBLE
    }
    private fun setBusy(value:Boolean,text:String="") {
        busy=value
        for(id in intArrayOf(R.id.projectSave,R.id.projectCancel,R.id.projectBack,R.id.removeImage,R.id.imageBW,R.id.imageChooser))findViewById<View>(id).isEnabled=!value
        findViewById<TextView>(R.id.projectStatus).text=text
    }
    private fun blackAndWhite() {
        val source=selectedFile()?.takeIf{it.isFile}?:return
        setBusy(true,"Converting image…")
        worker.execute {
            val temp=File(session,"bw-new.jpg")
            try {
                val bitmap=BitmapFactory.decodeFile(source.path)?:error("Cannot decode cover")
                try {
                    val result=android.graphics.Bitmap.createBitmap(bitmap.width,bitmap.height,android.graphics.Bitmap.Config.ARGB_8888)
                    try {
                        val matrix=android.graphics.ColorMatrix().apply{setSaturation(0f)}
                        val paint=android.graphics.Paint().apply{colorFilter=android.graphics.ColorMatrixColorFilter(matrix)}
                        android.graphics.Canvas(result).drawBitmap(bitmap,0f,0f,paint)
                        temp.outputStream().use{check(result.compress(android.graphics.Bitmap.CompressFormat.JPEG,94,it)){"Cannot save image"}}
                    } finally {result.recycle()}
                } finally {bitmap.recycle()}
                check(temp.renameTo(File(session,"draft.jpg"))){"Cannot commit image"}
                ui.post{if(!isDestroyed){selected="draft.jpg";setBusy(false);preview()}}
            }catch(e:Throwable){temp.delete();ui.post{if(!isDestroyed){setBusy(false);error(e)}}}
        }
    }
    private fun choose() {
        AlertDialog.Builder(this).setTitle("Choose image").setItems(arrayOf("Gallery","Camera")){_,which->
            try {
                if(which==0) {
                    val i=Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
                    startActivityForResult(i,10)
                }else {
                    val file=File(session,"camera.jpg");file.delete();file.createNewFile()
                    val uri=Uri.parse("content://$packageName.camera/${session.name}/camera.jpg")
                    val i=Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra(MediaStore.EXTRA_OUTPUT,uri)
                        clipData=ClipData.newRawUri("Camera output",uri)
                        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivityForResult(i,11)
                }
            }catch(e:Exception){error(e)}
        }.setNegativeButton("Cancel",null).show()
    }
    @Deprecated("Platform activity results are used to avoid AndroidX")
    override fun onActivityResult(request:Int,result:Int,data:Intent?) {
        super.onActivityResult(request,result,data)
        if(request==11)revokeUriPermission(Uri.parse("content://$packageName.camera/${session.name}/camera.jpg"),Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if(result!=RESULT_OK)return
        when(request) {
            10->{val uri=data?.data?:return
                setBusy(true,"Loading original image…")
                worker.execute{
                    try {
                        val file=File(session,"source")
                        contentResolver.openInputStream(uri)?.use{input->file.outputStream().use{out->
                            val buffer=ByteArray(65536);var total=0L
                            while(true){val n=input.read(buffer);if(n<0)break;total+=n;require(total<=256L*1024*1024){"Image file exceeds 256 MB"};out.write(buffer,0,n)}
                        }}?:throw IllegalStateException("Cannot open selected image")
                        ui.post{if(!isDestroyed){setBusy(false);openCrop(file)}}
                    }catch(e:Exception){ui.post{if(!isDestroyed){setBusy(false);error(e)}}}
                }
            }
            11->openCrop(File(session,"camera.jpg"))
            12->{if(File(session,"draft.jpg").isFile){selected="draft.jpg";preview()}}
        }
    }
    private fun openCrop(file:File) {
        startActivityForResult(Intent(this,CropActivity::class.java).putExtra("source",file.path).putExtra("output",File(session,"draft.jpg").path),12)
    }
    private fun save() {
        if(busy)return
        val title=titleField.text.toString();val author=authorField.text.toString()
        setBusy(true,"Saving…")
        worker.execute {
            var created:File?=null
            try {
                val cover=if(selected=="draft.jpg"){
                    File(filesDir,"covers/${newId()}.jpg").also{created=it;File(session,"draft.jpg").copyTo(it)}.name
                }else selected
                synchronized(Store){
                    val old=Store.project
                    Store.project=Project(title,author,cover)
                    try{Store.save()}catch(e:Exception){Store.project=old;throw e}
                    Store.cleanCovers()
                }
                ui.post{session.deleteRecursively();setResult(RESULT_OK);finish()}
            }catch(e:Exception){created?.delete();ui.post{if(!isDestroyed){setBusy(false);error(e)}}}
        }
    }
    private fun cancel(){if(!busy){session.deleteRecursively();finish()}}
    override fun onBackPressed(){cancel()}
}

class CropActivity:ImageActivity() {
    private lateinit var crop:CropView
    private var busy=false
    private lateinit var source:File
    private lateinit var output:File
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        source=File(intent.getStringExtra("source")?:run{finish();return})
        output=File(intent.getStringExtra("output")?:run{finish();return})
        // Only internal session paths are accepted, never arbitrary filesystem output.
        if(!source.canonicalPath.startsWith(cacheDir.canonicalPath+"/project-") || output.parentFile?.canonicalPath!=source.parentFile?.canonicalPath || output.name!="draft.jpg"){finish();return}
        setContentView(R.layout.crop);safe(findViewById(R.id.cropRoot));crop=findViewById(R.id.cropView)
        state?.getFloatArray("selection")?.takeIf{it.size==4}?.let{crop.selection.set(it[0],it[1],it[2],it[3])}
        findViewById<Button>(R.id.cropCancel).setOnClickListener{if(!busy)finish()}
        findViewById<Button>(R.id.cropOk).setOnClickListener{if(!busy && crop.bitmap!=null)export()}
        findViewById<Button>(R.id.cropOk).isEnabled=false
        worker.execute {
            try {val bitmap=Images.preview(source);ui.post{if(isDestroyed)bitmap.recycle()else{crop.bitmap=bitmap;crop.invalidate();findViewById<Button>(R.id.cropOk).isEnabled=true}}}
            catch(e:Throwable){ui.post{error(if(e is OutOfMemoryError)IllegalStateException("Not enough memory to preview this image")else e)}}
        }
    }
    override fun onSaveInstanceState(out:Bundle){out.putFloatArray("selection",floatArrayOf(crop.selection.left,crop.selection.top,crop.selection.right,crop.selection.bottom));super.onSaveInstanceState(out)}
    private fun export() {
        busy=true;crop.isEnabled=false
        findViewById<Button>(R.id.cropOk).isEnabled=false;findViewById<Button>(R.id.cropCancel).isEnabled=false
        findViewById<TextView>(R.id.cropStatus).text="Cropping original pixels and resizing…"
        val selection=RectF(crop.selection)
        worker.execute {
            val temp=File(output.parentFile,"crop-new.jpg")
            try {
                Images.crop(source,selection,temp)
                check(temp.renameTo(output)){"Cannot commit cropped image"}
                ui.post{setResult(RESULT_OK);finish()}
            }catch(e:Throwable){temp.delete();ui.post{if(!isDestroyed){busy=false;crop.isEnabled=true;findViewById<Button>(R.id.cropOk).isEnabled=true;findViewById<Button>(R.id.cropCancel).isEnabled=true;findViewById<TextView>(R.id.cropStatus).text="Drag corners to select an area."
                error(if(e is OutOfMemoryError)IllegalStateException("Not enough memory for this crop. Select a smaller region; original pixels will not be downsampled silently.")else e)}}}
        }
    }
    override fun onBackPressed(){if(!busy)super.onBackPressed()}
    override fun onDestroy(){if(!busy)crop.bitmap?.recycle();super.onDestroy()}
}
