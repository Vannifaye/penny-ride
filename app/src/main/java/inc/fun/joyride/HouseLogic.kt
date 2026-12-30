package inc.`fun`.joyride

import java.net.URI
import java.time.*

internal object HouseLogic {
    val kinds = listOf("灵感", "会议", "待办", "截止")
    private val url = Regex("""https?://[^\s<>「」“”。，、！？；]+""", RegexOption.IGNORE_CASE)
    fun link(text: String): String? = url.find(text)?.value?.trimEnd('.', ',', ')', '）', '】')?.takeIf {
        runCatching { URI(it).let { u -> !u.host.isNullOrBlank() && u.userInfo == null } }.getOrDefault(false)
    }
    fun kind(text: String): Int = when {
        text.contains(Regex("截止|最迟|截至|到期|交付|前提交|deadline",RegexOption.IGNORE_CASE)) -> 3
        text.contains(Regex("会议|开会|例会|周会|讨论会|晨会|面试|评审|会面|研讨会")) -> 1
        text.contains(Regex("待办|记得|提醒|需要|别忘|提交|安排|完成|发送|跟进|确认|购买|整理|准备|报销|取快递")) -> 2
        else -> 0
    }
    private val topics = mapOf("设计" to "设计|配色|界面|插画|摄影|海报", "学习" to "学习|教程|课程|读书|笔记|论文",
        "工作" to "项目|工作|客户|方案|报告|合同", "生活" to "周末|旅行|美食|咖啡|运动|健康|家人",
        "技术" to "编程|代码|开发|安卓|软件|算法")
    fun topic(text: String, type: Int): String {
        val body = url.replace(text, "")
        return Regex("#([\\p{L}\\d_]{1,16})").find(body)?.groupValues?.get(1)
            ?: topics.entries.firstOrNull { Regex(it.value).containsMatchIn(body) }?.key ?: kinds[type]
    }
    fun score(starred: Boolean, feedback: Int) = feedback.coerceIn(-12,12) + if (starred) 3 else 0
    private val calendar = Regex("""(?<!\d)(?:(\d{4})[年/.-])?(\d{1,2})[月/.-](\d{1,2})(?:日|号)?(?!\d)""")
    private val week = Regex("""(下|本|这)?(?:周|星期)([一二三四五六日天])""")
    private val clock = Regex("""(?<!\d)(凌晨|早上|上午|中午|下午|晚上|晚)?\s*(\d{1,2})(?:[:：](\d{2})|[点时](半|\d{1,2}分?)?)(?!\d)""")
    private val chineseHour=Regex("(?<!周)(?<!星期)(十二|十一|十|[一二两三四五六七八九])(?=点)")
    private val hours=listOf("零","一","二","三","四","五","六","七","八","九","十","十一","十二")
    fun due(text: String, now: LocalDateTime): LocalDateTime? = runCatching {
        val raw = url.replace(text,"").map { if(it in '０'..'９') '0'+(it-'０') else it }.joinToString("")
        val s = chineseHour.replace(raw){ hours.indexOf(it.value.replace("两","二")).toString() }
        if (Regex("取消|延期|改期|改到|作废|[?？]|下下周|昨天|上周").containsMatchIn(s)) return null
        val today = now.toLocalDate()
        val dates = calendar.findAll(s).toList()
        val weeks = week.findAll(s).toList()
        val rel = Regex("大后天|后天|明天|明早|明晚|今天|今晚|今早").findAll(s).toList()
        if (dates.size+weeks.size+rel.size > 1) return null
        val date = when {
            dates.isNotEmpty() -> {
                val (_,year,m,d)=dates.first().groupValues
                val day = LocalDate.of(year.toIntOrNull() ?: today.year,m.toInt(),d.toInt())
                if (year.isEmpty() && day < today) day.plusYears(1) else day
            }
            weeks.isNotEmpty() -> {
                val (_,prefix,day)=weeks.first().groupValues
                val delta = "一二三四五六日天".indexOf(day).coerceAtMost(6)+1-today.dayOfWeek.value
                today.plusDays((delta + if(prefix=="下" || (prefix.isEmpty() && delta<0)) 7 else 0).toLong())
            }
            rel.isNotEmpty() -> today.plusDays(when(rel.first().value) {
                "大后天" -> 3L
                "后天" -> 2L
                "明天","明早","明晚" -> 1L
                else -> 0L
            })
            else -> null
        }
        val t = clock.findAll(s.replace(" 点","点")).toList()
        if(t.size>1) return null
        if(t.isEmpty()) return date?.atTime(if (kind(s)==3) 17 else 9,0)?.takeIf { it>now }
        val (_,period,h,a,b)=t.first().groupValues
        var hour=h.toInt()
        val min=when { a.isNotEmpty()->a.toInt(); b=="半"->30; else->b.trimEnd('分').toIntOrNull()?:0 }
        if ((period in listOf("下午","晚上","晚") || (period=="中午" && hour in 1..5)) && hour in 1..11) hour+=12
        if (period=="凌晨" && hour==12) hour=0
        (date?:today).atTime(hour,min).takeIf { it>now }
    }.getOrNull()
    fun nextDaily(index:Int, value:Int, now:LocalDateTime):LocalDateTime {
        val day=now.toLocalDate()
        if(index==2) {
            val bedtime=day.atStartOfDay().plusMinutes(value.toLong())
            return if(bedtime>now) bedtime else bedtime.plusDays(1)
        }
        val next=now.plusMinutes(value.toLong()).withSecond(0).withNano(0)
        return when {
            next.hour>=22 || next.toLocalDate()!=day -> day.plusDays(1).atTime(8,0)
            next.hour<8 -> day.atTime(8,0)
            else -> next
        }
    }
}
