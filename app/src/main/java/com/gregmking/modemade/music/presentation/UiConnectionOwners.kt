package com.gregmking.modemade.music.presentation

/** All UI VMs share one controller; only the last current owner may release its binding. */
internal class UiConnectionOwners {
    private val owners = mutableSetOf<Any>()
    fun acquire(owner: Any) { owners.add(owner) }

    /** Duplicate or old releases cannot close a new owner's controller. */
    fun release(owner: Any): Boolean = owners.remove(owner) && owners.isEmpty()
}
