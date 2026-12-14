import com.maticcm.openwebuiclient.core.*
import kotlinx.coroutines.*

/** Only copied into the isolated HTTP lab variant. No real login or editor data. */
internal suspend fun probeDraftStorage(): String {
    val first = PhoneDraftStore("04482561-89ec-4c79-8fb2-3c11dfa8410b")
    val other = PhoneDraftStore("72bc804e-8448-474e-8a96-35064a6929e7")
    val model = ChatModel("model", "Model")
    val editors = ChatEditors()
    editors.retain("persisted", EditorDraft("Unsent draft", modelId = model.id))
    editors.retain("choice", EditorDraft(modelId = "second"))
    val welcome = ClientState(draft = "Welcome — 世界", selectedModel = model)
    val expected = editors.snapshot(welcome, false)
    editors.switch(welcome, null, toTemporary = true)
    check(editors.snapshot(welcome.copy(draft = "Private"), true) == expected)
    val prior = withContext(Dispatchers.Default) {
        check(other.read().isEmpty())
        first.read()
    }
    var failed = false
    val writer = PhoneDraftWriter(first) { failed = true }
    return if (prior.isEmpty()) {
        writer.enqueue(expected.take(1))
        writer.enqueue(expected, flush = true)
        withTimeout(5000) {
            while (withContext(Dispatchers.Default) { first.read() } != expected) {
                check(!failed)
                delay(50)
            }
        }
        "Saved. Restart to verify"
    } else {
        check(prior == expected)
        writer.enqueue(expected.take(1))
        writer.erase()
        check(withContext(Dispatchers.Default) { first.read().isEmpty() && other.read().isEmpty() })
        "Restored and cleared"
    }
}
