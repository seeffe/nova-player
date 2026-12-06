package com.nova.player.data

import android.content.Context
import android.net.Uri
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream

/**
 * Imports the listening position that Smart AudioBook Player keeps in `position.sabp.dat` inside every book
 * folder (a Java-serialized `BookDataBackup`). Positions there are in seconds.
 */
object SabpImport {

    data class Result(val fileName: String?, val filePosSec: Long, val bookPosSec: Long, val speed: Float, val finished: Boolean, val lastPlayed: Long)

    fun read(ctx: Context, uri: Uri): Result? = runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { s ->
            val o = JavaDeser(s).readObject() as? JObject ?: return@use null
            val f = o.fields
            val state = (f["mBookState"] as? JEnum)?.name
            Result(
                fileName = f["mFileName"] as? String,
                filePosSec = (f["mFilePosition"] as? Number)?.toLong() ?: 0,
                bookPosSec = (f["mCurrentPlaybackTimeCache"] as? Number)?.toLong() ?: 0,
                speed = (f["mPlaybackSpeed"] as? Float) ?: 1f,
                finished = state.equals("Finished", true),
                lastPlayed = (f["mLastPlaybackTime"] as? Long) ?: 0,
            )
        }
    }.getOrNull()

    /** Turns a SABP record into our state for [book]; null if nothing useful. */
    fun toState(book: Book, r: Result): BookState? {
        var fi = r.fileName?.let { n -> book.files.indexOfFirst { it.name == n } } ?: -1
        var pos = r.filePosSec * 1000
        if (fi < 0) {
            val (f, p) = book.locate(r.bookPosSec * 1000)
            fi = f; pos = p
        }
        if (fi <= 0 && pos <= 0 && !r.finished) return null
        return BookState(
            fileIndex = fi.coerceIn(0, book.files.lastIndex),
            pos = pos.coerceAtLeast(0),
            speed = if (r.speed in 0.5f..4f && r.speed != 1f) r.speed else 0f,
            finished = r.finished,
            lastPlayed = r.lastPlayed.coerceAtLeast(1),
        )
    }

    // ------------------------------------------------------------------ minimal Java deserialization

    class JObject(val cls: String, val fields: MutableMap<String, Any?> = HashMap())
    class JEnum(val cls: String, val name: String)

    private class FieldDesc(val type: Char, val name: String)
    private class ClassDesc(val name: String, val flags: Int, val fields: List<FieldDesc>, val superDesc: ClassDesc?)

    private class JavaDeser(input: InputStream) {
        private val d = DataInputStream(input.buffered())
        private val handles = ArrayList<Any?>()

        init {
            if (d.readUnsignedShort() != 0xACED) error("not a java stream")
            d.readUnsignedShort()
        }

        fun readObject(): Any? = readContent(d.readUnsignedByte())

        private fun newHandle(v: Any?): Int {
            handles += v; return handles.lastIndex
        }

        private fun readContent(tc: Int): Any? = when (tc) {
            0x70 -> null
            0x71 -> handles[d.readInt() - 0x7E0000]
            0x74 -> d.readUTF().also { newHandle(it) }
            0x7C -> {
                val len = d.readLong().toInt()
                String(ByteArray(len).also { d.readFully(it) }, Charsets.UTF_8).also { newHandle(it) }
            }
            0x72 -> readClassDescBody()
            0x7E -> {
                val desc = readClassDesc()
                val h = newHandle(null)
                val name = readObject() as? String ?: ""
                JEnum(desc?.name ?: "", name).also { handles[h] = it }
            }
            0x73 -> {
                val desc = readClassDesc() ?: error("object without class")
                val obj = JObject(desc.name)
                newHandle(obj)
                val chain = generateSequence(desc) { it.superDesc }.toList().asReversed()
                for (c in chain) {
                    if (c.flags and 0x04 != 0) { // externalizable
                        skipAnnotation(); continue
                    }
                    for (f in c.fields) obj.fields[f.name] = readValue(f.type)
                    if (c.flags and 0x01 != 0) skipAnnotation()
                }
                obj
            }
            0x75 -> {
                val desc = readClassDesc()
                newHandle(null)
                val n = d.readInt()
                val t = desc?.name?.getOrNull(1) ?: 'L'
                List(n) { readValue(t) }
            }
            0x76 -> readClassDesc()
            0x77 -> {
                d.skipBytes(d.readUnsignedByte()); readObject()
            }
            0x7A -> {
                d.skipBytes(d.readInt()); readObject()
            }
            else -> error("unsupported tc 0x${tc.toString(16)}")
        }

        private fun readValue(t: Char): Any? = when (t) {
            'B' -> d.readByte()
            'C' -> d.readChar()
            'D' -> d.readDouble()
            'F' -> d.readFloat()
            'I' -> d.readInt()
            'J' -> d.readLong()
            'S' -> d.readShort()
            'Z' -> d.readBoolean()
            else -> readObject()
        }

        private fun readClassDesc(): ClassDesc? = when (val tc = d.readUnsignedByte()) {
            0x70 -> null
            0x71 -> handles[d.readInt() - 0x7E0000] as? ClassDesc
            0x72 -> readClassDescBody()
            else -> error("bad classdesc 0x${tc.toString(16)}")
        }

        private fun readClassDescBody(): ClassDesc {
            val name = d.readUTF()
            d.readLong()
            val h = newHandle(null)
            val flags = d.readUnsignedByte()
            val n = d.readUnsignedShort()
            val fields = List(n) {
                val t = d.readUnsignedByte().toChar()
                val fname = d.readUTF()
                if (t == 'L' || t == '[') readObject()
                FieldDesc(t, fname)
            }
            skipAnnotation()
            // Handle must point at the desc before its superclass is read (self-references are legal).
            val placeholder = ClassDesc(name, flags, fields, null)
            handles[h] = placeholder
            val sup = readClassDesc()
            return ClassDesc(name, flags, fields, sup).also { handles[h] = it }
        }

        private fun skipAnnotation() {
            while (true) {
                val tc = try {
                    d.readUnsignedByte()
                } catch (e: EOFException) {
                    return
                }
                when (tc) {
                    0x78 -> return
                    0x77 -> d.skipBytes(d.readUnsignedByte())
                    0x7A -> d.skipBytes(d.readInt())
                    else -> readContent(tc)
                }
            }
        }
    }
}
