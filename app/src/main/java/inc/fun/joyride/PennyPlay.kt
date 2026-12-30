package inc.`fun`.joyride

import android.content.Context
import android.graphics.*
import android.view.*
import inc.`fun`.joyride.art.dp
import kotlin.math.*

internal class PennyPlay(context:Context):View(context) {
    private val frames=Array(60) { n -> context.assets.open("penny/Turn"+n.toString().padStart(2,'0')+".png").use { BitmapFactory.decodeStream(it)!! } }
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var xPos=0f
    private var yPos=0f
    private var vx=0f
    private var vy=0f
    private var spin=0f
    private var turn=0f
    private var touched=false
    private var dragging=false
    private var last=0L
    private var wake=0L
    private var tick=0L
    private var dx=0f
    private var dy=0f
    private var velocity:VelocityTracker?=null
    private val lens=GlassLens()
    private val radius=context.dp(69).toFloat()
    init {
        isClickable=true
        contentDescription="摸摸 Penny，拖动后松手可以把她甩出去"
    }
    override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){ xPos=w/2f;yPos=h/2f }
    override fun performClick():Boolean {
        super.performClick()
        wake=android.os.SystemClock.uptimeMillis()
        spin=75f
        vy=-radius*5
        invalidate()
        return true
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN -> {
                if(hypot(e.x-xPos,e.y-yPos)>radius*1.2) return false
                parent.requestDisallowInterceptTouchEvent(true)
                velocity=VelocityTracker.obtain()
                touched=true;dragging=false;dx=e.x-xPos;dy=e.y-yPos;vx=0f;vy=0f
            }
            MotionEvent.ACTION_MOVE -> {
                val shift=e.x-dx-xPos
                if(hypot(shift,e.y-dy-yPos)>context.dp(4)) dragging=true
                turn+=shift/radius*14
                xPos=e.x-dx;yPos=e.y-dy
            }
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_UP -> {
                touched=false
                parent.requestDisallowInterceptTouchEvent(false)
                if(e.actionMasked==MotionEvent.ACTION_UP){
                    if(!dragging) performClick() else velocity?.let {
                        it.computeCurrentVelocity(1000,radius*22)
                        vx=it.xVelocity;vy=it.yVelocity;spin=vx/radius*6
                    }
                }
                velocity?.recycle();velocity=null
            }
        }
        velocity?.addMovement(e)
        wake=android.os.SystemClock.uptimeMillis()
        invalidate()
        return true
    }
    override fun onDraw(canvas:Canvas){
        lens.draw(canvas,width,height)
        val now=android.os.SystemClock.uptimeMillis()
        if(wake==0L) wake=now
        val dt=(now-last).coerceIn(1,40)/1000f
        last=now
        val age=now-wake
        val asleep=age>20000 && !touched
        if(!touched){
            val friction=exp(-3f*dt)
            vx*=friction;vy*=friction
            xPos+=vx*dt;yPos+=vy*dt
            turn+=spin*dt;spin*=friction
            val angle=(turn+30f).mod(60f)-30f
            if(abs(spin)<8f) turn-=angle*min(1f,dt*6)
            if(age>1400){
                xPos+=(width/2f-xPos)*dt*3
                yPos+=(height/2f-yPos)*dt*3
            }
        }
        val r=minOf(radius,width/2f,height/2f)
        if(xPos !in r..width-r) vx*=-.7f
        if(yPos !in r..height-r) vy*=-.7f
        xPos=xPos.coerceIn(r,width-r);yPos=yPos.coerceIn(r,height-r)
        val bob=sin(now/550.0).toFloat()
        canvas.save()
        canvas.translate(xPos,yPos+if(touched) 0f else bob*r*.04f)
        canvas.rotate(if(asleep) -14f else (vx/r).coerceIn(-20f,20f))
        val h=r*(if(touched) .90f else if(asleep) .87f+bob*.025f else 1f)
        canvas.drawBitmap(frames[turn.roundToInt().mod(60)],null,RectF(-r,-h,r,h),p)
        val angle=turn*PI/30
        val closed=asleep || touched || now%4250 in 3950..4070
        p.color=Color.WHITE
        for(i in listOf(-1,1)){
            val facing=cos(angle)-i*.19*sin(angle)
            if(facing<.08) continue
            val x=((i*8.45*cos(angle)+27*sin(angle))*r/66).toFloat()
            val y=h*10/66
            val ew=((if(closed) 11.1 else 7.8)*min(1.0,facing)*r/132).toFloat()
            val eh=(if(closed) 2.2f else 14.5f)*h/132
            canvas.drawRoundRect(x-ew,y-eh,x+ew,y+eh,min(ew,eh),min(ew,eh),p)
        }
        p.textSize=r*.31f;p.color=Color.WHITE
        if(asleep) canvas.drawText("z Z",r*.55f,-r*.58f,p)
        else if(age<950 && tick!=0L) canvas.drawText("♥",r*.62f,-r*.55f-age*r/3000,p)
        if(age>950) tick=now
        canvas.restore()
        if(isShown && windowVisibility==VISIBLE) postInvalidateDelayed(if(touched || age<2800) 16L else 65L)
    }
}
