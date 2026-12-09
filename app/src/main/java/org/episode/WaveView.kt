package org.episode

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class WaveView(context: Context, attrs: AttributeSet?): View(context,attrs) {
    var peaks=IntArray(0)
    var position=0f
    var live=false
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
    }
}
