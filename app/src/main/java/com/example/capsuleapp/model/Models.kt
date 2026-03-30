package com.example.capsuleapp.model

data class Row15(
    val A:String="", val B:String="", val C:String="", val D:String="", val E:String="",
    val F:String="", val G:String="", val H:String="", val I:String="", val J:String="",
    val K:String="", val L:String="", val M:String="", val N:String="", val O:String=""
){
    val bookingNumber get() = C
    val acct get() = B
    val room get() = D
    val type get() = E
    val checkIn get() = G
    val checkOut get() = I
    val guest get() = N.ifEmpty { L }
    val checkedIn get() = O.trim() == "체크인"
}

data class SheetBundle(
    val main: List<Row15>,
    val backup: List<Row15>
)
