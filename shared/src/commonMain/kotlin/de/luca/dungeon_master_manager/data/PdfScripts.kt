package de.luca.dungeon_master_manager.data

import org.apache.pdfbox.cos.COSArray
import org.apache.pdfbox.cos.COSBase
import org.apache.pdfbox.cos.COSDictionary
import org.apache.pdfbox.cos.COSName
import org.apache.pdfbox.cos.COSObject
import org.apache.pdfbox.cos.COSStream
import org.apache.pdfbox.cos.COSString
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.common.PDNameTreeNode
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.RhinoException
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined

/**
 * Runs the scripts inside a PDF form that calculate and format its fields.
 *
 * They come with the file, so they are not trusted: they see nothing but the values of the form
 * and are stopped after [TIME_LIMIT_MS]. Not thread safe.
 */
internal class PdfScripts(document: PDDocument, acroForm: PDAcroForm) {
    private class FieldScripts(actions: COSDictionary) {
        val calculate = scriptIn(actions.getItem(COSName.C))
        val format = scriptIn(actions.getItem(COSName.F))
        val keystroke = scriptIn(actions.getItem(COSName.K))
        val validate = scriptIn(actions.getItem(COSName.V))
    }

    /** @param failed calculated fields whose script could not be run */
    class Result(val values: Map<String, String>, val failed: Set<String>)

    private class TimeLimitReached : Error("Script took too long")

    private val engine = object : ContextFactory() {
        var deadline = 0L

        override fun makeContext(): Context = super.makeContext().apply {
            isInterpretedMode = true // needed for the limits below
            languageVersion = Context.VERSION_ES6
            instructionObserverThreshold = 10_000
            maximumInterpreterStackDepth = 1_000
            setClassShutter { false } // caught errors would otherwise lead to Java objects
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            if (System.nanoTime() > deadline) throw TimeLimitReached()
        }
    }

    private val sharedScripts: List<String> =
        document.documentCatalog.names?.javaScript?.let(::allIn).orEmpty().mapNotNull { it.action }

    private val scripts: Map<String, FieldScripts> = acroForm.fieldTree.mapNotNull { field ->
        val actions = field.cosObject.getDictionaryObject(COSName.AA) as? COSDictionary
        actions?.let { field.fullyQualifiedName to FieldScripts(it) }
    }.toMap()

    /** Later fields may use the results of earlier ones, so the PDF defines the order. */
    private val calculationOrder: List<String> = run {
        val order = acroForm.cosObject.getDictionaryObject(COSName.getPDFName("CO")) as? COSArray
        val names = if (order == null) scripts.keys else {
            val nameOf = acroForm.fieldTree.associate { it.cosObject to it.fullyQualifiedName }
            (0 until order.size()).mapNotNull { nameOf[order.getObject(it)] }
        }
        names.filter { scripts[it]?.calculate != null }
    }

    private var values: MutableMap<String, String> = HashMap()
    private var scope: ScriptableObject? = null

    fun isCalculated(fieldName: String): Boolean = scripts[fieldName]?.calculate != null

    /** Returns all [current] values as they should be after the user changed the [edited] fields. */
    fun recalculate(current: Map<String, String>, edited: Set<String>): Result {
        values = HashMap(current)
        val failed = HashSet<String>()
        if (scripts.isNotEmpty()) run { cx, scope ->
            for (name in edited) {
                // What the scripts reject stays as typed: it is saved while typing, so it may be unfinished
                scripts[name]?.keystroke?.let { script -> evaluate(cx, scope, name, script)?.let { values[name] = it } }
                scripts[name]?.validate?.let { script -> evaluate(cx, scope, name, script)?.let { values[name] = it } }
            }
            for (name in calculationOrder) {
                val result = evaluate(cx, scope, name, scripts.getValue(name).calculate!!) { failed += name }
                if (result != null) values[name] = if ("NaN" in result) "" else result
            }
        }
        return Result(values, failed)
    }

    /** The text to show for [value], for example with a unit or a plus sign. */
    fun format(fieldName: String, value: String): String {
        val script = scripts[fieldName]?.format ?: return value
        var text = value
        run { cx, scope -> text = evaluate(cx, scope, fieldName, script, value.removePrefix("+")) ?: value }
        return text
    }

    private fun run(block: (Context, ScriptableObject) -> Unit) {
        engine.deadline = System.nanoTime() + TIME_LIMIT_MS * 1_000_000
        val cx = engine.enterContext()
        try {
            block(cx, scope ?: createScope(cx).also { scope = it })
        } finally {
            Context.exit()
        }
    }

