package org.episode

import android.graphics.*
import android.media.ExifInterface
import java.io.File
import kotlin.math.*

object Images {
    data class Info(val width: Int, val height: Int, val orientation: Int)
    fun info(file: File): Info {
        val o=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(file.path,o)
        require(o.outWidth>0 && o.outHeight>0) { "Unsupported or damaged image" }
        val orientation=try { ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION,1) } catch(_:Exception) {1}
        return Info(o.outWidth,o.outHeight,orientation)
    }
    /** Maps original pixel coordinates to upright coordinates, including EXIF mirrors. */
    fun matrix(w:Int,h:Int,orientation:Int): Matrix {
        val v=when(orientation) {
            2 -> floatArrayOf(-1f,0f,0f,0f,1f,0f,0f,0f,1f)
            3 -> floatArrayOf(-1f,0f,0f,0f,-1f,0f,0f,0f,1f)
            4 -> floatArrayOf(1f,0f,0f,0f,-1f,0f,0f,0f,1f)
            5 -> floatArrayOf(0f,1f,0f,1f,0f,0f,0f,0f,1f)
            6 -> floatArrayOf(0f,-1f,0f,1f,0f,0f,0f,0f,1f)
            7 -> floatArrayOf(0f,-1f,0f,-1f,0f,0f,0f,0f,1f)
            8 -> floatArrayOf(0f,1f,0f,-1f,0f,0f,0f,0f,1f)
            else -> floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f)
        }
        return Matrix().apply {
            setValues(v)
            val bounds=RectF(0f,0f,w.toFloat(),h.toFloat());mapRect(bounds)
            postTranslate(-bounds.left,-bounds.top)
        }
    }
    private fun upright(b:Bitmap,orientation:Int):Bitmap {
        val result=Bitmap.createBitmap(b,0,0,b.width,b.height,matrix(b.width,b.height,orientation),true)
        if(result!==b)b.recycle()
        return result
    }
    fun preview(file:File):Bitmap {
        val info=info(file)
        var sample=1
        while(max(info.width,info.height)/sample>1600) sample*=2
        val b=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply{inSampleSize=sample;inPreferredConfig=Bitmap.Config.ARGB_8888})?:error("Cannot decode image")
        return upright(b,info.orientation)
    }
    /** Selection is normalized in upright coordinates; region decoding always uses source pixels. */
    @Suppress("DEPRECATION")
    fun crop(file:File,selection:RectF,target:File) {
        val info=info(file)
        val transform=matrix(info.width,info.height,info.orientation)
        val full=RectF(0f,0f,info.width.toFloat(),info.height.toFloat());transform.mapRect(full)
        val r=RectF(selection.left*full.width(),selection.top*full.height(),selection.right*full.width(),selection.bottom*full.height())
        val inverse=Matrix();check(transform.invert(inverse));inverse.mapRect(r)
        val region=Rect(floor(r.left.toDouble()).toInt().coerceIn(0,info.width-1),floor(r.top.toDouble()).toInt().coerceIn(0,info.height-1),ceil(r.right.toDouble()).toInt().coerceIn(1,info.width),ceil(r.bottom.toDouble()).toInt().coerceIn(1,info.height))
        val decoder=BitmapRegionDecoder.newInstance(file.path,false)?:error("Region decoding not supported for this image")
        val original=try { decoder.decodeRegion(region,BitmapFactory.Options().apply{inSampleSize=1;inPreferredConfig=Bitmap.Config.ARGB_8888})?:error("Cannot decode selected region") } finally {decoder.recycle()}
        val oriented=upright(original,info.orientation)
        try {
            val scaled=if(max(oriented.width,oriented.height)>800) lanczos(oriented,800) else oriented
            try { target.outputStream().use{check(scaled.compress(Bitmap.CompressFormat.JPEG,94,it)){"Cannot save cover"}} }
            finally {if(scaled!==oriented)scaled.recycle()}
        } finally {oriented.recycle()}
    }
    private data class Weights(val indices:IntArray,val values:FloatArray)
    private fun weights(src:Int,dst:Int):Array<Weights> {
        val scale=src.toDouble()/dst
        val support=3*max(1.0,scale)
        fun kernel(x:Double):Double {val t=abs(x);if(t<1e-9)return 1.0;if(t>=3)return 0.0;return sin(PI*t)*sin(PI*t/3)/(PI*PI*t*t/3)}
        return Array(dst){i->
            val center=(i+0.5)*scale-0.5
            val start=max(0,ceil(center-support).toInt());val end=min(src-1,floor(center+support).toInt())
            val values=FloatArray(end-start+1){kernel((start+it-center)/max(1.0,scale)).toFloat()}
            val sum=values.sum();for(j in values.indices)values[j]/=sum
            Weights(IntArray(values.size){start+it},values)
        }
    }
    /** Separable, antialiased Lanczos-3; only the vertical filter's active rows are cached. */
    private fun lanczos(src:Bitmap,maxSide:Int):Bitmap {
        val ratio=maxSide.toDouble()/max(src.width,src.height)
        val w=max(1,(src.width*ratio).roundToInt());val h=max(1,(src.height*ratio).roundToInt())
        val wx=weights(src.width,w);val wy=weights(src.height,h)
        val cache=HashMap<Int,FloatArray>();val raw=IntArray(src.width);val output=IntArray(w)
        val result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        for(y in 0 until h) {
            val ys=wy[y];val needed=ys.indices.toSet();cache.keys.retainAll(needed)
            for(sy in ys.indices)if(!cache.containsKey(sy)) {
                src.getPixels(raw,0,src.width,0,sy,src.width,1)
                val row=FloatArray(w*3)
                for(x in 0 until w) {
                    val xs=wx[x]
                    for(k in xs.indices.indices) {
                        val c=raw[xs.indices[k]];val a=Color.alpha(c)/255f;val weight=xs.values[k]
                        row[x*3]+=(Color.red(c)*a+255*(1-a))*weight
                        row[x*3+1]+=(Color.green(c)*a+255*(1-a))*weight
                        row[x*3+2]+=(Color.blue(c)*a+255*(1-a))*weight
                    }
                };cache[sy]=row
            }
            for(x in 0 until w) {
                var r=0f;var g=0f;var b=0f
                for(k in ys.indices.indices){val row=cache.getValue(ys.indices[k]);val a=ys.values[k];r+=row[x*3]*a;g+=row[x*3+1]*a;b+=row[x*3+2]*a}
                output[x]=Color.rgb(r.roundToInt().coerceIn(0,255),g.roundToInt().coerceIn(0,255),b.roundToInt().coerceIn(0,255))
            }
            result.setPixels(output,0,w,0,y,w,1)
        }
        return result
    }
}
