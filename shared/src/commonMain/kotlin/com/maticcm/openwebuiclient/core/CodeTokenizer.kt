package com.maticcm.openwebuiclient.core

enum class CodeTokenKind {
    KEYWORD,
    TYPE,
    FUNCTION,
    STRING,
    NUMBER,
    COMMENT,
    PROPERTY,
    ADDED,
    REMOVED,
}

data class CodeToken(val start: Int, val end: Int, val kind: CodeTokenKind)

private const val MAX_HIGHLIGHT_LENGTH = 48_000

private data class LangSpec(
    val keywords: Set<String>,
    val types: Set<String> = emptySet(),
    val caseInsensitiveKeywords: Boolean = false,
    val slashComments: Boolean = true,
    val hashComments: Boolean = false,
    val dashComments: Boolean = false,
    val tripleQuotes: Boolean = false,
    val backtickStrings: Boolean = false,
    val dollarVariables: Boolean = false,
    val atAnnotations: Boolean = false,
    val hashPreprocessor: Boolean = false,
    val rustLifetimes: Boolean = false,
)

private fun words(raw: String): Set<String> = raw.split(' ').filter { it.isNotEmpty() }.toSet()

private val kotlinSpec = LangSpec(
    keywords = words("abstract actual annotation as break by catch class companion const constructor continue crossinline data do dynamic else enum expect external false final finally for fun get if import in infix init inline inner interface internal is lateinit noinline null object open operator out override package private protected public reified return sealed set super suspend tailrec this throw true try typealias typeof val var vararg when where while"),
    types = words("Any Boolean Byte Char Double Float Int Long Nothing Short String Unit List MutableList Map MutableMap Set MutableSet Sequence Result Pair Triple Flow StateFlow"),
    tripleQuotes = true,
    atAnnotations = true,
)

private val javaSpec = LangSpec(
    keywords = words("abstract assert break case catch class const continue default do else enum exports extends false final finally for goto if implements import instanceof interface module native new non-sealed null opens package private protected public record requires return sealed static strictfp super switch synchronized this throw throws transient true try var void volatile while yields"),
    types = words("boolean byte char double float int long short String Object Integer Long Double Float Boolean List Map Set Optional Stream"),
    tripleQuotes = true,
    atAnnotations = true,
)

private val jsSpec = LangSpec(
    keywords = words("async await break case catch class const continue debugger default delete do else export extends false finally for from function if import in instanceof let new null of return static super switch this throw true try typeof undefined var void while with yield"),
    types = words("Array Boolean Date Error Function Map Number Object Promise RegExp Set String Symbol BigInt"),
    backtickStrings = true,
    atAnnotations = true,
)

private val tsSpec = LangSpec(
    keywords = jsSpec.keywords + words("abstract as asserts declare enum implements interface is keyof namespace never override private protected public readonly satisfies type unknown"),
    types = jsSpec.types + words("any boolean number string void never unknown object Record Partial Required Readonly Pick Omit Exclude Extract"),
    backtickStrings = true,
    atAnnotations = true,
)

private val pythonSpec = LangSpec(
    keywords = words("and as assert async await break case class continue def del elif else except False finally for from global if import in is lambda match None nonlocal not or pass raise return True try while with yield"),
    types = words("bool bytes dict float int list object set str tuple type Exception Any Optional Union Callable"),
    slashComments = false,
    hashComments = true,
    tripleQuotes = true,
    atAnnotations = true,
)

private val rustSpec = LangSpec(
    keywords = words("as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while"),
    types = words("bool char f32 f64 i8 i16 i32 i64 i128 isize str u8 u16 u32 u64 u128 usize String Vec Option Result Box Rc Arc HashMap HashSet"),
    atAnnotations = false,
    rustLifetimes = true,
)