    private fun createScope(cx: Context): ScriptableObject {
        val scope = cx.initSafeStandardObjects()
        fun define(name: String, body: (List<String>) -> Any?) = scope.put(name, scope, object : BaseFunction() {
            override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable?, args: Array<out Any?>): Any? =
                body(args.map { Context.toString(it) })
        })
        define("__has") { (name) -> name in values }
        define("__get") { (name) -> values[name].orEmpty() }
        define("__set") { (name, value) ->
            if (name in values) values[name] = value
            Undefined.instance
        }
        cx.evaluateString(scope, ACROBAT_FUNCTIONS, "acrobat", 1, null)
        // One broken script must not disable the others. Fields that need it fail on their own.
        sharedScripts.forEach { script -> attempt { cx.evaluateString(scope, script, "document", 1, null) } }
        return scope
    }

    /** Returns the new value of the field, or null if [script] rejects or keeps it, or fails. */
    private fun evaluate(
        cx: Context,
        scope: ScriptableObject,
        fieldName: String,
        script: String,
        textToFormat: String? = null,
        onFailure: () -> Unit = {}
    ): String? {
        var result: String? = null
        val isDone = attempt {
            val start = ScriptableObject.getProperty(scope, "__startEvent") as org.mozilla.javascript.Function
            start.call(cx, scope, scope, arrayOf(fieldName, textToFormat))
            cx.evaluateString(scope, script, fieldName, 1, null)
            val end = ScriptableObject.getProperty(scope, "__endEvent") as org.mozilla.javascript.Function
            result = end.call(cx, scope, scope, emptyArray())?.let { Context.toString(it) }
        }
        if (!isDone) onFailure()
        return result.takeIf { isDone }
    }

    private fun attempt(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (_: RhinoException) {
        false
    } catch (_: TimeLimitReached) {
        false
    } catch (_: StackOverflowError) {
        false
    }

    private companion object {
        const val TIME_LIMIT_MS = 2_000L

        fun scriptIn(action: COSBase?): String? {
            val dictionary = (if (action is COSObject) action.`object` else action) as? COSDictionary ?: return null
            val script = when (val source = dictionary.getDictionaryObject(COSName.JS)) {
                is COSString -> source.string
                is COSStream -> source.toTextString()
                else -> null
            }
            return script?.takeIf { it.isNotBlank() }
        }

        fun <T : org.apache.pdfbox.pdmodel.common.COSObjectable> allIn(node: PDNameTreeNode<T>): List<T> =
            node.names?.values.orEmpty().toList() + node.kids.orEmpty().flatMap { allIn(it) }

        /** The part of Acrobat's script functions that forms commonly use for calculating. */
        val ACROBAT_FUNCTIONS = """
            var event = null, __before = null;
            var app = { alert: function() {}, viewerVersion: 11 };
            var console = { println: function() {} };

            function __typed(text) {
                return /^\s*[+-]?(\d+\.?\d*|\.\d+)\s*$/.test(text) ? Number(text) : text;
            }

            function getField(name) {
                name = String(name);
                if (!__has(name)) return null;
                return {
                    name: name,
                    get value() { return __typed(__get(name)); },
                    set value(v) { __set(name, v === null || v === undefined ? '' : String(v)); },
                    get valueAsString() { return __get(name); },
                    isBoxChecked: function() { return __get(name) !== 'Off' && __get(name) !== ''; }
                };
            }

            function __startEvent(name, textToFormat) {
                var target = getField(name);
                __before = textToFormat === null ? target.value : textToFormat;
                event = { target: target, targetName: name, value: __before, change: '', willCommit: true, rc: true };
            }

            function __endEvent() {
                if (!event.rc || event.value === __before) return null;
                return event.value === null || event.value === undefined ? '' : String(event.value);
            }

            function calculateNow() {}

            function AFMakeNumber(text) {
                var number = parseFloat(String(text).replace(',', '.'));
                return isNaN(number) ? null : number;
            }

            function AFNumber_Keystroke(decimals, separators) {
                if (event.value === '' || typeof event.value === 'number') return;
                if (!/^\s*[+-]?(\d+[.,]?\d*|[.,]\d+)\s*$/.test(event.value)) event.rc = false;
                else event.value = String(event.value).replace(',', '.');
            }

            function AFNumber_Format(decimals, separators, negative, unused, currency, isCurrencyFirst) {
                var number = __typed(String(event.value));
                if (typeof number !== 'number') return;
                var digits = Math.abs(number).toFixed(decimals).split('.');
                var group = [',', '', '.', '', "'"][separators];
                if (group) digits[0] = digits[0].replace(/\B(?=(\d{3})+$)/g, group);
                var text = digits.join(separators === 2 || separators === 3 ? ',' : '.');
                text = isCurrencyFirst ? currency + text : text + currency;
                event.value = number >= 0 ? text : negative >= 2 ? '(' + text + ')' : '-' + text;
            }

            function AFSimple_Calculate(operation, names) {
                if (typeof names === 'string') names = names.split(/\s*,\s*/);
                var numbers = [];
                for (var i = 0; i < names.length; i++) {
                    var field = getField(names[i]);
                    if (field) numbers.push(AFMakeNumber(field.value) || 0);
                }
                if (numbers.length === 0) return;
                var result = numbers.reduce(function(a, b) {
                    return operation === 'PRD' ? a * b : operation === 'MIN' ? Math.min(a, b)
                         : operation === 'MAX' ? Math.max(a, b) : a + b;
                });
                if (operation === 'AVG') result /= numbers.length;
                event.value = Math.round(result * 1000000) / 1000000;
            }
        """.trimIndent()
    }
}
