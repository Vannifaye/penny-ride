package inc.`fun`.joyride

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class HouseTest {
    private val now=LocalDateTime.of(2026,12,28,10,0)
    private fun due(s:String)=HouseLogic.due(s,now)
    @Test fun tomorrow(){
        assertEquals(now.plusDays(1).withHour(15),due("明天下午 3 点开会"))
        assertEquals(now.plusDays(1).withHour(15).withMinute(30),due("明天下午三点半开会"))
        assertEquals(now.plusDays(1).withHour(20),due("明晚8点发方案"))
    }
    @Test fun weekdays(){
        assertEquals(now.plusDays(9).withHour(16),due("下周三16:00会议"))
        assertEquals(now.plusDays(2).withHour(17),due("周三截止"))
    }
    @Test fun calendar(){
        assertEquals(now.plusDays(5).withHour(18),due("1月2日１８：００提交"))
        assertEquals(now.plusDays(5).withHour(18),due("2027-01-02 18:00提交"))
        assertNull(due("2月30日开会"))
        assertNull(due("今天 09:00 讨论"))
    }
    @Test fun ambiguity(){
        listOf("明天下午三点会议取消","后天 19:00？","明天 27:00","明天 15:00 和 19:00","11:30改到16:30","https://example.org/2028-02-14").forEach { assertNull(it,due(it)) }
    }
    @Test fun categories(){
        assertEquals(listOf(0,1,2,3),listOf("新配色","例会","提交报告","最迟明天交付").map(HouseLogic::kind))
    }
    @Test fun links(){
        assertEquals("https://example.org/x?q=1#abc",HouseLogic.link("灵感 https://example.org/x?q=1#abc。"))
        assertNull(HouseLogic.link("javascript:alert(1)"))
        assertNull(HouseLogic.link("https://name:pw@example.org"))
    }
    @Test fun preference(){
        assertEquals("旅行",HouseLogic.topic("去北京 #旅行",0))
        assertEquals("设计",HouseLogic.topic("新海报 https://example.org/#xx",0))
        assertTrue(HouseLogic.score(false,2)>HouseLogic.score(false,-1))
    }
    @Test fun quietHours(){
        assertEquals(now.withHour(11),HouseLogic.nextDaily(0,60,now))
        assertEquals(now.plusDays(1).withHour(8),HouseLogic.nextDaily(1,45,now.withHour(21).withMinute(30)))
        assertEquals(now.withHour(8),HouseLogic.nextDaily(0,30,now.withHour(4)))
        assertEquals(now.plusDays(1).withHour(23),HouseLogic.nextDaily(2,1380,now.withHour(23)))
    }
    @Test fun persistenceAndCompletion(){
        val n=Scrap("会议",1,now.epoch(),30,true)
        assertEquals(n,Scrap(n.encode()))
        assertEquals(now.minusMinutes(30).epoch(),n.alarm)
        assertEquals(0L,n.copy(done=true).alarm)
        assertEquals(0L,n.copy(lead=-1).alarm)
    }
}
