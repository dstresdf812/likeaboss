package com.dstresdf

object G711 {
    fun encode(value: Short): Byte {
        val value = value.toInt();
        val sign = if (value < 0) 0x80 else 0
        var magnitude = if (value < 0) -value-1 else value
        magnitude+=132
        if (magnitude > 32767) magnitude = 32767;
        var exponent = 0
        var max = 256
        while (magnitude >= max) {
            exponent++
            max*=2
        }
        val mantissa = (magnitude shr (exponent + 3)) and 0x0F
        return (sign or (exponent shl 4) or mantissa).inv().toByte()
    }
}