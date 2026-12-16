package dev.luma.router

import dev.luma.router.domain.*
import org.junit.Assert.*
import org.junit.Test

class RouterTest {
    val engine=RouterEngine()
    val a=Route("a","1","lab","Prism","Pro",0,5,2,3,4096,false,true,false,true,1,2,50,100)
    val b=a.copy(id="b",connection="2",name="Swift",plan="Free",priority=2,quality=2,used=0,speed=5)
    val c=b.copy(id="c",priority=1)
    val request=Request(listOf(b,a,c),"a",now=10)
    @Test fun atThresholdSwitchesInOrder() {
        val result=engine.decide(request)
        assertEquals(c,result.chosen)
        assertEquals(listOf(b),result.fallback)
        assertEquals(Mode.PRESERVE,engine.default(request.routes))
        assertTrue(result.reason.contains("Lower quality"))
    }
    @Test fun pinWarnsAndDoesNotOverrideHardLimits() {
        assertTrue(engine.decide(request.copy(pin="a")).reason.contains("above"))
        assertEquals(c,engine.decide(request.copy(pin="a",routes=listOf(a.copy(used=2),c))).chosen)
    }
    @Test fun cooldownAndRecovery() {
        val cooling=a.copy(used=0,blockedUntil=50)
        val r=request.copy(routes=listOf(cooling,b))
        assertEquals(b,engine.decide(r).chosen)
        assertEquals(cooling,engine.decide(r.copy(now=50)).chosen)
        assertNull(engine.decide(r.copy(mode=Mode.MANUAL)).chosen)
    }
    @Test fun reserveAndCapabilities() {
        val r=request.copy(routes=listOf(a,c.copy(used=1)))
        assertNull(engine.decide(r).chosen)
        assertEquals(a,engine.decide(r.copy(overflow=true)).chosen)
        assertNull(engine.decide(request.copy(needs=Needs(vision=true))).chosen)
    }
    @Test fun taskRoutingAndPacket() {
        val d=engine.decide(request.copy(previous="a",taskOrder=listOf("b"))) { "transferred" }
        assertEquals(b,d.chosen)
        assertEquals("transferred",d.handoff)
    }
    @Test fun summaryPinsAndBound() {
        val manager=HandoffManager()
        val body=manager.build("Create a story",List(12){Line("user","Please use K. ".repeat(50)+"last line")},"Name: Kai",256)
        assertTrue(body.length<=1024 && body.contains("Name: Kai") && body.endsWith("last line"))
        assertTrue(manager.conflicts("Name: Kai","Name: Finn"))
        assertFalse(manager.conflicts("Name: Kai","Name: Kai"))
    }
    @Test fun measurementsAndSecretRemoval() {
        assertEquals(2,UsageTracker.estimate("hello"))
        assertEquals(0,UsageTracker.estimate(""))
        assertEquals(50,UsageTracker.preset("Preserve Pro","Pro",true))
        assertEquals(3600000L,UsageTracker.next(Window.Hourly,0))
        assertFalse(Redact.clean("secret=abc123",listOf("abc123")).contains("abc123"))
        assertNull(Slots.free(listOf(1,2)))
    }
}
