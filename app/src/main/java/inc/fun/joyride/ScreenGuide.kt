package inc.`fun`.joyride

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.util.Base64
import android.view.*
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.*
import inc.`fun`.joyride.skydive.*
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

/** One request per explicit tap. Only a validated tap can become a gesture. */
@android.annotation.TargetApi(34)
class ScreenGuide private constructor(private val service:SkydiveWindows, private val profile:Profile,private val task:String){
    companion object {
        private var current:ScreenGuide?=null
        fun stop(){current?.close()}
        fun start(profile:Profile,task:String):Boolean {
            stop()
            val service=SkydiveWindows.instance?:return false
            if(Build.VERSION.SDK_INT<34 || SkydiveForeground.active!=null)return false
            return runCatching {
                val guide=ScreenGuide(service,profile,task)
                current=guide
                guide.open()
                true
            }.getOrElse{stop();false}
        }
    }
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val wm=service.getSystemService(WindowManager::class.java)!!
    private val panel=LinearLayout(service).apply {
        orientation=LinearLayout.VERTICAL
        background=GradientDrawable().apply{cornerRadius=48f;setColor(0xff21212a.toInt())}
        setPadding(24,16,24,16)
    }
    private val params=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL}
    private fun label(title:String)=TextView(service).apply {
        text=title;textSize=14f;setTextColor(Color.WHITE);setPadding(12,8,12,8);maxWidth=(service.resources.displayMetrics.widthPixels*.85).toInt()
        gravity=Gravity.CENTER
    }
    private fun button(title:String,action:()->Unit)=label(title).apply {
        minHeight=(48*service.resources.displayMetrics.density).toInt()
        setTextColor(0xffd6ccff.toInt());filterTouchesWhenObscured=true
        setOnClickListener{if(current===this@ScreenGuide)action()}
    }
    private val status=label("切换到目标应用，避开隐私内容")
    private val send=button("分析当前窗口"){capture(null)}
    private val confirm=button("确认点按"){proposal?.let{capture(it)}}
    private data class Frame(val id:Int,val app:String,val bounds:Rect)
    private class Proposal(val frame:Frame,val pixels:Bitmap,val x:Int,val y:Int)
    private var proposal:Proposal?=null
    private fun open(){
        panel.addView(label(profile.mode.label+" · "+java.net.URI(profile.url).host))
        panel.addView(status)
        panel.addView(LinearLayout(service).apply{
            addView(send);addView(confirm);confirm.visibility=View.GONE
            addView(button("结束"){close()})
        })
        wm.addView(panel,params)
        scope.launch {
            repeat(180){
                delay(1000)
                if(SkydiveForeground.active!=null || service.getSystemService(android.app.KeyguardManager::class.java)!!.isKeyguardLocked){close();return@launch}
            }
            close()
        }
    }
    private fun close(){
        current=null
        scope.cancel()
        proposal=null
        runCatching{wm.removeViewImmediate(panel)}
    }
    private fun ready(message:String){
        status.text=message
        confirm.visibility=if(proposal==null)View.GONE else View.VISIBLE
        send.visibility=View.VISIBLE
    }
    private fun frame():Frame? {
        if(current!==this || SkydiveForeground.active!=null)return null
        val t=service.target()?:return null
        if(t.keyboard!=null || t.editor!=null || t.input!=null || t.app=="com.android.settings")return null
        val window=service.windows.firstOrNull{it.id==t.id && it.type==AccessibilityWindowInfo.TYPE_APPLICATION && it.isActive}?:return null
        return Frame(t.id,t.app,Rect().also{window.getBoundsInScreen(it)})
    }
    private fun capture(previous:Proposal?){
        proposal=null
        val f=frame()?:return ready("请切到普通应用，收起键盘后重试")
        if(previous!=null && f!=previous.frame)return ready("窗口已变，请重新分析")
        send.visibility=View.GONE
        confirm.visibility=View.GONE
        status.text=if(previous==null)"正在分析…" else "正在本机核对…"
        runCatching {
            service.takeScreenshotOfWindow(f.id,service.mainExecutor,object:AccessibilityService.TakeScreenshotCallback{
                override fun onFailure(errorCode:Int){ready("无法截取该窗口，请稍后再试")}
                override fun onSuccess(result:AccessibilityService.ScreenshotResult){
                    val image=result.hardwareBuffer.use{buf->
                        if(frame()!=f)return ready("窗口已变，已停止")
                        runCatching{Bitmap.wrapHardwareBuffer(buf,result.colorSpace)?.copy(Bitmap.Config.ARGB_8888,false)}.getOrNull()
                    }?:return ready("无法读取窗口")
                    if(previous!=null){
                        if(!previous.pixels.sameAs(image) || frame()!=f)return ready("画面已变，请重新分析")
                        val path=Path().apply{moveTo(previous.x.toFloat(),previous.y.toFloat())}
                        val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,80)).build()
                        ready(if(service.dispatchGesture(gesture,null,null))"已请求点按，请检查结果" else "点按失败")
                    }else analyze(f,image)
                }
            })
        }.onFailure{ready("请检查无障碍授权")}
    }
    private fun analyze(f:Frame,image:Bitmap){
        scope.launch {
            try {
                val encoded=withContext(Dispatchers.Default){
                    val scale=minOf(1.0,1568.0/maxOf(image.width,image.height))
                    val small=Bitmap.createScaledBitmap(image,(image.width*scale).toInt(),(image.height*scale).toInt(),true)
                    val bytes=ByteArrayOutputStream()
                    check(small.compress(Bitmap.CompressFormat.JPEG,85,bytes))
                    Base64.encodeToString(bytes.toByteArray(),Base64.NO_WRAP)
                }
                if(frame()!=f)return@launch ready("窗口已变，已停止")
                val reply=withContext(Dispatchers.IO){profile.ask(task,encoded)}
                if(frame()!=f)return@launch ready("窗口已变，请重新分析")
                val tap=suggestedTap(reply)
                val b=f.bounds
                if(tap==null || image.width!=b.width() || image.height!=b.height()){
                    ready("建议 · "+reply.take(180))
                }else{
                    val x=b.left+tap.first*b.width()/1000
                    val y=b.top+tap.second*b.height()/1000
                    proposal=Proposal(f,image,x,y)
                    params.gravity=Gravity.CENTER_HORIZONTAL or (if(tap.second>500) Gravity.TOP else Gravity.BOTTOM)
                    wm.updateViewLayout(panel,params)
                    ready("建议点按 · 从左 ${tap.first/10.0}%  从上 ${tap.second/10.0}%\n不确定时请手动操作")
                }
            }catch(e:CancellationException){throw e}
            catch(e:ApiFailure){ready("接口返回 ${e.status}，请检查密钥、模型与额度")}
            catch(_:Exception){ready("请求失败，请检查网络、接口地址与模型格式")}
        }
    }
}
