package org.episode

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.MotionEvent
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class WaveView(context: Context, attrs: AttributeSet?): View(context,attrs) {
    var peaks=IntArray(0)
    var position=0f
    var live=false
    var onReorder: (() -> Boolean)? = null
        set(value) {
            field=value
            contentDescription=if(value==null) "Playback position. Touch or drag to seek." else "Playback position. Drag horizontally to seek. Hold still to reorder."
        }
    private val intent=HoldIntent(ViewConfiguration.get(context).scaledTouchSlop.toFloat())
    private val hold=Runnable {
        if(isScrubbing && onReorder!=null && intent.hold() && onReorder?.invoke()==true) endGesture()
    }
    var onSeek: ((Float) -> Unit)? = null
    var canSeek: (() -> Boolean)? = null
    var onScrubState: ((Boolean) -> Unit)? = null
    var isScrubbing = false
        private set
    init { isFocusable = true; contentDescription = "Playback position. Drag horizontally to seek. Hold still to reorder episodes." }
    private fun allowed() = !live && onSeek != null && canSeek?.invoke() != false
    private fun seek(x: Float) {
        position = SeekRequests.normalized(x / width.coerceAtLeast(1))
        invalidate()
        onSeek?.invoke(position)
    }
    private fun endGesture() {
        if(!isScrubbing) return
        removeCallbacks(hold)
        isScrubbing = false; isPressed = false
        parent?.requestDisallowInterceptTouchEvent(false)
        onScrubState?.invoke(false)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if(!allowed()) return false
                isScrubbing = true; isPressed = true
                parent?.requestDisallowInterceptTouchEvent(true)
                onScrubState?.invoke(true)
                intent.begin(event.x,event.y)
                if(onReorder!=null)postDelayed(hold,ViewConfiguration.getLongPressTimeout().toLong())
                else seek(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if(!isScrubbing) return false
                when(intent.move(event.x,event.y)) {
                    HoldIntent.Mode.SCROLL -> { endGesture(); return false }
                    HoldIntent.Mode.SCRUB -> removeCallbacks(hold)
                    else -> Unit
                }
                if(intent.mode==HoldIntent.Mode.SCRUB || onReorder==null)seek(event.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if(!isScrubbing) return false
                seek(event.x); endGesture(); performClick(); return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if(!isScrubbing) return false
                endGesture(); return true
            }
        }
        return isScrubbing
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDetachedFromWindow() { endGesture(); super.onDetachedFromWindow() }
    override fun onKeyDown(keyCode: Int,event: KeyEvent): Boolean {
        if(allowed() && (keyCode==KeyEvent.KEYCODE_DPAD_LEFT || keyCode==KeyEvent.KEYCODE_DPAD_RIGHT)) {
            seek((position + if(keyCode==KeyEvent.KEYCODE_DPAD_LEFT) -0.05f else 0.05f)*width)
            return true
        }
        return super.onKeyDown(keyCode,event)
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        if(allowed()) {
            info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT,0f,100f,position*100)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
    }
    override fun performAccessibilityAction(action: Int,args: Bundle?): Boolean {
        if(allowed()) {
            val fraction = when(action) {
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id -> (args?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE) ?: return false)/100f
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> position+0.05f
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> position-0.05f
                else -> return super.performAccessibilityAction(action,args)
            }
            seek(fraction*width); return true
        }
        return super.performAccessibilityAction(action,args)
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND}
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val step=5*resources.displayMetrics.density
        val count=max(1,(width/step).toInt());paint.strokeWidth=2*resources.displayMetrics.density
        for(i in 0 until count) {
            var v=0
            if(peaks.isNotEmpty()) {
                val from=i*peaks.size/count;val to=max(from+1,(i+1)*peaks.size/count)
                for(j in from until min(to,peaks.size))v=max(v,peaks[j])
            }
            val a=max(0.04f,sqrt(v/32768f))*height*0.46f
            paint.color=if(live) 0xFFD92232.toInt() else if(i.toFloat()/count<position) 0xFF234E8F.toInt() else 0xFF83A2DA.toInt()
            val x=i*step+step/2;c.drawLine(x,height/2f-a,x,height/2f+a,paint)
        }
        if(width>0 && !live && (position>0f || isScrubbing)) {
            paint.color=0xFF234E8F.toInt()
            paint.strokeWidth=resources.displayMetrics.density
            val x=(position*width).coerceIn(0f,width.toFloat())
            c.drawLine(x,0f,x,height.toFloat(),paint)
        }
    }
}
