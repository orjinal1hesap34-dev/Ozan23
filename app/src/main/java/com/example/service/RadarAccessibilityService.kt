package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RadarAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Lightweight signal: activeInstance is connected; tree traversal only runs on-demand
        if (!_isConnected.value) {
            _isConnected.value = true
        }
    }

    override fun onInterrupt() {
        // No continuous foreground state held here
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (activeInstance === this) {
            activeInstance = null
        }
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    private fun extractScreenText(): String? {
        val ownPackage = packageName
        val candidateRoots = mutableListOf<AccessibilityNodeInfo>()

        val activeRoot = rootInActiveWindow
        if (activeRoot != null && activeRoot.packageName?.toString() != ownPackage) {
            candidateRoots.add(activeRoot)
        }

        if (candidateRoots.isEmpty()) {
            windows?.forEach { window ->
                val root = window.root ?: return@forEach
                if (root.packageName?.toString() != ownPackage) {
                    candidateRoots.add(root)
                }
            }
        }

        if (candidateRoots.isEmpty()) return null

        val collected = mutableListOf<Pair<Rect, String>>()
        for (root in candidateRoots) {
            collectVisibleTextNodes(root, collected, depth = 0)
        }

        if (collected.isEmpty()) return null

        // Group vertically in 24px bands and sort left-to-right to mirror visual screen lines
        val orderedLines = collected
            .sortedWith(
                compareBy<Pair<Rect, String>>(
                    { it.first.top / 24 },
                    { it.first.left },
                ),
            )
            .map { it.second }
            .distinct()

        return orderedLines.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun collectVisibleTextNodes(
        node: AccessibilityNodeInfo?,
        output: MutableList<Pair<Rect, String>>,
        depth: Int,
    ) {
        if (node == null || depth > MAX_TREE_DEPTH || output.size >= MAX_COLLECTED_NODES) return

        if (node.isVisibleToUser) {
            val text = node.text?.toString()?.trim()
            val desc = node.contentDescription?.toString()?.trim()
            val value = when {
                !text.isNullOrBlank() -> text
                !desc.isNullOrBlank() -> desc
                else -> null
            }
            if (value != null && value.length <= 140) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (rect.width() > 0 && rect.height() > 0) {
                    output.add(rect to value)
                }
            }
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            if (output.size >= MAX_COLLECTED_NODES) break
            collectVisibleTextNodes(node.getChild(i), output, depth + 1)
        }
    }

    companion object {
        private const val MAX_TREE_DEPTH = 38
        private const val MAX_COLLECTED_NODES = 420

        @Volatile
        private var activeInstance: RadarAccessibilityService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun captureCurrentScreenText(): String? = activeInstance?.extractScreenText()

        fun isAccessibilityEnabledInSettings(context: Context): Boolean {
            if (_isConnected.value && activeInstance != null) return true
            val expectedComponent = ComponentName(context, RadarAccessibilityService::class.java)
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val componentName = ComponentName.unflattenFromString(splitter.next())
                if (componentName == expectedComponent) return true
            }
            return false
        }
    }
}
