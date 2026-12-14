package org.episode

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Portable, bounded filename components; metadata itself is never changed. */
object RecordingName {
    private val cyr = arrayOf("a","b","v","g","d","e","yo","zh","z","i","y","k","l","m","n","o","p","r","s","t","u","f","h","ts","ch","sh","shch","","y","","e","yu","ya")
    fun component(value: String, fallback: String): String {
        val out=StringBuilder()
        for(c in value.trim()) {
            val lower=c.lowercaseChar()
            val s=when {
                lower in 'а'..'я' -> cyr[lower-'а']
                lower=='ё' -> "yo"
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' -> c.toString()
                else -> "-"
            }
            val mapped=if(c.isUpperCase() && s.isNotEmpty()) s.replaceFirstChar{it.uppercaseChar()} else s
            if(out.length+mapped.length>70)break
            out.append(mapped)
        }
        return out.toString().replace(Regex("-+"),"-").trim('-').ifEmpty{fallback}
    }
    fun base(project: Project, time: Long) = component(project.author,"Unknown")+"-"+component(project.title,"Untitled")+"-"+SimpleDateFormat("yyyy-MM-dd--HH-mm",Locale.US).format(Date(time))
}
