package inc.`fun`.joyride

import android.Manifest
import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.view.*
import android.view.ViewGroup.LayoutParams.*
import android.widget.*
import inc.`fun`.joyride.art.dp
import inc.`fun`.joyride.skydive.SkydiveForeground
import java.time.*
import java.time.format.DateTimeFormatter
import inc.`fun`.joyride.R.color

class HouseActivity:HouseHost() {
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if(SkydiveForeground.active!=null){finish();return}
        val scroll=ScrollView(this).apply {
            isFillViewport=true
            setOnApplyWindowInsetsListener { v,i ->
                val safe=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);i
            }
        }
        if(state==null && intent.action!=Intent.ACTION_SEND) section=intent.getIntExtra("section",0).coerceIn(0,2)
        scroll.addView(createHouse(scroll),MATCH_PARENT,WRAP_CONTENT)
        setContentView(scroll)
        if(intent.action==Intent.ACTION_SEND && state==null) {
            val body=runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.take(6000) }.getOrNull()
            if(!body.isNullOrBlank()) editor(body) else Toast.makeText(this,"请分享文字或网页链接。",Toast.LENGTH_LONG).show()
        }
    }
    override fun onResume(){
        super.onResume()
        if(isFinishing) return
        if(SkydiveForeground.active!=null){finish();return}
        updateHouse()
    }
}

