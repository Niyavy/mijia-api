package com.niyavy.mijiaapi

data class MijiaHome(val id: String, val name: String, val rooms: List<MijiaRoom>)
data class MijiaRoom(val id: String, val name: String, val deviceIds: List<String>)
data class MijiaDevice(
    val did: String,
    val name: String,
    val model: String,
    val homeId: String,
    val online: Boolean,
    val specType: String?
)
data class MijiaScene(val id: String, val name: String, val homeId: String)
data class MijiaProperty(val name: String, val description: String, val type: String, val rw: String, val siid: Int, val piid: Int)
