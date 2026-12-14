import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.maticcm.openwebuiclient.core.CodeTokenKind
import com.maticcm.openwebuiclient.core.tokenizeCode

private fun CodeTokenKind.ink(dark: Boolean): Color = when (this) {
    CodeTokenKind.KEYWORD -> if (dark) Color(0xffd2a8ff) else Color(0xff6f42c1)
    CodeTokenKind.TYPE -> if (dark) Color(0xff79c0ff) else Color(0xff0550ae)
    CodeTokenKind.FUNCTION -> if (dark) Color(0xff56d4dd) else Color(0xff0b6e7d)
    CodeTokenKind.STRING -> if (dark) Color(0xffa5d6a7) else Color(0xff116329)
    CodeTokenKind.NUMBER -> if (dark) Color(0xfff2bb82) else Color(0xff984700)
    CodeTokenKind.COMMENT -> if (dark) Color(0xffb0b0b0) else Color(0xff606060)
    CodeTokenKind.PROPERTY -> if (dark) Color(0xffffa657) else Color(0xff9a3412)
    CodeTokenKind.ADDED -> if (dark) Color(0xff7ee787) else Color(0xff116329)
    CodeTokenKind.REMOVED -> if (dark) Color(0xffffa198) else Color(0xffa33434)
}

internal fun formatSource(display: String, language: String?, dark: Boolean): AnnotatedString {
    val text = when {
        display.endsWith("\r\n") -> display.dropLast(2)
        display.endsWith('\n') || display.endsWith('\r') -> display.dropLast(1)
        else -> display
    }
    return buildAnnotatedString {
        append(text)
        if (language != null) for (token in tokenizeCode(text, language)) {
            addStyle(SpanStyle(color = token.kind.ink(dark)), token.start, token.end)
        }
    }
}