abstract class HouseHost:androidx.activity.ComponentActivity() {
    private val store by lazy { HouseStore(this) }
    private val ink by lazy { getColor(color.text_primary) }
    private val muted by lazy { getColor(color.text_secondary) }
    private val pink by lazy { getColor(color.action_start) }
    private val blue by lazy { getColor(color.accent) }
    private val date=DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")
    private lateinit var list:LinearLayout
    private lateinit var tabs:LinearLayout
    private lateinit var scroll:ScrollView
    protected var section=0
    private fun column()=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    private fun row()=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
    private fun bg(c:Int,r:Int=18)=GradientDrawable().apply { cornerRadius=dp(r).toFloat();setColor(c) }
    private fun text(s:String,size:Int=15,tint:Int=ink,bold:Boolean=false)=TextView(this).apply {
        text=s;textSize=size.toFloat();setTextColor(tint)
        if(bold) typeface=Typeface.DEFAULT_BOLD
        setLineSpacing(dp(3).toFloat(),1f)
        setPadding(0,dp(4),0,dp(4))
    }
    private fun action(s:String,primary:Boolean=false,click:()->Unit)=text(s,15,if(primary)getColor(color.on_action) else blue,true).apply {
        gravity=Gravity.CENTER;minHeight=dp(48);setPadding(dp(9),0,dp(9),0)
        val base=if(primary) GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xffffc2e1.toInt(),0xffd5caff.toInt(),0xffade3ff.toInt())).apply{cornerRadius=dp(25).toFloat()} else null
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x35ffffff),base,bg(Color.WHITE,24))
        isFocusable=true;filterTouchesWhenObscured=true
        accessibilityDelegate=object:View.AccessibilityDelegate(){
            override fun onInitializeAccessibilityNodeInfo(host:View,info:android.view.accessibility.AccessibilityNodeInfo){
                super.onInitializeAccessibilityNodeInfo(host,info);info.className=Button::class.java.name
            }
        }
        setOnClickListener { click() }
    }
    private fun LinearLayout.wide(v:View){addView(v,LinearLayout.LayoutParams(0,WRAP_CONTENT,1f))}
    private fun card()=column().also {
        it.setPadding(dp(16),dp(12),dp(16),dp(8));it.background=bg(getColor(color.surface),24)
        list.addView(it,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply { topMargin=dp(12) })
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    protected fun sheet(title:String,body:LinearLayout,ok:String?=null,submit:()->Boolean={true}):Dialog {
        val dialog=Dialog(this,android.R.style.Theme_Material_Dialog_NoActionBar)
        val panel=column().apply {
            setPadding(dp(20),dp(12),dp(20),dp(24))
            background=bg(0xff1c1c23.toInt(),28)
            addView(View(context).apply {background=bg(0xff62626b.toInt())},
                LinearLayout.LayoutParams(dp(36),dp(4)).apply { gravity=Gravity.CENTER_HORIZONTAL;bottomMargin=dp(12) })
            addView(row().apply {
                wide(text(title,21,ink,true))
                addView(action("×"){dialog.dismiss()}.apply {
                    contentDescription="关闭";textSize=23f;setTextColor(ink);background=bg(0xff34343d.toInt(),24)
                },dp(48),dp(48))
            })
            addView(body,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply {topMargin=dp(14)})
            if(ok!=null) addView(action(ok,true){if(submit())dialog.dismiss()},
                LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply {topMargin=dp(14)})
        }
        val wrap=ScrollView(this).apply {
            addView(panel,MATCH_PARENT,WRAP_CONTENT)
            setOnApplyWindowInsetsListener { v,i ->
                val pad=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                val side=maxOf(dp(10),(resources.displayMetrics.widthPixels-dp(530))/2)
                v.setPadding(side,pad.top,side,pad.bottom+dp(10));i
            }
        }
        dialog.setContentView(wrap)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_SECURE or WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.62f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.setCanceledOnTouchOutside(true)
        sheets.add(dialog)
        dialog.setOnDismissListener { sheets.remove(dialog) }
        dialog.show()
        dialog.window?.setLayout(MATCH_PARENT,WRAP_CONTENT)
        return dialog
    }
    private val sheets=mutableSetOf<Dialog>()
    protected fun closeSheets(){sheets.toList().forEach{it.dismiss()};sheets.clear()}
    override fun onDestroy(){closeSheets();super.onDestroy()}
    private var choicesDialog:Dialog?=null
    protected fun dismissChoices(){choicesDialog?.dismiss();choicesDialog=null}
    protected fun pick(title:String,items:List<String>,current:Int=-1,select:(Int)->Unit){
        val body=column()
        lateinit var chooser:Dialog
        items.forEachIndexed { i,item ->
            body.addView(action(if(i==current) "✓  $item" else item,i==current){chooser.dismiss();select(i)})
        }
        chooser=sheet(title,body)
        choicesDialog=chooser
    }
    protected fun confirm(title:String,detail:String,ok:String,yes:()->Unit){
        sheet(title,column().apply {addView(text(detail,16,muted))},ok){yes();true}
    }
    protected val ai by lazy { AiPrefs(this) }
    protected fun selectAI(refresh:()->Unit){
        ScreenGuide.stop()
        pick("AI 模式",AiMode.entries.map{if(it==AiMode.CHAT)it.label+" · 实时语音" else "自定义 · "+it.label},ai.mode.ordinal){i->
            val m=AiMode.entries[i]
            if(m==AiMode.CHAT){ ai.chat();refresh();return@pick }
            val old=ai.read(m)
            val form=column()
            fun field(title:String,value:String="",password:Boolean=false):EditText {
                form.addView(text(title,14,muted))
                return EditText(this).apply {
                    isSingleLine=true
                    inputType=android.text.InputType.TYPE_CLASS_TEXT or (if(password) android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD else android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
                    isSaveEnabled=false
                    importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                    imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    setText(value);textSize=15f;setTextColor(ink);setHintTextColor(muted)
                    background=bg(0xff303039.toInt(),14);setPadding(dp(12),dp(12),dp(12),dp(12))
                    form.addView(this,MATCH_PARENT,WRAP_CONTENT)
                }
            }
            val url=field("API 地址 · HTTPS",old?.address?:m.base)
            val model=field("模型名称",old?.model?:m.model)
            val key=field("API 密钥",password=true).apply {hint=if(old==null)"请输入密钥" else "已加密保存 · 留空沿用"}
            form.addView(text("仅使用可信接口。更改地址需重新填写密钥。按次发送窗口截图和任务，服务商可能收费。",13,muted))
            lateinit var dialog:Dialog
            form.addView(action("恢复默认地址和模型"){url.setText(m.base);model.setText(m.model);key.setText("")})
            if(old!=null)form.addView(action("清除这组配置"){
                confirm("清除配置","删除本机保存的 ${m.label} 地址、模型和密钥。","清除"){
                    ai.clear(m);dialog.dismiss();refresh()
                }
            })
            dialog=sheet(m.label,form,"保存并切换"){
                val address=url.text.toString().trim()
                val dest=runCatching{endpoint(address)}.getOrNull()
                val secret=key.text.toString().trim().ifEmpty{old?.takeIf{it.url==dest}?.secret.orEmpty()}
                when {
                    dest==null -> {toast("请填写 HTTPS 地址，不含账号、查询参数或片段。");false}
                    secret.isBlank() -> {toast("请为此地址填写密钥。");false}
                    else -> runCatching {
                        ai.save(Profile(m,address,model.text.toString().trim(),secret))
                        key.setText("");refresh();true
                    }.getOrElse{toast("保存失败，请检查模型、密钥和设备安全设置。");false}
                }
            }
        }
    }

    protected fun customTask(refresh:()->Unit){
        ScreenGuide.stop()
        val profile=ai.read(ai.mode)?:return selectAI(refresh)
        if(android.os.Build.VERSION.SDK_INT<34)return toast("单窗口分析需要 Android 14 或更新版本。")
        if(inc.`fun`.joyride.skydive.SkydiveWindows.instance==null){
            confirm("开启无障碍控制","用于截取选定应用窗口和执行你确认的点击。请在系统中开启 Penny Ride，再返回这里。","去设置"){
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            return
        }
        val task=EditText(this).apply {
            hint="例如，在哪里修改字体大小？";setTextColor(ink);setHintTextColor(muted);isSaveEnabled=false
            filters=arrayOf(InputFilter.LengthFilter(1500))
        }
        sheet(profile.mode.label,column().apply {
            addView(task)
            addView(text("模型  ${profile.model}\n接收方  ${profile.url}\n\n切到目标应用后，每点一次「分析当前窗口」会发送任务和一张窗口截图。请避开账号、支付和私密内容。仅在你确认后点按。",14,muted))
        },"打开悬浮助手"){
            val goal=task.text.toString().trim()
            if(goal.isEmpty()){toast("先写下想做的事。");false}
            else if(!ScreenGuide.start(profile,goal)){toast("无法打开，请检查无障碍服务并结束语音会话。");false}
            else true
        }
    }
    private var voiceStatus:TextView?=null
    override fun onCreate(state:Bundle?){super.onCreate(state);section=state?.getInt("tab")?:0}
    protected fun createHouse(host:ScrollView,voice:(()->Unit)?=null,settings:((View)->Unit)?=null):LinearLayout{
        scroll=host
        val root=column().apply {setPadding(dp(18),dp(10),dp(18),dp(22))}
        root.addView(row().apply {
            addView(action(if(settings==null)"‹" else "•••"){}.apply {
                setOnClickListener { if(settings!=null)settings(it) else finish() }
                contentDescription=if(settings==null)"返回" else "更多选项"
                textSize=if(settings==null)26f else 14f;setTextColor(ink);background=bg(0xff26262d.toInt(),28)
            },dp(48),dp(48))
            wide(text("Penny 小屋",18,ink,true).apply {gravity=Gravity.CENTER})
            addView(action("＋"){editor("")}.apply {
                contentDescription="记一笔";textSize=22f;setTextColor(getColor(color.canvas));background=bg(ink,28)
            },dp(48),dp(48))
        })
        root.addView(PennyPlay(this),MATCH_PARENT,dp(210))
        if(voice!=null){
            root.addView(action(if(ai.mode==AiMode.CHAT)"开始语音" else ai.mode.label+" · 开始任务",true,voice).apply {
                if(settings!=null) setOnLongClickListener {settings(it);true}
                if(ai.mode==AiMode.CHAT)setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.voice_wave,0,0,0)
                compoundDrawablePadding=dp(9)
                setPadding(dp(26),0,dp(26),0)
            },LinearLayout.LayoutParams(WRAP_CONTENT,dp(50)).apply {gravity=Gravity.CENTER_HORIZONTAL})
            voiceStatus=text("",13,muted).apply{gravity=Gravity.CENTER}
            root.addView(voiceStatus)
        }
        tabs=row().apply { setPadding(0,dp(12),0,dp(16)) }
        root.addView(tabs)
        list=column();root.addView(list)
        return root
    }
    override fun onSaveInstanceState(out:Bundle){out.putInt("tab",section);super.onSaveInstanceState(out)}
    protected fun updateHouse(message:String="",widget:(()->Unit)?=null){
        if(!::list.isInitialized)return
        voiceStatus?.apply {
            text=if(widget!=null) getString(R.string.add_widget) else message
            visibility=if(text.isEmpty())View.GONE else View.VISIBLE
            setOnClickListener(if(widget==null)null else View.OnClickListener { widget() })
            isClickable=widget!=null
            minimumHeight=if(widget!=null)dp(48) else 0
        }
        store.fire()
        render()
    }
    private fun render(){
        tabs.removeAllViews();list.removeAllViews()
        val all=store.notes
        val tasks=all.filter{it.type!=0}
        val ideas=all.filter{it.type==0}
        val bells=store.labels.indices.count(store::enabled)
        val numbers=listOf(tasks.count{!it.done}, ideas.size, bells)
        val progress=listOf(tasks.count{it.done}.toFloat()/maxOf(1,tasks.size),
            ideas.count{it.star}.toFloat()/maxOf(1,ideas.size),bells/3f)
        listOf("记事","灵感","日常").forEachIndexed { i,s ->
            val selected=i==section
            val tab=column().apply {
                isSelected=selected;isFocusable=true
                contentDescription=listOf("记事，待完成","灵感，已收集","日常，已开启")[i]+numbers[i]+" 项"
                addView(HouseDial(this@HouseHost,numbers[i],progress[i],i,selected),MATCH_PARENT,dp(78))
                addView(text(s,14,if(selected) ink else muted,selected).apply{gravity=Gravity.CENTER})
                setOnClickListener {section=i;render();scroll.scrollTo(0,0)}
            }
            tabs.wide(tab)
        }
        if(!store.allowed() && (store.labels.indices.any(store::enabled) || store.notes.any{it.alarm>System.currentTimeMillis()})){
            list.addView(action("通知未开启 · 去设置"){startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))})
        }
        if(section==2) {daily();return}
        val notes=if(section==0) tasks else ideas
        list.addView(row().apply {
            wide(text(if(section==0)"我的安排" else "灵感收藏",22,ink,true))
            if(section==1) addView(action("偏好"){confirm("推荐偏好","收藏会提高同主题的推荐顺序，擦掉会降低。用 #标签 自定义主题。重置只清空主题分数，保留笔记和收藏。","重置偏好"){store.forget();render()}})
            else addView(text("待完成  "+numbers[0],14,muted))
        })
        if(notes.isEmpty()) {
            card().apply {
                addView(text(if(section==0)"还没有安排" else "收下第一条灵感",17,pink,true))
                addView(text(if(section==0)"写下「明天下午 3 点开会」，再核对提醒时间。也可以从其他应用分享文字到 Penny 小屋。" else "在浏览器点「分享」，选择 Penny 小屋。保存带链接的内容，就能回到原网页。",15,muted))
            }
        }
        if(section==1) {
            val suggestions=notes.filter { !it.star && store.weight(it)>0 }.sortedByDescending {store.weight(it)}
            if(suggestions.isNotEmpty()) {
                val n=suggestions.first()
                list.addView(action("猜你喜欢 · "+n.topic+"  ›  "+n.body.take(24)){editor(n.body,n)})
            }
        }
        val ordered=if(section==0) notes.sortedWith(compareBy<Scrap>{it.done}.thenBy { if(it.due==0L) Long.MAX_VALUE else it.due })
            else notes.sortedByDescending { HouseLogic.score(it.star,store.weight(it)) }
        ordered.forEachIndexed { index,n ->
            val colors=when(n.type){
                0->intArrayOf(0xffd2beff.toInt(),0xffffc8df.toInt())
                1->intArrayOf(0xffa4d6ff.toInt(),0xffc8c3ff.toInt())
                2->intArrayOf(0xffb8efdf.toInt(),0xffdff2b6.toInt())
                else->intArrayOf(0xffffd298.toInt(),0xffffb6ad.toInt())
            }
            val featured=index==0 && !n.done
            val fg=if(featured) 0xff191923.toInt() else ink
            val dim=if(featured) 0xff414155.toInt() else muted
            card().apply {
                if(featured) background=GradientDrawable(GradientDrawable.Orientation.TL_BR,colors).apply{cornerRadius=dp(24).toFloat()}
                setPadding(dp(19),dp(8),dp(12),dp(16))
                addView(row().apply {
                    val kind=HouseLogic.kinds[n.type]
                    wide(text(if(n.topic==kind) kind else "$kind  ·  ${n.topic}",14,dim,true))
                    addView(action(if(n.star)"★" else "☆"){store.save(n.copy(star=!n.star),n);render()}.apply {
                        setTextColor(fg);textSize=21f;contentDescription=if(n.star)"取消收藏" else "收藏"
                    },dp(48),dp(48))
                    addView(action("•••"){vMenu(n)}.apply{setTextColor(fg);contentDescription="更多操作"},dp(48),dp(48))
                })
                addView(text(n.body,if(featured) 20 else 17,fg,true).apply {
                    maxLines=3;ellipsize=android.text.TextUtils.TruncateAt.END
                    if(n.done) paintFlags=paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    setOnClickListener { maxLines=if(maxLines==3) Int.MAX_VALUE else 3 }
                })
                if(n.due>0 || n.done) addView(text((if(n.due>0) date.format(n.due.wallTime())+"  ·  " else "")+when {
                    n.done -> "已完成"
                    n.due<System.currentTimeMillis() -> "已过期"
                    n.lead<0 -> "不提醒"
                    n.lead==0 -> "准时提醒"
                    else -> "提前 ${n.lead} 分钟"
                },14,dim))
                HouseLogic.link(n.body)?.let { link ->
                    addView(action("返回原网页  ↗"){confirm("打开外部网页？",link,"打开"){
                        try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)) }
                        catch(_:ActivityNotFoundException){toast("找不到可用的浏览器。")}
                    }}.apply{setTextColor(fg)})
                }
            }
        }
        list.addView(text("小屋内容仅保存在本机 · 本应用与 OpenAI 无隶属关系",12,muted).apply { gravity=Gravity.CENTER })
    }
    private fun vMenu(n:Scrap){
        val actions=mutableListOf("编辑","擦掉")
        if(n.type!=0)actions.add(0,if(n.done)"恢复待办" else "标记完成")
        pick("这条记录",actions){i->
            when(actions[i]){
                "编辑"->editor(n.body,n)
                "擦掉"->confirm("擦掉这条记录？","相关提醒也会取消。","擦掉"){store.save(n,n,true);render()}
                else->{store.save(n.copy(done=!n.done),n);render()}
            }
        }
    }
    private fun permission(){
        if(!store.allowed()) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),41)
    }
    override fun onRequestPermissionsResult(code:Int,names:Array<String>,grants:IntArray){
        super.onRequestPermissionsResult(code,names,grants)
        if(code==41 && ::list.isInitialized) {store.fire();render()}
    }
    private fun daily(){
        list.addView(text("日常提醒",22,ink,true))
        list.addView(text("喝水和走动只在 08:00 至 22:00 提醒。系统省电时，通知可能延后。",14,muted))
        store.labels.forEachIndexed { i,label ->
            val v=store.value(i)
            val tint=listOf(0xff9ddaff.toInt(),0xffbbecb2.toInt(),0xffdac2ff.toInt())[i]
            card().apply {
                background=GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf((tint and 0xffffff) or 0x45000000,0xff202026.toInt())).apply{cornerRadius=dp(24).toFloat()}
            }.addView(row().apply {
                wide(column().apply {
                    addView(text(label,17,tint,true))
                    addView(action(if(i==2) "每天 %02d:%02d".format(v/60,v%60) else "每 $v 分钟"){
                        fun update(n:Int){store.set(i,store.enabled(i),n);render()}
                        if(i==2) TimePickerDialog(this@HouseHost,{_,h,m->update(h*60+m)},v/60,v%60,true).show()
                        else {
                            val choices=listOf(30,45,60,90,120)
                            pick(label+"间隔",choices.map{"$it 分钟"},choices.indexOf(v)){update(choices[it])}
                        }
                    })
                })
                addView(Switch(this@HouseHost).apply {
                    isChecked=store.enabled(i);contentDescription=label+"提醒";minHeight=dp(48)
                    setOnCheckedChangeListener { _,on -> store.set(i,on,v);if(on) permission();render() }
                })
            })
        }
    }
    internal fun editor(initial:String,old:Scrap?=null){
        val panel=column()
        val input=EditText(this).apply {
            hint="写点什么，比如明天下午 3 点开会";minLines=4;maxLines=7
            setTextColor(ink);setHintTextColor(muted);textSize=17f
            gravity=Gravity.TOP or Gravity.START
            background=bg(0xff2b2b35.toInt(),18).apply { setStroke(dp(1),0xff51515e.toInt()) }
            setPadding(dp(16),dp(14),dp(16),dp(14))
            filters=arrayOf(InputFilter.LengthFilter(6000));setText(initial)
            imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        panel.addView(input)
        var kind=old?.type ?: if(initial.isEmpty() && section!=1) 2 else HouseLogic.kind(initial)
        var due=if(old!=null) old.due.takeIf{it>0}?.wallTime() else HouseLogic.due(initial,LocalDateTime.now())
        var lead=old?.lead ?: if(due!=null) 10 else -1
        val types=row().apply{background=bg(0xff303039.toInt(),26);setPadding(dp(4),dp(4),dp(4),dp(4))}
        val time=column().apply{background=bg(0xff292932.toInt(),18)}
        fun fields(){
            types.removeAllViews();time.removeAllViews()
            HouseLogic.kinds.forEachIndexed { i,s -> types.wide(action(s,i==kind){kind=i;fields()}) }
            time.addView(action(due?.format(date)?:"选择日期和时间"){
                val d=due?:LocalDateTime.now().plusHours(1)
                DatePickerDialog(this,{_,y,m,day->
                    TimePickerDialog(this,{_,h,min->
                        due=LocalDateTime.of(y,m+1,day,h,min);if(lead<0) lead=10;fields()
                    },d.hour,d.minute,true).show()
                },d.year,d.monthValue-1,d.dayOfMonth).show()
            })
            if(due!=null) time.addView(row().apply {
                wide(action(when(lead){-1->"不提醒";0->"准时提醒";else->"提前 $lead 分钟"}){
                    val options=listOf(-1,0,5,10,30,60,1440)
                    pick("提前提醒",listOf("不提醒","准时提醒","提前 5 分钟","提前 10 分钟","提前 30 分钟","提前 1 小时","提前 1 天"),options.indexOf(lead)){i->lead=options[i];fields()}
                })
                addView(action("清除时间"){due=null;lead=-1;fields()})
            })
        }
        panel.addView(action("从文字识别类别和时间"){
            val s=input.text.toString()
            kind=HouseLogic.kind(s);due=HouseLogic.due(s,LocalDateTime.now());lead=if(due==null)-1 else 10
            fields()
            if(due==null) toast("未找到明确的未来时间，可手动选择。")
        })
        panel.addView(types);panel.addView(time,LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT).apply{topMargin=dp(12);bottomMargin=dp(8)});fields()
        panel.addView(text("一次记一件事。请核对识别结果，只有日期时会预填时间。系统可能延迟通知。",13,muted))
        sheet(if(old==null)"记一笔" else "编辑记录",panel,"保存"){
            val body=input.text.toString().trim()
            if(body.isEmpty()) {input.error="请先写下内容";return@sheet false}
            val item=(old?:Scrap(body,kind)).copy(body=body,type=kind,due=due?.epoch()?:0,lead=lead)
            if(item.alarm!=0L && item.alarm<=System.currentTimeMillis() && item.alarm!=old?.alarm){
                toast("提醒时间已过，请调整提前量、时间或选择不提醒。");return@sheet false
            }
            store.save(item,old)
            section=if(kind==0) 1 else 0
            render();scroll.scrollTo(0,0)
            if(item.alarm>0) permission()
            true
        }
    }
}