private val goSpec = LangSpec(
    keywords = words("break case chan const continue default defer else fallthrough false for func go goto if import interface map nil package range return select struct switch true type var"),
    types = words("any bool byte complex64 complex128 error float32 float64 int int8 int16 int32 int64 rune string uint uint8 uint16 uint32 uint64 uintptr"),
    backtickStrings = true,
)

private val cppSpec = LangSpec(
    keywords = words("alignas alignof and asm auto break case catch class concept const consteval constexpr constinit continue co_await co_return co_yield decltype default delete do else enum explicit export extern false final for friend goto if inline mutable namespace new noexcept nullptr operator override private protected public register requires return sizeof static static_assert struct switch template this thread_local throw true try typedef typeid typename union using virtual volatile while"),
    types = words("bool char char8_t char16_t char32_t double float int long short signed unsigned void wchar_t size_t int8_t int16_t int32_t int64_t uint8_t uint16_t uint32_t uint64_t std string vector map unique_ptr shared_ptr"),
    hashPreprocessor = true,
)

private val csharpSpec = LangSpec(
    keywords = words("abstract as async await base break case catch checked class const continue default delegate do else enum event explicit extern false finally fixed for foreach goto if implicit in interface internal is lock namespace new null operator out override params private protected public readonly record ref return sealed sizeof stackalloc static struct switch this throw true try typeof unchecked unsafe using virtual volatile while var"),
    types = words("bool byte char decimal double float int long object sbyte short string uint ulong ushort void Task List Dictionary IEnumerable"),
    hashPreprocessor = true,
)

private val swiftSpec = LangSpec(
    keywords = words("actor as associatedtype async await break case catch class continue default defer do else enum extension fallthrough false fileprivate final for func guard if import in init inout internal is let mutating nil open operator override private protocol public repeat rethrows return self Self static struct subscript super switch throw throws true try typealias var where while"),
    types = words("Any Array Bool Character Data Date Dictionary Double Float Int Int64 Optional Result Set String URL UUID Void"),
    tripleQuotes = true,
    atAnnotations = true,
)

private val dartSpec = LangSpec(
    keywords = words("abstract as assert async await base break case catch class const continue covariant default deferred do dynamic else enum export extends extension external factory false final finally for Function get hide if implements import in interface is late library mixin new null on operator part required rethrow return sealed set show static super switch sync this throw true try typedef var void when while with yield"),
    types = words("bool double int num String List Map Set Future Stream Object dynamic Never"),
    tripleQuotes = true,
    atAnnotations = true,
)

private val scalaSpec = LangSpec(
    keywords = words("abstract case catch class def do else enum export extends false final finally for given if implicit import lazy match new null object override package private protected return sealed super then this throw trait true try type using val var while with yield"),
    types = words("Any Boolean Byte Char Double Float Int Long Nothing Short String Unit Option Either List Map Set Seq Vector Future"),
    tripleQuotes = true,
    atAnnotations = true,
)

private val rubySpec = LangSpec(
    keywords = words("BEGIN END alias and begin break case class def defined? do else elsif end ensure false for if in module next nil not or redo rescue retry return self super then true undef unless until when while yield require require_relative"),
    types = words("Array Hash Integer Float String Symbol TrueClass FalseClass NilClass Struct Proc"),
    slashComments = false,
    hashComments = true,
)

private val phpSpec = LangSpec(
    keywords = words("abstract and array as break callable case catch class clone const continue declare default do echo else elseif empty enddeclare endfor endforeach endif endswitch endwhile enum eval exit extends false final finally fn for foreach function global goto if implements include include_once instanceof insteadof interface isset list match namespace new null or print private protected public readonly require require_once return static switch throw trait true try unset use var while xor yield"),
    types = words("int float bool string array object callable iterable mixed void never"),
    hashComments = true,
    dollarVariables = true,
)

private val luaSpec = LangSpec(
    keywords = words("and break do else elseif end false for function goto if in local nil not or repeat return then true until while"),
    slashComments = false,
    dashComments = true,
)

