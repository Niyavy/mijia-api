package com.niyavy.mijiaapi

data class MijiaSpecProperty(
    val name: String,
    val description: String,
    val type: String,
    val rw: String,
    val siid: Int,
    val piid: Int,
    val range: List<Double> = emptyList(),
    val values: List<Pair<Any, String>> = emptyList()
)
data class MijiaSpecAction(val name: String, val description: String, val siid: Int, val aiid: Int)
data class MijiaSpec(val name: String, val properties: List<MijiaSpecProperty>, val actions: List<MijiaSpecAction>)
