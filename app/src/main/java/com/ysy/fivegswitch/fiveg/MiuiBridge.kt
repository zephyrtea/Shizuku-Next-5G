package com.ysy.fivegswitch.fiveg

import java.lang.reflect.Method

/** MIUI 私有接口反射 —— 原样沿用 zip 权威实现 fiveg/MiuiBridge.java */
object MiuiBridge {
    private const val CLS = "miui.telephony.TelephonyManager"
    @Volatile private var availableState = -1
    @Volatile private var looked = false
    @Volatile private var tmObj: Any? = null

    @Synchronized
    private fun tm(): Any? {
        if (!looked) {
            looked = true
            try {
                tmObj = Class.forName(CLS).getMethod("getDefault").invoke(null)
            } catch (_: Throwable) {
                tmObj = null
            }
        }
        return tmObj
    }

    fun hasTm(): Boolean = tm() != null

    fun available(): Boolean {
        if (availableState >= 0) return availableState == 1
        return try {
            Class.forName(CLS)
            availableState = if (tm() == null || read(0) < 0) 0 else 1
            availableState == 1
        } catch (_: Throwable) {
            availableState = 0
            false
        }
    }

    fun api(): String {
        return try {
            val obj = tm() ?: return "无 miui.telephony.TelephonyManager"
            val sb = StringBuilder()
            for (m: Method in obj.javaClass.methods) {
                val name = m.name
                if (name.contains("5G") || name.contains("iveG")) {
                    if (sb.isNotEmpty()) sb.append(", ")
                    sb.append(name).append(sig(m.parameterTypes))
                    if (sb.length > 360) { sb.append(",…"); break }
                }
            }
            if (sb.isEmpty()) "(无)" else sb.toString()
        } catch (th: Throwable) {
            "ERR $th"
        }
    }

    fun read(): Int = read(-1)

    fun read(slot: Int): Int {
        val obj = tm() ?: return -1
        val cls = obj.javaClass
        if (slot >= 0) {
            val a = readWithSlot(cls, obj, "isUserFiveGEnabled", slot)
            if (a >= 0) return a
            val b = readWithSlot(cls, obj, "isFiveGEnabled", slot)
            if (b >= 0) return b
        }
        val n = readNoArg(cls, obj, "isUserFiveGEnabled")
        return if (n < 0) readNoArg(cls, obj, "isFiveGEnabled") else n
    }

    private fun readNoArg(cls: Class<*>, obj: Any, name: String): Int = try {
        norm(cls.getMethod(name).invoke(obj))
    } catch (_: Throwable) { -1 }

    private fun readWithSlot(cls: Class<*>, obj: Any, name: String, slot: Int): Int = try {
        norm(cls.getMethod(name, Int::class.javaPrimitiveType).invoke(obj, slot))
    } catch (_: Throwable) { -1 }

    private fun norm(obj: Any?): Int = when (obj) {
        is Boolean -> if (obj) 1 else 0
        is Number -> if (obj.toInt() > 0) 1 else 0
        else -> -1
    }

    fun write(on: Boolean): String = write(on, 0)

    fun write(on: Boolean, slot: Int): String {
        val obj = tm() ?: return "NO_TM"
        val cls = obj.javaClass
        val names = arrayOf("setUserFiveGEnabled", "setFiveGEnabled")
        val sigs: Array<Array<Class<*>>> = arrayOf(
            arrayOf(Boolean::class.javaPrimitiveType!!),
            arrayOf(Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!),
            arrayOf(Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!)
        )
        val args = arrayOf(arrayOf<Any>(on), arrayOf<Any>(on, slot), arrayOf<Any>(slot, on))
        val sb = StringBuilder()
        for (name in names) {
            for (i in sigs.indices) {
                try {
                    val r = cls.getMethod(name, *sigs[i]).invoke(obj, *args[i])
                    sb.append(name).append(sig(sigs[i])).append('=').append(r).append("; ")
                } catch (_: NoSuchMethodException) {
                } catch (th: Throwable) {
                    val cause = th.cause ?: th
                    sb.append(name).append(sig(sigs[i])).append('!').append(cause).append("; ")
                }
            }
        }
        return if (sb.isEmpty()) "NO_SETTER" else sb.toString()
    }

    private fun sig(types: Array<Class<*>>): String =
        types.joinToString(",", "(", ")") { it.simpleName }
}
