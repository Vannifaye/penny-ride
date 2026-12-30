package inc.`fun`.joyride

import android.app.*
import android.content.*
import android.Manifest
import android.content.pm.PackageManager
import java.time.*
import java.util.UUID
import org.json.*

internal data class Scrap(val body:String, val type:Int, val due:Long=0, val lead:Int=-1,
    val star:Boolean=false, val done:Boolean=false, val id:String=UUID.randomUUID().toString()) {
    val topic get()=HouseLogic.topic(body,type)
    val alarm get()=if(done || lead<0 || due==0L) 0L else due-lead*60000L
    fun encode()=JSONArray().put(body).put(type).put(due).put(lead).put(star).put(done).put(id)
    constructor(a:JSONArray):this(a.getString(0),a.getInt(1),a.getLong(2),a.getInt(3),a.getBoolean(4),a.getBoolean(5),a.getString(6))
}
internal fun LocalDateTime.epoch()=atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
internal fun Long.wallTime()=Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()

internal class HouseStore(private val c:Context) {
    private val prefs=c.getSharedPreferences("penny_house",Context.MODE_PRIVATE)
    val notes get()=prefs.all.filterKeys { it.startsWith("item:") }.values.map { Scrap(JSONArray(it as String)) }
    private fun key(n:Scrap)="item:"+n.id
    fun weight(n:Scrap)=prefs.getInt("taste:"+n.topic,0)
    fun forget() {
        val edit=prefs.edit()
        prefs.all.keys.filter { it.startsWith("taste:") }.forEach { edit.remove(it) }
        edit.apply()
    }
    fun save(n:Scrap, old:Scrap?=null, erase:Boolean=false) {
        val edit=prefs.edit()
        if(erase) edit.remove(key(n)) else edit.putString(key(n),n.encode().toString())
        if(old?.alarm!=n.alarm || erase) edit.remove("sent:"+n.id)
        val change=when {
            erase -> if(n.star) -3 else -1
            old?.star==n.star || old==null -> 0
            n.star -> 2
            else -> -2
        }
        if(change!=0) edit.putInt("taste:"+n.topic,(weight(n)+change).coerceIn(-12,12))
        edit.apply()
        schedule()
    }
    val labels=listOf("喝水","走一走","睡觉")
    fun value(i:Int)=prefs.getInt("interval$i",listOf(60,45,1380)[i])
    fun enabled(i:Int)=prefs.getBoolean("on$i",false)
    private fun next(i:Int)=prefs.getLong("next$i",0)
    fun set(i:Int,on:Boolean,v:Int) {
        prefs.edit().putBoolean("on$i",on).putInt("interval$i",v)
            .putLong("next$i",if(on) HouseLogic.nextDaily(i,v,LocalDateTime.now()).epoch() else 0L).apply()
        schedule()
    }
    private val manager=c.getSystemService(NotificationManager::class.java)!!
    fun allowed()=manager.areNotificationsEnabled() &&
        (manager.getNotificationChannel("house")?.importance != NotificationManager.IMPORTANCE_NONE)
    private fun notify(id:Int,title:String,detail:String) {
        if(!allowed() || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return
        val open=PendingIntent.getActivity(c,id,Intent(c,MainActivity::class.java).setAction("app.pennyride.android.HOUSE_REMINDER")
            .putExtra("section",if(id==100) 0 else 2),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.createNotificationChannel(NotificationChannel("house","小屋提醒",NotificationManager.IMPORTANCE_DEFAULT))
        manager.notify(id,Notification.Builder(c,"house").setSmallIcon(R.drawable.notification_cursor)
            .setContentTitle(title).setContentText(detail).setContentIntent(open).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).build())
    }
    private fun pending()=notes.filter { it.alarm>0 && !prefs.getBoolean("sent:"+it.id,false) }
    fun fire(reset:Boolean=false) {
        val now=System.currentTimeMillis()
        val due=pending().filter { it.alarm<=now }
        if(due.isNotEmpty() && allowed()) {
            val current=due.count { it.due>=now-3600000 }
            if(current>0) notify(100,"Penny 小屋","有 ${current} 项安排需要留意，点此查看")
            val edit=prefs.edit()
            due.forEach { edit.putBoolean("sent:"+it.id,true) }
            edit.apply()
        }
        for(i in labels.indices) if(enabled(i) && (reset || next(i)<=now)) {
            if(!reset && now-next(i)<1800000 && (i==2 || LocalDateTime.now().hour in 8..21))
                notify(101+i,"Penny · "+labels[i],listOf("喝口水，歇一歇吧。","起身走走，放松一下。","放下手机，准备休息吧。")[i])
            set(i,true,value(i))
        }
        schedule()
    }
    fun schedule(){
        val alarm=c.getSystemService(AlarmManager::class.java)!!
        val operation=PendingIntent.getBroadcast(c,11,Intent(c,HouseBell::class.java),PendingIntent.FLAG_IMMUTABLE)
        val next=(pending().map { it.alarm } + labels.indices.filter(::enabled).map(::next)).minOrNull()
        if(next==null || !allowed()) alarm.cancel(operation)
        else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,operation)
    }
}
class HouseBell:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent) {
        HouseStore(context).fire(intent.action==Intent.ACTION_TIMEZONE_CHANGED || intent.action==Intent.ACTION_TIME_CHANGED)
    }
}
