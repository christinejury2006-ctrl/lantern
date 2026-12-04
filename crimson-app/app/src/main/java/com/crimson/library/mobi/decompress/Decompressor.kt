package com.crimson.library.mobi.decompress

interface Decompressor {

    fun decompress(data: ByteArray): ByteArray

}
