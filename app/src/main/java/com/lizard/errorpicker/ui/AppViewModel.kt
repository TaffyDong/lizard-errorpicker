package com.lizard.errorpicker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lizard.errorpicker.App
import com.lizard.errorpicker.data.model.ChildProfile
import com.lizard.errorpicker.data.model.ParentProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/** 全局：孩子档案列表、当前孩子、切换、增删、PIN */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val appRef = app as App
    private val repo = appRef.repository
    private val prefs = appRef.prefs

    val children: StateFlow<List<ChildProfile>> =
        repo.observeChildren().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _currentChildId = MutableStateFlow(prefs.currentChildId)
    val currentChildId: StateFlow<String?> = _currentChildId

    val currentChild: StateFlow<ChildProfile?> =
        combine(children, _currentChildId) { list, id ->
            list.firstOrNull { it.childId == id } ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            val list = repo.children()
            val id = prefs.currentChildId?.takeIf { cid -> list.any { it.childId == cid } }
                ?: list.firstOrNull()?.childId
            prefs.currentChildId = id
            _currentChildId.value = id
        }
    }

    fun selectChild(c: ChildProfile) {
        prefs.currentChildId = c.childId
        _currentChildId.value = c.childId
    }

    fun addChild(name: String, grade: String, emoji: String = "🦎") {
        viewModelScope.launch {
            val id = "child_" + UUID.randomUUID().toString().take(8)
            repo.upsertChild(
                ChildProfile(childId = id, name = name, grade = grade, avatarEmoji = emoji, sortOrder = repo.nextChildSort())
            )
            prefs.currentChildId = id
            _currentChildId.value = id
        }
    }

    fun deleteChild(c: ChildProfile) {
        viewModelScope.launch {
            repo.deleteChild(c.childId)
            val rest = repo.children()
            val next = rest.firstOrNull()?.childId
            prefs.currentChildId = next
            _currentChildId.value = next
        }
    }

    fun setPin(pin: String?) {
        viewModelScope.launch {
            val p = repo.db.parentDao().get() ?: ParentProfile()
            repo.db.parentDao().upsert(p.copy(pin = pin))
            prefs.pinEnabled = !pin.isNullOrBlank()
        }
    }

    fun getPin(): String? = prefs.let { null }

    fun repository() = repo
    fun prefsRef() = prefs
}
