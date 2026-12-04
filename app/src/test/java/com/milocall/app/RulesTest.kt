package com.milocall.app
import org.junit.Test
import org.junit.Assert.*
import java.time.*
class RulesTest{
 @Test fun markers(){
   assertEquals(Marker.Part(true,""),Marker.parse("[[MILO_CALL_V1]]"))
   assertEquals(Marker.Part(false,"Reminder text"),Marker.parse("[[MILO_CONTENT_V1]]\nReminder text"))
   assertNull(Marker.parse("Normal reply [[MILO_CALL_V1]]"))
   assertNull(Marker.parse("[[MILO_CALL_V2]]"))
   assertEquals(Marker.Part(true,""),Marker.parse("[[MILOCALLV1]]"))
   assertEquals(Marker.Part(false,"Test"),Marker.parse("[[MILOCONTENTV1]] Test"))
   assertEquals(Marker.Part(true,"","Test — reminder"),Marker.parse("[[MILOCALLV1]] [[MILOCONTENTV1]] Test — reminder"))
   assertEquals(Marker.Part(true,"","Test"),Marker.parse("[[MILO_CALL_V1]]\n[[MILOCONTENTV1]] Test"))
   assertEquals(Marker.Part(true,""),Marker.parse("[[MILOCALLV1]] [[MILOCONTENTV1]]"))
   assertNull(Marker.parse("Normal text [[MILOCALLV1]]"))
 }
 @Test fun quietHours(){
   fun at(s:String)=LocalDateTime.parse(s).atZone(ZoneId.of("Asia/Tokyo")).toInstant()
   fun quiet(s:String)=Rules.quiet(at(s))
   assertFalse(quiet("2026-12-04T08:59:59"))
   assertTrue(quiet("2026-12-04T09:00"))
   assertTrue(quiet("2026-12-04T15:39:59"))
   assertFalse(quiet("2026-12-04T15:40"))
   assertFalse(quiet("2026-12-04T17:00"))
   assertFalse(quiet("2026-12-04T18:30"))
   assertFalse(quiet("2026-12-04T23:00"))
   assertFalse(quiet("2026-12-05T00:00"))
   assertFalse(quiet("2026-12-05T10:00"))
   assertFalse(quiet("2026-12-06T10:00"))
   assertEquals(10000L,Rules.ringDuration(at("2026-12-04T08:59:50")))
   assertEquals(0L,Rules.ringDuration(at("2026-12-04T09:00")))
   assertEquals(30000L,Rules.ringDuration(at("2026-12-04T15:40")))
 }
}
