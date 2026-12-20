package com.hinata.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Phone ke bahar ke apps ko chalane wala hissa: home/back, scroll, tap, type. */
class HinataAccessibility : AccessibilityService() {

    companion object {
        @Volatile
        var instance: HinataAccessibility? = null

        private val PAYMENT_APPS = listOf("phonepe", "paisa", "paytm", "bhim", "bank", "upi", "wallet", "pay")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Bus.line("(Accessibility chalu hai)")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun home() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun recents() = performGlobalAction(GLOBAL_ACTION_RECENTS)
    fun notifications() = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    fun screenshot(): Boolean =
        Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)

    fun lockScreen(): Boolean =
        Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    /** down = true: neeche ka content dikhao (ungli neeche se upar). */
    fun scroll(down: Boolean) {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val hi = dm.heightPixels * 0.72f
        val lo = dm.heightPixels * 0.28f
        val path = Path()
        if (down) { path.moveTo(x, hi); path.lineTo(x, lo) } else { path.moveTo(x, lo); path.lineTo(x, hi) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        dispatchGesture(g, null, null)
    }

    /** rightward = true: left se right swipe (jaise agli photo/tab). */
    fun swipeHorizontal(rightward: Boolean) {
        val dm = resources.displayMetrics
        val y = dm.heightPixels / 2f
        val hi = dm.widthPixels * 0.82f
        val lo = dm.widthPixels * 0.18f
        val path = Path()
        if (rightward) { path.moveTo(lo, y); path.lineTo(hi, y) } else { path.moveTo(hi, y); path.lineTo(lo, y) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 260))
            .build()
        dispatchGesture(g, null, null)
    }

    /** Screen par jis jagah ye likha ho, use dabata hai. */
    fun tapText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(text)
        for (n in nodes) {
            var c: AccessibilityNodeInfo? = n
            while (c != null && !c.isClickable) c = c.parent
            if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        return false
    }

    fun inPaymentApp(): Boolean {
        val pkg = rootInActiveWindow?.packageName?.toString()?.lowercase() ?: return false
        return PAYMENT_APPS.any { pkg.contains(it) }
    }

    /** Jahan cursor hai wahan text likhta hai. */
    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /** Screen ki list: har dikhne wali cheez ka number, text aur kya wo dabane/likhne layak hai. */
    fun snapshot(): Pair<String, List<AccessibilityNodeInfo>> {
        val root = rootInActiveWindow ?: return "" to emptyList()
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val sb = StringBuilder("APP: ${root.packageName}\n")
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || nodes.size >= 70 || depth > 30) return
            if (n.isVisibleToUser) {
                val text = n.text?.toString()?.replace("\n", " ")?.take(60) ?: ""
                val desc = n.contentDescription?.toString()?.replace("\n", " ")?.take(60) ?: ""
                if (text.isNotEmpty() || desc.isNotEmpty() || n.isClickable || n.isEditable) {
                    sb.append("[").append(nodes.size).append("]")
                    nodes.add(n)
                    if (n.isEditable) sb.append(" EDIT") else if (n.isClickable) sb.append(" BTN")
                    if (text.isNotEmpty()) sb.append(" \"").append(text).append("\"")
                    if (desc.isNotEmpty() && desc != text) sb.append(" (desc: ").append(desc).append(")")
                    sb.append('\n')
                }
            }
            for (k in 0 until n.childCount) walk(n.getChild(k), depth + 1)
        }
        walk(root, 0)
        return sb.toString() to nodes
    }

    fun tapAt(x: Float, y: Float): Boolean {
        val path = Path()
        path.moveTo(x, y)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(g, null, null)
    }

    /** Is cheez ko dabata hai (khud na dabe to uske dabne layak maalik ko, warna us jagah tap). */
    fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var c: AccessibilityNodeInfo? = n
        while (c != null) {
            if (c.isClickable && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            c = c.parent
        }
        val r = Rect()
        n.getBoundsInScreen(r)
        return tapAt(r.centerX().toFloat(), r.centerY().toFloat())
    }

    /** Cursor wale box me likhta hai, na ho to pehla likhne wala box. */
    fun typeSmart(text: String, nodes: List<AccessibilityNodeInfo>): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: nodes.firstOrNull { it.isEditable } ?: return false
        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
