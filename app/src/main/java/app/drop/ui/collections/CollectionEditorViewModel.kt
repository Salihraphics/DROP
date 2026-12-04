package app.drop.ui.collections

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.drop.DropApplication
import app.drop.collections.CollectionsRepository
import app.drop.collections.Rule
import app.drop.collections.RuleField
import app.drop.collections.RuleOp
import app.drop.collections.RuleSet
import app.drop.collections.SmartRules
import kotlinx.coroutines.launch

/** A collection's name and rules while they are edited. The draft survives the app being closed by the system. */
class CollectionEditorViewModel(
    private val handle: SavedStateHandle,
    private val repository: CollectionsRepository,
) : ViewModel() {
    private val id: Long? = handle.get<Long>(ARG_ID)?.takeIf { it >= 0 }
    val isNew: Boolean get() = id == null

    var name by mutableStateOf("")
        private set
    var rules by mutableStateOf(RuleSet(rules = listOf(newRule())))
        private set
    var loaded by mutableStateOf(false)
        private set
    var dirty by mutableStateOf(false)
        private set
    var nameError by mutableStateOf(false)
        private set
    var savedId by mutableStateOf<Long?>(null)
        private set

    init {
        viewModelScope.launch {
            val draft = handle.get<String>(KEY_RULES)?.let(RuleSet::decode)
            if (draft != null) {
                name = handle.get<String>(KEY_NAME).orEmpty()
                rules = draft
                dirty = true
            } else if (id != null) {
                repository.get(id)?.let {
                    name = it.name
                    rules = RuleSet.decode(it.rules) ?: RuleSet()
                }
            }
            loaded = true
        }
    }

    fun onNameChange(value: String) {
        name = value.replace('\n', ' ')
        nameError = false
        changed()
    }

    fun setMatchAll(all: Boolean) {
        rules = rules.copy(matchAll = all)
        changed()
    }

    fun addRule() {
        if (rules.rules.size >= RuleSet.MAX_RULES) return
        rules = rules.copy(rules = rules.rules + newRule())
        changed()
    }

    fun removeRule(index: Int) {
        rules = rules.copy(rules = rules.rules.filterIndexed { i, _ -> i != index })
        changed()
    }

    /** A new field starts with its first condition and first choice. */
    fun setField(index: Int, field: RuleField) = update(index) {
        if (it.field == field) it else Rule(field, SmartRules.opsFor(field).first(), SmartRules.choicesFor(field).firstOrNull().orEmpty())
    }

    fun setOp(index: Int, op: RuleOp) = update(index) { it.copy(op = op) }
    fun setValue(index: Int, value: String) = update(index) { it.copy(value = value.replace('\n', ' ').take(RuleSet.MAX_VALUE)) }
    fun setProperty(index: Int, property: String) = update(index) { it.copy(property = property.replace('\n', ' ').take(40)) }

    private fun update(index: Int, change: (Rule) -> Rule) {
        val list = rules.rules.toMutableList()
        if (index !in list.indices) return
        list[index] = change(list[index])
        rules = rules.copy(rules = list)
        changed()
    }

    private fun changed() {
        if (!loaded) return
        dirty = true
        handle[KEY_NAME] = name
        handle[KEY_RULES] = rules.encode()
    }

    fun save() {
        if (!loaded || savedId != null) return
        if (name.isBlank()) {
            nameError = true
            return
        }
        viewModelScope.launch {
            val saved = repository.save(id, name, rules)
            handle.remove<String>(KEY_RULES)
            handle.remove<String>(KEY_NAME)
            dirty = false
            savedId = saved
        }
    }

    companion object {
        const val ARG_ID = "collectionId"
        private const val KEY_NAME = "draftName"
        private const val KEY_RULES = "draftRules"

        private fun newRule() = Rule(RuleField.Text, SmartRules.opsFor(RuleField.Text).first())

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as DropApplication
                CollectionEditorViewModel(createSavedStateHandle(), app.collections)
            }
        }
    }
}