private val bashSpec = LangSpec(
    keywords = words("break case continue do done elif else esac eval exec exit export fi for function if in local readonly return select set shift source then time trap until unset while true false"),
    slashComments = false,
    hashComments = true,
    backtickStrings = true,
    dollarVariables = true,
)

private val powershellSpec = LangSpec(
    keywords = words("begin break catch class continue data default define do dynamicparam else elseif end enum exit filter finally for foreach from function if in param process return switch throw trap try until using while true false null"),
    types = words("string int long bool double array hashtable"),
    slashComments = false,
    hashComments = true,
    dollarVariables = true,
)

private val sqlSpec = LangSpec(
    keywords = words("ADD ALL ALTER AND ANY AS ASC AUTHORIZATION BACKUP BEGIN BETWEEN BREAK BROWSE BULK BY CASCADE CASE CHECK CHECKPOINT CLOSE CLUSTERED COALESCE COLLATE COLUMN COMMIT COMPUTE CONSTRAINT CONTAINS CONTINUE CONVERT CREATE CROSS CURRENT CURRENT_DATE CURRENT_TIME CURRENT_TIMESTAMP CURRENT_USER CURSOR DATABASE DBCC DEALLOCATE DECLARE DEFAULT DELETE DENY DESC DISK DISTINCT DISTRIBUTED DOUBLE DROP DUMP ELSE END ERRLVL ESCAPE EXCEPT EXEC EXECUTE EXISTS EXIT EXTERNAL FETCH FILE FILLFACTOR FOR FOREIGN FREETEXT FROM FULL FUNCTION GOTO GRANT GROUP HAVING HOLDLOCK IDENTITY IF IN INDEX INNER INSERT INTERSECT INTO IS JOIN KEY KILL LEFT LIKE LIMIT LINENO LOAD MERGE NATIONAL NOCHECK NONCLUSTERED NOT NULL NULLIF OF OFF OFFSETS ON OPEN OR ORDER OUTER OVER PERCENT PLAN PRECISION PRIMARY PRINT PROC PROCEDURE PUBLIC RAISERROR READ READTEXT RECONFIGURE REFERENCES REPLICATION RESTORE RESTRICT RETURN REVERT REVOKE RIGHT ROLLBACK ROWCOUNT ROWGUIDCOL RULE SAVE SCHEMA SECURITYAUDIT SELECT SET SETUSER SHUTDOWN SOME STATISTICS SYSTEM_USER TABLE TABLESAMPLE TEXTSIZE THEN TO TOP TRAN TRANSACTION TRIGGER TRUNCATE UNION UNIQUE UNPIVOT UPDATE UPDATETEXT USE USER VALUES VARYING VIEW WAITFOR WHEN WHERE WHILE WITH WRITETEXT TRUE FALSE"),
    types = words("INT INTEGER BIGINT SMALLINT TINYINT VARCHAR CHAR TEXT NVARCHAR BOOLEAN BOOL FLOAT DOUBLE DECIMAL NUMERIC DATE TIME TIMESTAMP DATETIME JSON UUID BYTEA BLOB"),
    dashComments = true,
    caseInsensitiveKeywords = true,
)

private val dockerfileSpec = LangSpec(
    keywords = words("FROM RUN CMD LABEL MAINTAINER EXPOSE ENV ADD COPY ENTRYPOINT VOLUME USER WORKDIR ARG ONBUILD STOPSIGNAL HEALTHCHECK SHELL AS"),
    caseInsensitiveKeywords = true,
    slashComments = false,
    hashComments = true,
    dollarVariables = true,
)

private val graphqlSpec = LangSpec(
    keywords = words("query mutation subscription fragment on type interface union enum input scalar directive schema extend implements true false null"),
    types = words("Int Float String Boolean ID"),
    slashComments = false,
    hashComments = true,
    tripleQuotes = true,
)

