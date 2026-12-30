package inc.`fun`.joyride

import android.content.Context
import android.graphics.*
import android.view.View
import inc.`fun`.joyride.art.dp
import kotlin.math.*

/** The lens is static between resizes. Cache it separately from the moving character. */
internal class GlassLens {
    private var cached:Bitmap?=null
    fun draw(canvas:Canvas,w:Int,h:Int){
        val side=min(w,h)
        if(side<=0)return
        val image=cached ?: build().also {cached=it}
        val r=side/2f
        canvas.drawBitmap(image,null,RectF(w*.5f-r,h*.5f-r,w*.5f+r,h*.5f+r),filter)
    }
    private val filter=Paint(Paint.FILTER_BITMAP_FLAG)
    private fun build():Bitmap {
        val b=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
        val c=Canvas(b)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        c.translate(360f,360f)
        fun glow(x:Float,y:Float,r:Float,color:Int){
            p.shader=RadialGradient(x,y,r,color,color and 0xffffff,Shader.TileMode.CLAMP)
            c.drawCircle(x,y,r,p)
        }
        glow(-40f,-22f,357f,0x695962f2)
        glow(-102f,48f,234f,0x58ff7998)
        glow(92f,42f,233f,0x643a98ee)
        val hues=intArrayOf(0xff7ad5ff.toInt(),0xff6770f6.toInt(),0xffffc991.toInt(),0xfff682b8.toInt(),
            0xffbb88ff.toInt(),0xfffee5ba.toInt(),0xff62bfff.toInt(),0xff7ad5ff.toInt())
        val prism=SweepGradient(0f,0f,hues,null)
        fun ring(r:Float,stroke:Float,blur:Float,alpha:Int){
            p.style=Paint.Style.STROKE;p.strokeWidth=stroke;p.shader=prism;p.alpha=alpha
            p.maskFilter=if(blur>0) BlurMaskFilter(blur,BlurMaskFilter.Blur.NORMAL) else null
            c.drawCircle(0f,0f,r,p)
        }
        ring(251f,28f,40f,135)
        ring(251f,6f,10f,200)
        ring(254f,2.5f,0f,250)
        c.save()
        c.clipPath(Path().apply{addCircle(0f,0f,253f,Path.Direction.CW)})
        p.style=Paint.Style.FILL;p.alpha=255
        p.shader=RadialGradient(0f,0f,255f,intArrayOf(0xff151523.toInt(),0xed151323.toInt(),0x9909081a.toInt(),0x08ffffff,0x77e1ecff),
            floatArrayOf(0f,.54f,.79f,.97f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(0f,0f,254f,p)
        c.save();c.translate(-9f,42f)
        ring(247f,36f,24f,116)
        ring(237f,6f,7f,96)
        c.restore()
        p.style=Paint.Style.FILL;p.maskFilter=null;p.alpha=255
        glow(0f,284f,118f,0xe6fff4df.toInt())
        glow(-176f,-184f,92f,0xb4ffeafa.toInt())
        p.shader=null;p.color=0xafffffff.toInt();p.style=Paint.Style.STROKE;p.strokeCap=Paint.Cap.ROUND
        p.strokeWidth=4f;c.drawArc(-245f,-245f,245f,245f,219f,30f,false,p)
        p.strokeWidth=2f;c.drawArc(-251f,-251f,251f,251f,45f,56f,false,p)
        c.restore()
        return b
    }
}

internal class HouseDial(context:Context,private val number:Int,private val part:Float,
    private val index:Int,private val active:Boolean):View(context){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap=Paint.Cap.ROUND }
    private val hues=listOf(0xffffb487,0xffddabff,0xff82e5dc)
    private val hue=hues[index].toInt()
    override fun onMeasure(w:Int,h:Int)=setMeasuredDimension(MeasureSpec.getSize(w),context.dp(78))
    override fun onDraw(c:Canvas){
        c.save();c.translate(width*.5f,height*.5f)
        val scale=minOf(width,height)/80f;c.scale(scale,scale)
        val p=paint
        p.style=Paint.Style.FILL;p.color=if(active) 0x22ffffff else 0x0cffffff
        c.drawCircle(0f,0f,39f,p)
        val sweep=part.coerceIn(0f,1f)*280f
        p.style=Paint.Style.STROKE;p.strokeWidth=4f;p.color=0xff414149.toInt()
        if(index!=1)c.drawArc(-32f,-32f,32f,32f,130f,280f,false,p)
        fun dot(a:Float,r:Float,size:Float){
            val t=a*PI/180
            c.drawCircle(cos(t).toFloat()*r,sin(t).toFloat()*r,size,p)
        }
        if(index==1){
            p.style=Paint.Style.FILL
            for(i in 0..28){p.color=if(i*10<=sweep) hue else 0xff55515e.toInt();dot(130f+i*10,32f,1.8f)}
        }else{
            p.color=hue
            if(sweep>0f)c.drawArc(-32f,-32f,32f,32f,130f,sweep,false,p)
            p.style=Paint.Style.FILL;dot(130f+sweep,32f,3.2f)
        }
        p.color=Color.WHITE;p.textSize=24f;p.textAlign=Paint.Align.CENTER
        c.drawText(number.toString(),0f,6f,p)
        p.color=hue;p.style=Paint.Style.STROKE;p.strokeWidth=2f
        c.translate(0f,26f)
        when(index){
            0 -> {c.drawLine(-6f,0f,-2f,4f,p);c.drawLine(-2f,4f,6f,-5f,p)}
            1 -> {c.drawLine(-5f,0f,5f,0f,p);c.drawLine(0f,-6f,0f,6f,p);p.strokeWidth=1f;c.drawLine(-3f,-3f,3f,3f,p);c.drawLine(-3f,3f,3f,-3f,p)}
            else -> {c.drawCircle(0f,0f,6f,p);c.drawLine(0f,-3f,0f,0f,p);c.drawLine(0f,0f,3f,1f,p)}
        }
        c.restore()
    }
}
