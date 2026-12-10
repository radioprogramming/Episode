package org.episode

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

class CropView(context:Context,attrs:AttributeSet?):View(context,attrs) {
    var bitmap:Bitmap?=null
    val selection=RectF(0.05f,0.05f,0.95f,0.95f)
    private val imageRect=RectF()
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var mode=-1
    private var lastX=0f;private var lastY=0f
    private val density=resources.displayMetrics.density
    private fun bounds() {
        val b=bitmap?:return
        val scale=min(width.toFloat()/b.width,height.toFloat()/b.height)
        val w=b.width*scale;val h=b.height*scale
        imageRect.set((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2)
    }
    override fun onDraw(c:Canvas) {
        c.drawColor(Color.DKGRAY)
        val b=bitmap?:return
        bounds();paint.color=Color.WHITE;paint.style=Paint.Style.FILL
        c.drawBitmap(b,null,imageRect,paint)
        val r=RectF(imageRect.left+selection.left*imageRect.width(),imageRect.top+selection.top*imageRect.height(),imageRect.left+selection.right*imageRect.width(),imageRect.top+selection.bottom*imageRect.height())
        paint.color=0x88000000.toInt()
        c.drawRect(imageRect.left,imageRect.top,imageRect.right,r.top,paint);c.drawRect(imageRect.left,r.bottom,imageRect.right,imageRect.bottom,paint)
        c.drawRect(imageRect.left,r.top,r.left,r.bottom,paint);c.drawRect(r.right,r.top,imageRect.right,r.bottom,paint)
        paint.style=Paint.Style.STROKE;paint.strokeWidth=4*density;paint.color=Color.BLACK;c.drawRect(r,paint)
        paint.strokeWidth=density;paint.color=Color.WHITE;c.drawRect(r,paint)
        paint.style=Paint.Style.FILL
        for(p in arrayOf(PointF(r.left,r.top),PointF(r.right,r.top),PointF(r.right,r.bottom),PointF(r.left,r.bottom))) {
            paint.color=Color.BLACK;c.drawCircle(p.x,p.y,9*density,paint);paint.color=Color.WHITE;c.drawCircle(p.x,p.y,5*density,paint)
        }
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        if(bitmap==null || !isEnabled)return false
        bounds()
        val x=((e.x-imageRect.left)/imageRect.width()).coerceIn(0f,1f)
        val y=((e.y-imageRect.top)/imageRect.height()).coerceIn(0f,1f)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN->{
                val points=arrayOf(PointF(selection.left,selection.top),PointF(selection.right,selection.top),PointF(selection.right,selection.bottom),PointF(selection.left,selection.bottom))
                mode=points.indices.minByOrNull{hypot((x-points[it].x)*imageRect.width(),(y-points[it].y)*imageRect.height())}?:0
                val p=points[mode]
                if(hypot((x-p.x)*imageRect.width(),(y-p.y)*imageRect.height())>40*density)mode=if(selection.contains(x,y))4 else -1
                lastX=x;lastY=y;parent.requestDisallowInterceptTouchEvent(true);return true
            }
            MotionEvent.ACTION_MOVE->{
                val b=bitmap!!;val minX=1f/b.width;val minY=1f/b.height
                // Preview dimensions only impose a minimal touch size; mapping remains original-resolution.
                when(mode) {
                    0->{selection.left=x.coerceAtMost(selection.right-minX);selection.top=y.coerceAtMost(selection.bottom-minY)}
                    1->{selection.right=x.coerceAtLeast(selection.left+minX);selection.top=y.coerceAtMost(selection.bottom-minY)}
                    2->{selection.right=x.coerceAtLeast(selection.left+minX);selection.bottom=y.coerceAtLeast(selection.top+minY)}
                    3->{selection.left=x.coerceAtMost(selection.right-minX);selection.bottom=y.coerceAtLeast(selection.top+minY)}
                    4->{val dx=(x-lastX).coerceIn(-selection.left,1-selection.right);val dy=(y-lastY).coerceIn(-selection.top,1-selection.bottom);selection.offset(dx,dy)}
                }
                lastX=x;lastY=y;invalidate();return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{mode=-1;parent.requestDisallowInterceptTouchEvent(false);performClick();return true}
        }
        return true
    }
    override fun performClick():Boolean {super.performClick();return true}
}