private val languageRegistry: Map<String, LangSpec> = buildMap {
    fun register(spec: LangSpec, vararg names: String) {
        for (n in names) put(n, spec)
    }
    register(kotlinSpec, "kotlin", "kt", "kts")
    register(javaSpec, "java")
    register(jsSpec, "javascript", "js", "jsx", "mjs", "cjs")
    register(tsSpec, "typescript", "ts", "tsx")
    register(pythonSpec, "python", "py")
    register(rustSpec, "rust", "rs")
    register(goSpec, "go", "golang")
    register(cppSpec, "c", "h", "cpp", "c++", "cc", "cxx", "hpp", "zig", "objectivec", "objc")
    register(csharpSpec, "csharp", "cs", "c#")
    register(swiftSpec, "swift")
    register(dartSpec, "dart")
    register(scalaSpec, "scala", "groovy")
    register(rubySpec, "ruby", "rb")
    register(phpSpec, "php")
    register(luaSpec, "lua")
    register(bashSpec, "bash", "sh", "shell", "zsh", "makefile", "make", "nginx", "r", "perl", "pl")
    register(powershellSpec, "powershell", "ps1", "pwsh")
    register(sqlSpec, "sql", "postgres", "postgresql", "mysql", "sqlite")
    register(dockerfileSpec, "dockerfile", "docker")
    register(graphqlSpec, "graphql", "gql")
}

fun tokenizeCode(source: String, language: String): List<CodeToken> {
    if (source.isEmpty() || source.length > MAX_HIGHLIGHT_LENGTH) return emptyList()
    return when (val lang = language.trim().lowercase()) {
        "diff", "patch" -> tokenizeDiff(source)
        "html", "htm", "xml", "svg" -> tokenizeMarkup(source)
        "css", "scss", "sass", "less" -> tokenizeCss(source, allowLineComments = lang != "css")
        "json", "jsonc", "json5" -> tokenizeJson(source)
        "yaml", "yml", "toml", "ini", "conf", "properties" -> tokenizeConfig(source, lang)
        "latex", "tex" -> tokenizeLatex(source)
        "markdown", "md" -> tokenizeMarkdownCode(source)
        else -> {
            val spec = languageRegistry[lang] ?: return emptyList()
            tokenizeGeneral(source, spec)
        }
    }
}

private fun isIdentStart(ch: Char): Boolean = ch == '_' || ch.isLetter()
private fun isIdentPart(ch: Char): Boolean = ch == '_' || ch.isLetterOrDigit()

private fun skipQuoted(source: String, start: Int, quote: Char): Int {
    var i = start + 1
    while (i < source.length) {
        val ch = source[i]
        if (ch == '\\' && i + 1 < source.length) {
            i += 2
        } else if (ch == quote) {
            return i + 1
        } else if (ch == '\n' && quote != '`') {
            return i
        } else {
            i++
        }
    }
    return source.length
}

private fun skipTripleQuoted(source: String, start: Int, quote: Char): Int {
    var i = start + 3
    while (i < source.length) {
        if (source[i] == '\\' && i + 1 < source.length) {
            i += 2
        } else if (i + 2 < source.length && source[i] == quote && source[i + 1] == quote && source[i + 2] == quote) {
            return i + 3
        } else {
            i++
        }
    }
    return source.length
}

private fun scanNumberEnd(source: String, start: Int): Int {
    var i = start
    if (source[i] == '0' && i + 1 < source.length && source[i + 1] in "xXbBoO") {
        i += 2
        while (i < source.length && (source[i].isLetterOrDigit() || source[i] == '_')) i++
        return i
    }
    while (i < source.length && (source[i].isDigit() || source[i] == '_')) i++
    if (i + 1 < source.length && source[i] == '.' && source[i + 1].isDigit()) {
        i++
        while (i < source.length && (source[i].isDigit() || source[i] == '_')) i++
    }
    if (i < source.length && (source[i] == 'e' || source[i] == 'E')) {
        var exp = i + 1
        if (exp < source.length && (source[exp] == '+' || source[exp] == '-')) exp++
        if (exp < source.length && source[exp].isDigit()) {
            i = exp
            while (i < source.length && (source[i].isDigit() || source[i] == '_')) i++
        }
    }
    while (i < source.length && source[i] in "uUlLfFdD") i++
    return i
}

