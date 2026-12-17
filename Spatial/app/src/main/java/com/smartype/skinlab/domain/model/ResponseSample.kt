package com.smartype.skinlab.domain.model

/** One Stage only. No characters, key identities, device IDs or per-event times in the report.
 * Window event time -> next ECS update is NOT event-to-photon latency. */
internal class ResponseSample {
    private var downs=0
    private var ups=0
    private var externalDowns=0
    private var acceptedTime=-1L
    private var changedAt=-1L
    private var samples=0
    private var total=0L
    private var peak=0L
    private var litUpdates=0
    private var reported=false

    fun edge(down:Boolean, external:Boolean, eventMs:Long,now:Long) {
        if(down) {
            downs++
            if(external) externalDowns++
        } else ups++
        if(acceptedTime<0 && eventMs in 1..now) acceptedTime=eventMs
        changedAt=now
        reported=false
    }

    fun submitted(now:Long,lit:Int) {
        // Several edges may reach the same frame. Time the oldest accepted edge once.
        if(acceptedTime<0) return
        val time=now-acceptedTime
        if(time>=0) {
            samples++
            total+=time
            peak=maxOf(peak,time)
            if(lit>0) litUpdates++
        }
        acceptedTime=-1L
    }

    fun endBurst(now:Long,force:Boolean=false):String? {
        if(changedAt<0 || reported || !force && now-changedAt<1500L) return null
        reported=true
        return "Stage input totals down=$downs up=$ups externalDown=$externalDowns"+
            " updates=$samples updatesWithLight=$litUpdates sumToEcsMs=$total maxToEcsMs=$peak"
    }

    fun cancelPending() { acceptedTime=-1L }
}
