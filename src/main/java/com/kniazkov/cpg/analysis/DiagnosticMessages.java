/*
 * Copyright 2026 Ivan Kniazkov
 *
 * Licensed under the MIT License.
 */

package com.kniazkov.cpg.analysis;

import com.kniazkov.cpg.tree.Diagnostic;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Formats already-collected diagnostic data using one locale's message templates. */
public final class DiagnosticMessages {

    private final Locale locale;
    private final Map<String, String> templates;

    /** Copies the caller's map of diagnostic code to MessageFormat pattern. */
    public DiagnosticMessages(final Locale locale, final Map<String, String> templates) {
        this.locale = Objects.requireNonNull(locale, "locale");
        this.templates = Map.copyOf(templates);
    }

    /**
     * Creates a built-in English or Russian presentation. Other locales use English;
     * a code without a built-in template keeps the existing stable-code fallback.
     */
    public static DiagnosticMessages forLocale(final Locale locale) {
        Objects.requireNonNull(locale, "locale");
        final boolean russian = locale.getLanguage().equals("ru");
        final String dereference = russian ? "Нельзя разыменовать операнд типа {0}"
            : "Cannot dereference an operand of type {0}";
        final String address = russian ? "Нельзя взять адрес значения типа {0}"
            : "Cannot take the address of a value of type {0}";
        final String addressConversion = russian ? "Недопустимое использование адреса ({0})"
            : "Invalid use of an address ({0})";
        final String qualifiedReference = russian ? "Недопустимая прямая квалификация ссылки ({0})"
            : "Invalid direct qualification of a reference ({0})";
        final String referenceDeclarator = russian ? "Недопустимый ссылочный декларатор ({0})"
            : "Invalid reference declarator ({0})";
        final String integer = russian
            ? "Целый литерал {0} не представим ни одним допустимым типом ({1}; int: {2} бит, long: {3} бит)"
            : "Integer literal {0} is not representable by any candidate type ({1}; int: {2} bits, long: {3} bits)";
        final String floating = russian
            ? "Вещественный литерал {0} не представим форматом {2} типа {1} ({3})"
            : "Floating literal {0} is outside the representable range of format {2} for {1} ({3})";
        final String specifiers = russian
            ? "Недопустимая последовательность спецификаторов типа {0} ({1})"
            : "Invalid type specifier sequence {0} ({1})";
        final String declaration = russian
            ? "Недопустимая последовательность спецификаторов объявления {0} ({1})"
            : "Invalid declaration specifier sequence {0} ({1})";
        final String subscript = russian ? "Недопустимая встроенная индексация ({0}; {1}, {2})"
            : "Invalid built-in subscript ({0}; {1}, {2})";
        final String literalWrite = russian ? "Нельзя изменить константный элемент строкового литерала ({0}; {1})"
            : "Cannot modify a const string literal element ({0}; {1})";
        final String sizeof = russian ? "Недопустимый операнд sizeof ({0})" : "Invalid sizeof operand ({0})";
        final String sizeofPostfix = russian ? "Недопустимый оператор {0} после sizeof(type-id)"
            : "Invalid operator {0} after sizeof(type-id)";
        final String newAmbiguity = russian ? "Неоднозначная форма new с двумя группами пока не поддерживается"
            : "The ambiguous two-group new form is not supported yet";
        final String placementNew = russian ? "Синтаксис placement new распознан, но пока не поддерживается"
            : "Placement new syntax is recognized but not supported yet";
        final String invalidNewInitializer = russian ? "Некорректный инициализатор new"
            : "Invalid new initializer";
        final String newPostfix = russian ? "Недопустимый postfix после new(type-id)"
            : "Invalid postfix after new(type-id)";
        final String arrayBound = russian ? "Недопустимая граница массива ({0})" : "Invalid array bound ({0})";
        final String arrayElement = russian ? "Недопустимый элемент массива ({0})" : "Invalid array element ({0})";
        final String incomplete = russian ? "В определении массива {0} отсутствует граница" : "Array definition {0} has no bound";
        final String duplicateParameter = russian ? "Повторное имя параметра {0}" : "Duplicate parameter name {0}";
        final String parameterRedeclaration = russian ? "Параметр {0} повторно объявлен во внешнем блоке тела"
            : "Parameter {0} redeclared in the outermost body block";
        final String conditionRedeclaration = russian ? "Имя {0} повторно объявлено в условии цикла"
            : "Name {0} redeclared in the loop condition";
        final String controlledRedeclaration = russian ? "Имя {0} повторно объявлено во внешнем теле оператора"
            : "Name {0} redeclared in the outermost controlled statement";
        final String outsideSwitch = russian ? "Метка {0} вне switch" : "Label {0} outside switch";
        final String typedefConflict = russian ? "Конфликтующий тип повторного typedef {0}"
            : "Conflicting type in repeated typedef {0}";
        return new DiagnosticMessages(locale, Map.ofEntries(
            Map.entry(DiagnosticCodes.DUPLICATE_DEFAULT_ARGUMENT, russian
                ? "Повторно задан аргумент по умолчанию для параметра {0}"
                : "Default argument for parameter {0} is specified more than once"),
            Map.entry(DiagnosticCodes.MISSING_DEFAULT_ARGUMENT, russian
                ? "Отсутствует аргумент по умолчанию для последующего параметра {0}"
                : "Missing default argument for trailing parameter {0}"),
            Map.entry(DiagnosticCodes.INVALID_DEFAULT_NAME, russian
                ? "Имя {0} недопустимо в вычисляемом аргументе по умолчанию"
                : "Name {0} is not permitted in an evaluated default argument"),
            Map.entry(DiagnosticCodes.INVALID_DEFAULT_ARGUMENT_PLACEMENT, russian
                ? "Аргумент по умолчанию допустим только в списке параметров объявления функции"
                : "A default argument is only allowed in a function declaration parameter list"),
            Map.entry(DiagnosticCodes.INVALID_VOID_PARAMETER, russian ? "Недопустимый параметр void ({0})" : "Invalid void parameter ({0})"),
            Map.entry(DiagnosticCodes.INVALID_PARAMETER_ELLIPSIS, russian ? "Недопустимый токен {0} после многоточия" : "Invalid token {0} after ellipsis"),
            Map.entry(DiagnosticCodes.BLOCK_FUNCTION_DEFINITION, russian ? "Определение функции внутри блока" : "Function definition inside a block"),
            Map.entry(DiagnosticCodes.CONFLICTING_TYPEDEF, typedefConflict),
            Map.entry(DiagnosticCodes.CONFLICTING_CLASS_TYPEDEF, russian
                ? "Несовместимые типы класса и typedef с именем {0}"
                : "Conflicting class and typedef types with name {0}"),
            Map.entry(DiagnosticCodes.CONFLICTING_FUNCTION_RESULT, russian
                ? "У повторного объявления функции {0} несовместимый тип результата"
                : "Conflicting return type in redeclaration of function {0}"),
            Map.entry(DiagnosticCodes.CONFLICTING_OBJECT_TYPE, russian
                ? "У повторного объявления объекта {0} несовместимый тип"
                : "Conflicting type in redeclaration of object {0}"),
            Map.entry(DiagnosticCodes.DUPLICATE_OBJECT_DEFINITION, russian
                ? "Повторное определение объекта {0}"
                : "Duplicate definition of object {0}"),
            Map.entry(DiagnosticCodes.LABEL_OUTSIDE_SWITCH, outsideSwitch),
            Map.entry(DiagnosticCodes.CONDITION_REDECLARATION, conditionRedeclaration),
            Map.entry(DiagnosticCodes.CONTROLLED_REDECLARATION, controlledRedeclaration),
            Map.entry(DiagnosticCodes.DUPLICATE_PARAMETER_NAME, duplicateParameter),
            Map.entry(DiagnosticCodes.PARAMETER_REDECLARATION, parameterRedeclaration),
            Map.entry(DiagnosticCodes.INVALID_DECLARATION_SPECIFIERS, declaration),
            Map.entry(DiagnosticCodes.INVALID_DEREFERENCE, dereference),
            Map.entry(DiagnosticCodes.NON_CALLABLE_EXPRESSION, russian
                ? "Выражение типа {0} не является вызываемым" : "An expression of type {0} is not callable"),
            Map.entry(DiagnosticCodes.INVALID_CALL_ARITY, russian
                ? "Ожидается аргументов: {0}, передано: {1}" : "Expected {0} arguments, got {1}"),
            Map.entry(DiagnosticCodes.INCOMPATIBLE_CALL_ARGUMENT, russian
                ? "Несовместимый аргумент {0}: ожидался {1}, получен {2}"
                : "Incompatible argument {0}: expected {1}, got {2}"),
            Map.entry(DiagnosticCodes.UNREPRESENTABLE_INTEGER_LITERAL, integer),
            Map.entry(DiagnosticCodes.UNREPRESENTABLE_FLOATING_LITERAL, floating),
            Map.entry(DiagnosticCodes.INVALID_TYPE_SPECIFIERS, specifiers),
            Map.entry(DiagnosticCodes.INVALID_ADDRESS_OF, address),
            Map.entry(DiagnosticCodes.INVALID_ADDRESS_CONVERSION, addressConversion),
            Map.entry(DiagnosticCodes.QUALIFIED_REFERENCE, qualifiedReference),
            Map.entry(DiagnosticCodes.INVALID_REFERENCE_DECLARATOR, referenceDeclarator),
            Map.entry(DiagnosticCodes.INVALID_ARRAY_BOUND, arrayBound),
            Map.entry(DiagnosticCodes.INVALID_SIZEOF, sizeof),
            Map.entry(DiagnosticCodes.SIZEOF_TYPE_POSTFIX, sizeofPostfix),
            Map.entry(DiagnosticCodes.UNSUPPORTED_NEW_AMBIGUITY, newAmbiguity),
            Map.entry(DiagnosticCodes.UNSUPPORTED_PLACEMENT_NEW, placementNew),
            Map.entry(DiagnosticCodes.INVALID_NEW_INITIALIZER, invalidNewInitializer),
            Map.entry(DiagnosticCodes.NEW_TYPE_POSTFIX, newPostfix),
            Map.entry(DiagnosticCodes.INVALID_SUBSCRIPT, subscript),
            Map.entry(DiagnosticCodes.INVALID_STRING_LITERAL_WRITE, literalWrite),
            Map.entry(DiagnosticCodes.INVALID_ARRAY_ELEMENT, arrayElement),
            Map.entry(DiagnosticCodes.INCOMPLETE_ARRAY_DEFINITION, incomplete)));
    }

    /** Returns the localized message, or the stable code when no template is supplied. */
    public String format(final Diagnostic diagnostic) {
        final String template = templates.get(diagnostic.code());
        if (template == null) {
            return diagnostic.code();
        }
        // MessageFormat is mutable, so concurrent callers do not share an instance.
        return new MessageFormat(template, locale).format(diagnostic.parameters().toArray());
    }
}
