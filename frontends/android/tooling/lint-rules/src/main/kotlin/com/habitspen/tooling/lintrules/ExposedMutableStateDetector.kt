package com.habitspen.tooling.lintrules

import com.android.tools.lint.client.api.UElementHandler
import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiClassType
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.PsiType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtModifierListOwner
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtTypeReference
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UField
import org.jetbrains.uast.UFile
import org.jetbrains.uast.UMethod
import org.jetbrains.uast.UastVisibility

/**
 * HP06: forbids exposed mutable state/collections anywhere and any `var` property in `:core:model` (02b F15).
 */
public class ExposedMutableStateDetector :
    Detector(),
    SourceCodeScanner {

    override fun getApplicableUastTypes(): List<Class<out UElement>> = listOf(
        UFile::class.java,
        UField::class.java,
        UMethod::class.java,
    )

    override fun createUastHandler(context: JavaContext): UElementHandler = object : UElementHandler() {
        override fun visitFile(node: UFile) {
            val ktFile = node.sourcePsi as? KtFile ?: return
            val inCoreModelMain = isCoreModelMain(context, ktFile)
            inspectDeclarations(context, ktFile.declarations, inCoreModelMain)
        }

        override fun visitField(node: UField) {
            if (shouldSkipField(node)) return
            val mutableName = forbiddenPsiTypeName(node.type) ?: return
            val fieldName = (node.javaPsi as? PsiNamedElement)?.name ?: return
            context.report(
                issue = ISSUE,
                scope = node as UElement,
                location = context.getNameLocation(node),
                message = "Exposed mutable state `$fieldName` of type `$mutableName`; keep mutable backing state " +
                    "private behind a read-only type (02b F15 / HP06)",
            )
        }

        override fun visitMethod(node: UMethod) {
            if (node.isConstructor) return
            if (node.visibility == UastVisibility.PRIVATE) return
            val ktSource = node.sourcePsi
            if (ktSource is KtModifierListOwner && ktSource.hasModifier(KtTokens.PRIVATE_KEYWORD)) return
            if (ktSource is KtProperty || ktSource is KtParameter) return
            val returnType = node.returnType ?: return
            val mutableName = forbiddenPsiTypeName(returnType) ?: return
            val methodName = node.javaPsi.name
            context.report(
                issue = ISSUE,
                scope = node as UElement,
                location = context.getNameLocation(node),
                message = "Non-private function `$methodName` exposes mutable type `$mutableName`; return a " +
                    "read-only type instead (02b F15 / HP06)",
            )
        }
    }

    private fun inspectDeclarations(
        context: JavaContext,
        declarations: List<KtDeclaration>,
        inCoreModelMain: Boolean,
    ) {
        for (declaration in declarations) {
            when (declaration) {
                is KtProperty -> inspectProperty(context, declaration, inCoreModelMain)
                is KtNamedFunction -> inspectFunctionReturn(context, declaration)
                is KtClassOrObject -> inspectClass(context, declaration, inCoreModelMain)
            }
        }
    }

    private fun inspectClass(context: JavaContext, ktClass: KtClassOrObject, inCoreModelMain: Boolean) {
        for (param in ktClass.primaryConstructorParameters) {
            if (param.valOrVarKeyword != null) {
                inspectPrimaryConstructorProperty(context, param, inCoreModelMain)
            }
        }
        inspectDeclarations(context, ktClass.declarations, inCoreModelMain)
    }

    private fun inspectPrimaryConstructorProperty(context: JavaContext, param: KtParameter, inCoreModelMain: Boolean) {
        val name = param.name ?: return
        if (inCoreModelMain && param.isMutable) {
            reportModelVar(context, param, name)
        }
        if (param.hasModifier(KtTokens.PRIVATE_KEYWORD)) return
        val mutableType = forbiddenKotlinTypeName(param.typeReference)
        if (mutableType != null) {
            reportExposedKotlinMutable(context, param, name, mutableType)
        }
    }

    private fun shouldSkipField(node: UField): Boolean {
        val ktSource = node.sourcePsi
        return if (ktSource is KtModifierListOwner) {
            val isPrivate = ktSource.hasModifier(KtTokens.PRIVATE_KEYWORD)
            val hasExplicitType = (ktSource as? KtProperty)?.typeReference != null ||
                (ktSource as? KtParameter)?.typeReference != null
            isPrivate || hasExplicitType
        } else {
            node.visibility == UastVisibility.PRIVATE
        }
    }

    private fun inspectProperty(context: JavaContext, property: KtProperty, inCoreModelMain: Boolean) {
        val name = property.name ?: return
        if (inCoreModelMain && property.isVar) {
            reportModelVar(context, property, name)
        }
        if (property.hasModifier(KtTokens.PRIVATE_KEYWORD)) return
        val mutableType = findPropertyMutableType(property) ?: return
        reportExposedKotlinMutable(context, property, name, mutableType)
    }

    private fun findPropertyMutableType(property: KtProperty): String? {
        val declaredType = property.typeReference
        if (declaredType != null) {
            return forbiddenKotlinTypeName(declaredType)
        }
        val callee = (property.initializer as? KtCallExpression)?.calleeExpression?.text
        return if (callee != null && callee in MUTABLE_FACTORY_CALLS) callee else null
    }

    private fun inspectFunctionReturn(context: JavaContext, function: KtNamedFunction) {
        if (function.hasModifier(KtTokens.PRIVATE_KEYWORD)) return
        val name = function.name ?: return
        val mutableType = forbiddenKotlinTypeName(function.typeReference) ?: return
        reportExposedKotlinMutable(context, function, name, mutableType)
    }

    private fun reportModelVar(context: JavaContext, element: PsiElement, name: String) {
        context.report(
            issue = ISSUE,
            scope = element,
            location = context.getNameLocation(element),
            message = "Mutable `var` property `$name` is forbidden in `:core:model`; use immutable `val`s " +
                "(02b F15 / HP06)",
        )
    }

    private fun reportExposedKotlinMutable(context: JavaContext, element: PsiElement, name: String, typeName: String) {
        context.report(
            issue = ISSUE,
            scope = element,
            location = context.getNameLocation(element),
            message = "Exposed mutable state `$name` ($typeName); keep mutable state private behind a " +
                "read-only type (02b F15 / HP06)",
        )
    }

    private fun isCoreModelMain(context: JavaContext, ktFile: KtFile): Boolean {
        if (isTestSourcePath(context.file.path)) return false
        val pkg = ktFile.packageFqName.asString()
        return pkg == CORE_MODEL_PACKAGE || pkg.startsWith("$CORE_MODEL_PACKAGE.")
    }

    private fun forbiddenPsiTypeName(type: PsiType): String? {
        val rawClass = (type as? PsiClassType)?.resolve() ?: return null
        val qualifiedName = rawClass.qualifiedName ?: return null
        return if (qualifiedName in FORBIDDEN_PSI_TYPES) qualifiedName else null
    }

    private fun forbiddenKotlinTypeName(typeRef: KtTypeReference?): String? {
        if (typeRef == null) return null
        val raw = typeRef.text.substringBefore('<').substringBefore('?').substringAfterLast('.')
        return if (raw in FORBIDDEN_KOTLIN_COLLECTION_TYPES) raw else null
    }

    public companion object {
        private const val CORE_MODEL_PACKAGE = "com.habitspen.core.model"

        private val FORBIDDEN_PSI_TYPES: Set<String> = setOf(
            "kotlinx.coroutines.flow.MutableStateFlow",
            "kotlinx.coroutines.flow.MutableSharedFlow",
            "androidx.compose.runtime.MutableState",
            "androidx.compose.runtime.MutableIntState",
            "androidx.compose.runtime.MutableLongState",
            "androidx.compose.runtime.MutableFloatState",
            "androidx.compose.runtime.MutableDoubleState",
            "androidx.compose.runtime.snapshots.SnapshotStateList",
            "androidx.compose.runtime.snapshots.SnapshotStateMap",
            "java.util.ArrayList",
            "java.util.LinkedList",
            "java.util.HashMap",
            "java.util.LinkedHashMap",
            "java.util.HashSet",
            "java.util.LinkedHashSet",
        )

        private val FORBIDDEN_KOTLIN_COLLECTION_TYPES: Set<String> = setOf(
            "MutableStateFlow",
            "MutableSharedFlow",
            "MutableState",
            "MutableIntState",
            "MutableLongState",
            "MutableFloatState",
            "MutableDoubleState",
            "SnapshotStateList",
            "SnapshotStateMap",
            "MutableList",
            "MutableSet",
            "MutableMap",
            "MutableCollection",
            "MutableIterable",
            "ArrayList",
            "HashMap",
            "LinkedHashMap",
            "HashSet",
            "LinkedHashSet",
        )

        private val MUTABLE_FACTORY_CALLS: Set<String> = setOf(
            "mutableListOf",
            "mutableSetOf",
            "mutableMapOf",
            "arrayListOf",
            "hashMapOf",
            "linkedMapOf",
            "hashSetOf",
            "linkedSetOf",
            "mutableStateOf",
            "mutableIntStateOf",
            "mutableLongStateOf",
            "mutableStateListOf",
            "mutableStateMapOf",
        )

        /** HP06 issue definition. */
        public val ISSUE: Issue = Issue.create(
            id = "HpExposedMutableState",
            briefDescription = "Exposed mutable state or :core:model var (HP06)",
            explanation = "Keep MutableStateFlow, MutableSharedFlow, MutableState, and mutable collections private " +
                "behind read-only types, and never declare `var` properties in `:core:model` (02b F15).",
            category = Category.CORRECTNESS,
            priority = 9,
            severity = Severity.ERROR,
            implementation = Implementation(
                ExposedMutableStateDetector::class.java,
                Scope.JAVA_FILE_SCOPE,
            ),
        )
    }
}