private fun lineEnd(source: String, start: Int): Int {
    val nl = source.indexOf('\n', start)
    return if (nl < 0) source.length else nl
}

private fun tokenizeGeneral(source: String, spec: LangSpec): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    while (i < n) {
        val ch = source[i]
        when {
            spec.slashComments && ch == '/' && i + 1 < n && source[i + 1] == '/' -> {
                val end = lineEnd(source, i + 2)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            spec.slashComments && ch == '/' && i + 1 < n && source[i + 1] == '*' -> {
                val close = source.indexOf("*/", i + 2)
                val end = if (close < 0) n else close + 2
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            spec.dashComments && ch == '-' && i + 1 < n && source[i + 1] == '-' -> {
                val end = lineEnd(source, i + 2)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            spec.hashComments && ch == '#' -> {
                val end = lineEnd(source, i + 1)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            spec.hashPreprocessor && ch == '#' -> {
                val prevNonWs = (i - 1 downTo 0).firstOrNull { source[it] == '\n' || !source[it].isWhitespace() }
                if (prevNonWs == null || source[prevNonWs] == '\n') {
                    var j = i + 1
                    while (j < n && (source[j] == ' ' || source[j] == '\t')) j++
                    while (j < n && isIdentPart(source[j])) j++
                    add(CodeToken(i, j, CodeTokenKind.KEYWORD))
                    i = j
                } else {
                    i++
                }
            }
            spec.tripleQuotes && (ch == '"' || ch == '\'') && i + 2 < n &&
                source[i + 1] == ch && source[i + 2] == ch -> {
                val end = skipTripleQuoted(source, i, ch)
                add(CodeToken(i, end, CodeTokenKind.STRING))
                i = end
            }
            ch == '"' -> {
                val end = skipQuoted(source, i, '"')
                add(CodeToken(i, end, CodeTokenKind.STRING))
                i = end
            }
            ch == '\'' -> {
                if (spec.rustLifetimes && i + 1 < n && isIdentStart(source[i + 1]) &&
                    (i + 2 >= n || source[i + 2] != '\'')
                ) {
                    var j = i + 2
                    while (j < n && isIdentPart(source[j])) j++
                    add(CodeToken(i, j, CodeTokenKind.TYPE))
                    i = j
                } else {
                    val end = skipQuoted(source, i, '\'')
                    add(CodeToken(i, end, CodeTokenKind.STRING))
                    i = end
                }
            }
            spec.backtickStrings && ch == '`' -> {
                val end = skipQuoted(source, i, '`')
                add(CodeToken(i, end, CodeTokenKind.STRING))
                i = end
            }
            spec.dollarVariables && ch == '$' && i + 1 < n && (isIdentStart(source[i + 1]) || source[i + 1] == '{') -> {
                var j = i + 1
                if (source[j] == '{') {
                    val close = source.indexOf('}', j + 1)
                    j = if (close < 0) n else close + 1
                } else {
                    while (j < n && isIdentPart(source[j])) j++
                }
                add(CodeToken(i, j, CodeTokenKind.PROPERTY))
                i = j
            }
            spec.atAnnotations && ch == '@' && i + 1 < n && isIdentStart(source[i + 1]) -> {
                var j = i + 2
                while (j < n && isIdentPart(source[j])) j++
                add(CodeToken(i, j, CodeTokenKind.TYPE))
                i = j
            }
            ch.isDigit() -> {
                val end = scanNumberEnd(source, i)
                add(CodeToken(i, end, CodeTokenKind.NUMBER))
                i = end
            }
            isIdentStart(ch) -> {
                var j = i + 1
                while (j < n && isIdentPart(source[j])) j++
                val word = source.substring(i, j)
                val lookup = if (spec.caseInsensitiveKeywords) word.uppercase() else word
                val precededByDot = i > 0 && source[i - 1] == '.'
                var afterWs = j
                while (afterWs < n && (source[afterWs] == ' ' || source[afterWs] == '\t')) afterWs++
                val followedByParen = afterWs < n && source[afterWs] == '('
                val kind = when {
                    lookup in spec.keywords -> CodeTokenKind.KEYWORD
                    word in spec.types || lookup in spec.types -> CodeTokenKind.TYPE
                    followedByParen -> CodeTokenKind.FUNCTION
                    precededByDot -> CodeTokenKind.PROPERTY
                    word.first().isUpperCase() && word.any { it.isLowerCase() } -> CodeTokenKind.TYPE
                    else -> null
                }
                if (kind != null) add(CodeToken(i, j, kind))
                i = j
            }
            else -> i++
        }
    }
}

private fun tokenizeJson(source: String): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    while (i < n) {
        val ch = source[i]
        when {
            ch == '/' && i + 1 < n && source[i + 1] == '/' -> {
                val end = lineEnd(source, i + 2)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            ch == '/' && i + 1 < n && source[i + 1] == '*' -> {
                val close = source.indexOf("*/", i + 2)
                val end = if (close < 0) n else close + 2
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            ch == '"' || ch == '\'' -> {
                val end = skipQuoted(source, i, ch)
                var k = end
                while (k < n && source[k].isWhitespace()) k++
                val kind = if (k < n && source[k] == ':') CodeTokenKind.PROPERTY else CodeTokenKind.STRING
                add(CodeToken(i, end, kind))
                i = end
            }
            ch == '-' && i + 1 < n && source[i + 1].isDigit() -> {
                val end = scanNumberEnd(source, i + 1)
                add(CodeToken(i, end, CodeTokenKind.NUMBER))
                i = end
            }
            ch.isDigit() -> {
                val end = scanNumberEnd(source, i)
                add(CodeToken(i, end, CodeTokenKind.NUMBER))
                i = end
            }
            isIdentStart(ch) -> {
                var j = i + 1
                while (j < n && isIdentPart(source[j])) j++
                val word = source.substring(i, j)
                if (word == "true" || word == "false" || word == "null") {
                    add(CodeToken(i, j, CodeTokenKind.KEYWORD))
                }
                i = j
            }
            else -> i++
        }
    }
}

private fun tokenizeConfig(source: String, lang: String): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    var atLineStart = true
    while (i < n) {
        val ch = source[i]
        when {
            ch == '\n' -> {
                atLineStart = true
                i++
            }
            ch.isWhitespace() -> i++
            ch == '#' || (lang == "ini" && ch == ';') -> {
                val end = lineEnd(source, i + 1)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
                atLineStart = false
            }
            atLineStart && ch == '[' && lang != "yaml" && lang != "yml" -> {
                val end = lineEnd(source, i)
                val close = source.indexOf(']', i + 1)
                val tokEnd = if (close in (i + 1)..end) {
                    if (close + 1 < end && source[close + 1] == ']') close + 2 else close + 1
                } else end
                add(CodeToken(i, tokEnd, CodeTokenKind.TYPE))
                i = tokEnd
                atLineStart = false
            }
            lang == "toml" && (ch == '"' || ch == '\'') && i + 2 < n &&
                source[i + 1] == ch && source[i + 2] == ch -> {
                val end = skipTripleQuoted(source, i, ch)
                add(CodeToken(i, end, CodeTokenKind.STRING))
                i = end
                atLineStart = false
            }
            ch == '"' || ch == '\'' -> {
                val end = skipQuoted(source, i, ch)
                add(CodeToken(i, end, CodeTokenKind.STRING))
                i = end
                atLineStart = false
            }
            atLineStart && (isIdentStart(ch) || (lang in setOf("yaml", "yml") && ch == '-')) -> {
                if (ch == '-') {
                    var afterDash = i + 1
                    while (afterDash < n && source[afterDash] == ' ') afterDash++
                    if (afterDash < n && isIdentStart(source[afterDash])) {
                        i = afterDash
                        continue
                    }
                    i++
                    atLineStart = false
                    continue
                }
                val sep = if (lang == "yaml" || lang == "yml") ':' else '='
                var j = i + 1
                while (j < n && (isIdentPart(source[j]) || source[j] == '-' || source[j] == '.')) j++
                var k = j
                while (k < n && (source[k] == ' ' || source[k] == '\t')) k++
                if (k < n && source[k] == sep) {
                    add(CodeToken(i, j, CodeTokenKind.PROPERTY))
                } else {
                    val word = source.substring(i, j).lowercase()
                    if (word in setOf("true", "false", "null", "yes", "no")) {
                        add(CodeToken(i, j, CodeTokenKind.KEYWORD))
                    }
                }
                i = j
                atLineStart = false
            }
            ch.isDigit() -> {
                val end = scanNumberEnd(source, i)
                add(CodeToken(i, end, CodeTokenKind.NUMBER))
                i = end
                atLineStart = false
            }
            isIdentStart(ch) -> {
                var j = i + 1
                while (j < n && isIdentPart(source[j])) j++
                val word = source.substring(i, j).lowercase()
                if (word in setOf("true", "false", "null", "yes", "no")) {
                    add(CodeToken(i, j, CodeTokenKind.KEYWORD))
                }
                i = j
                atLineStart = false
            }
            else -> {
                i++
                atLineStart = false
            }
        }
    }
}

private fun tokenizeMarkup(source: String): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    while (i < n) {
        when {
            source.startsWith("<!--", i) -> {
                val close = source.indexOf("-->", i + 4)
                val end = if (close < 0) n else close + 3
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            source[i] == '<' -> {
                var j = i + 1
                if (j < n && (source[j] == '/' || source[j] == '!' || source[j] == '?')) j++
                val nameStart = j
                while (j < n && (source[j].isLetterOrDigit() || source[j] in "-_:")) j++
                if (j > nameStart) {
                    add(CodeToken(nameStart, j, CodeTokenKind.KEYWORD))
                }
                while (j < n && source[j] != '>') {
                    when {
                        source[j] == '"' || source[j] == '\'' -> {
                            val end = skipQuoted(source, j, source[j])
                            add(CodeToken(j, end, CodeTokenKind.STRING))
                            j = end
                        }
                        isIdentStart(source[j]) -> {
                            val attrStart = j
                            while (j < n && (source[j].isLetterOrDigit() || source[j] in "-_:")) j++
                            var k = j
                            while (k < n && source[k].isWhitespace()) k++
                            if (k < n && source[k] == '=') {
                                add(CodeToken(attrStart, j, CodeTokenKind.PROPERTY))
                            }
                        }
                        else -> j++
                    }
                }
                i = if (j < n) j + 1 else n
            }
            else -> i++
        }
    }
}

private fun tokenizeCss(source: String, allowLineComments: Boolean): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    var braceDepth = 0
    while (i < n) {
        val ch = source[i]
        when {
            allowLineComments && ch == '/' && i + 1 < n && source[i + 1] == '/' -> {
                val end = lineEnd(source, i + 2)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            ch == '/' && i + 1 < n && source[i + 1] == '*' -> {
                val close = source.indexOf("*/", i + 2)
                val end = if (close < 0) n else close + 2
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            ch == '{' -> { braceDepth++; i++ }
            ch == '}' -> { braceDepth = (braceDepth - 1).coerceAtLeast(0); i++ }
            ch == '"' || ch == '\'' -> {
                val end = skipQuoted(source, i, ch)
                add(CodeToken(i, end, CodeTokenKind.STRING))
                i = end
            }
            ch == '@' && i + 1 < n && isIdentStart(source[i + 1]) -> {
                var j = i + 2
                while (j < n && (isIdentPart(source[j]) || source[j] == '-')) j++
                add(CodeToken(i, j, CodeTokenKind.KEYWORD))
                i = j
            }
            ch == '#' && i + 1 < n && source[i + 1].isLetterOrDigit() -> {
                var j = i + 2
                while (j < n && (source[j].isLetterOrDigit() || source[j] == '-' || source[j] == '_')) j++
                add(CodeToken(i, j, if (braceDepth > 0) CodeTokenKind.NUMBER else CodeTokenKind.TYPE))
                i = j
            }
            ch.isDigit() -> {
                var j = scanNumberEnd(source, i)
                while (j < n && (source[j].isLetter() || source[j] == '%')) j++
                add(CodeToken(i, j, CodeTokenKind.NUMBER))
                i = j
            }
            isIdentStart(ch) -> {
                var j = i + 1
                while (j < n && (isIdentPart(source[j]) || source[j] == '-')) j++
                var k = j
                while (k < n && (source[k] == ' ' || source[k] == '\t')) k++
                when {
                    k < n && source[k] == ':' && braceDepth > 0 -> add(CodeToken(i, j, CodeTokenKind.PROPERTY))
                    k < n && source[k] == '(' -> add(CodeToken(i, j, CodeTokenKind.FUNCTION))
                    braceDepth == 0 -> add(CodeToken(i, j, CodeTokenKind.TYPE))
                }
                i = j
            }
            else -> i++
        }
    }
}

private fun tokenizeDiff(source: String): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    while (i < n) {
        val end = lineEnd(source, i)
        val len = end - i
        if (len > 0) {
            val kind = when {
                source.startsWith("+++", i) || source.startsWith("---", i) ||
                    source.startsWith("diff ", i) || source.startsWith("index ", i) -> CodeTokenKind.COMMENT
                source.startsWith("@@", i) -> CodeTokenKind.KEYWORD
                source[i] == '+' -> CodeTokenKind.ADDED
                source[i] == '-' -> CodeTokenKind.REMOVED
                else -> null
            }
            if (kind != null) add(CodeToken(i, end, kind))
        }
        i = if (end < n) end + 1 else n
    }
}

private fun tokenizeLatex(source: String): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    while (i < n) {
        val ch = source[i]
        when {
            ch == '%' && (i == 0 || source[i - 1] != '\\') -> {
                val end = lineEnd(source, i + 1)
                add(CodeToken(i, end, CodeTokenKind.COMMENT))
                i = end
            }
            ch == '\\' && i + 1 < n -> {
                var j = i + 1
                if (source[j].isLetter()) {
                    while (j < n && source[j].isLetter()) j++
                } else {
                    j++
                }
                add(CodeToken(i, j, CodeTokenKind.KEYWORD))
                i = j
            }
            ch == '$' -> {
                val end = if (i + 1 < n && source[i + 1] == '$') i + 2 else i + 1
                add(CodeToken(i, end, CodeTokenKind.TYPE))
                i = end
            }
            ch.isDigit() -> {
                val end = scanNumberEnd(source, i)
                add(CodeToken(i, end, CodeTokenKind.NUMBER))
                i = end
            }
            else -> i++
        }
    }
}

private fun tokenizeMarkdownCode(source: String): List<CodeToken> = buildList {
    var i = 0
    val n = source.length
    while (i < n) {
        val end = lineEnd(source, i)
        if (i < end) {
            when {
                source[i] == '#' -> add(CodeToken(i, end, CodeTokenKind.KEYWORD))
                source[i] == '>' -> add(CodeToken(i, end, CodeTokenKind.COMMENT))
            }
        }
        i = if (end < n) end + 1 else n
    }
}
